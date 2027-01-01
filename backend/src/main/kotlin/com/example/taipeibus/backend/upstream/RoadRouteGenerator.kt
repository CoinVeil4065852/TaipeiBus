package com.example.taipeibus.backend.upstream

import com.example.taipeibus.backend.storage.BackendSqliteStore
import com.example.taipeibus.proto.v1.RouteShapeResponse
import com.example.taipeibus.proto.v1.SubRouteShape
import com.example.taipeibus.shared.CoordPacker
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.slf4j.LoggerFactory
import java.security.MessageDigest
import kotlin.math.hypot

interface RoutePathGenerator {
    fun loadCachedShape(
        routeId: Int,
        stopsByDirection: Map<Int, List<RawBusStop>>,
    ): List<SubRouteShape>? = null

    suspend fun generateRouteShape(
        routeId: Int,
        stopsByDirection: Map<Int, List<RawBusStop>>,
    ): List<SubRouteShape>
}

/**
 * Generates road-snapped bus route shapes for upstream routes missing WKT geometry (e.g., `260區預`).
 * Uses public Valhalla (`costing = "bus"`) as primary router and OSRM (`driving`) as fallback,
 * caching generated protobuf shapes in [BackendSqliteStore] keyed by the SHA-256 hash of the
 * ordered stop sequence so restarts and unchanged routes require zero external routing calls.
 */
class OsmRoadRouteGenerator(
    private val httpClient: OkHttpClient,
    private val sqliteStore: BackendSqliteStore? = null,
    private val valhallaUrl: String = DEFAULT_VALHALLA_URL,
    private val osrmBaseUrl: String = DEFAULT_OSRM_BASE_URL,
    private val simplifyEpsilonDeg: Double = WktSimplifier.DEFAULT_EPSILON_DEG,
    private val interChunkDelayMs: Long = 250L,
    private val clock: () -> Long = System::currentTimeMillis,
) : RoutePathGenerator {

    private val logger = LoggerFactory.getLogger(OsmRoadRouteGenerator::class.java)

    override fun loadCachedShape(
        routeId: Int,
        stopsByDirection: Map<Int, List<RawBusStop>>,
    ): List<SubRouteShape>? {
        val store = sqliteStore ?: return null
        val stopsHash = computeStopsHash(stopsByDirection)
        val cachedBytes =
            runCatching { store.getGeneratedRouteShape(routeId, stopsHash) }.getOrNull()
                ?: return null
        return runCatching { RouteShapeResponse.ADAPTER.decode(cachedBytes).shapes }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }
    }

    override suspend fun generateRouteShape(
        routeId: Int,
        stopsByDirection: Map<Int, List<RawBusStop>>,
    ): List<SubRouteShape> = withContext(Dispatchers.IO) {
        loadCachedShape(routeId, stopsByDirection)?.let { return@withContext it }

        val generated = ArrayList<SubRouteShape>(stopsByDirection.size)
        val sortedDirections = stopsByDirection.keys.sorted()

        for (goBack in sortedDirections) {
            val rawStops = stopsByDirection[goBack].orEmpty()
                .sortedWith(compareBy<RawBusStop> { it.seqNo }.thenBy { it.id })
            val deduped = deduplicateCloseStops(rawStops)
            if (deduped.size < 2) continue

            val chunks = chunkStopsWithOverlap(deduped, MAX_STOPS_PER_CHUNK)
            val directionPoints = ArrayList<LatLon>(deduped.size * 12)
            var directionFailed = false

            for ((chunkIdx, chunk) in chunks.withIndex()) {
                if (chunkIdx > 0 && interChunkDelayMs > 0L) {
                    delay(interChunkDelayMs)
                }
                val chunkPoints = requestValhallaChunk(chunk)
                    ?: requestOsrmChunk(chunk)
                if (chunkPoints.isNullOrEmpty()) {
                    directionFailed = true
                    logger.warn(
                        "Failed to generate road path for route {} dir {} chunk {}/{}",
                        routeId,
                        goBack,
                        chunkIdx + 1,
                        chunks.size,
                    )
                    break
                }
                if (directionPoints.isNotEmpty()) {
                    val last = directionPoints.last()
                    val first = chunkPoints.first()
                    val startIdx =
                        if (hypot(first.lon - last.lon, first.lat - last.lat) < 0.00001) 1 else 0
                    for (i in startIdx until chunkPoints.size) {
                        directionPoints.add(chunkPoints[i])
                    }
                } else {
                    directionPoints.addAll(chunkPoints)
                }
            }

            if (!directionFailed && directionPoints.size >= 2) {
                val simplified = WktSimplifier.simplify(directionPoints, simplifyEpsilonDeg)
                if (simplified.size >= 2) {
                    val encoded = CoordPacker.encodePolyline(simplified.map { it.lat to it.lon })
                    generated.add(
                        SubRouteShape(
                            sub_route_id = 0,
                            go_back = goBack,
                            polylines = listOf(encoded),
                        ),
                    )
                }
            }
        }

        if (generated.isNotEmpty() && sqliteStore != null) {
            val stopsHash = computeStopsHash(stopsByDirection)
            val response = RouteShapeResponse(route_id = routeId, shapes = generated)
            val bytes = RouteShapeResponse.ADAPTER.encode(response)
            runCatching {
                sqliteStore.putGeneratedRouteShape(routeId, stopsHash, bytes, clock())
            }.onFailure { err ->
                logger.warn(
                    "Failed to cache generated route shape for {}: {}",
                    routeId,
                    err.message
                )
            }
        }

        generated
    }

    private fun requestValhallaChunk(chunk: List<RawBusStop>): List<LatLon>? {
        return runCatching {
            val locations = JsonArray()
            for (i in chunk.indices) {
                val st = chunk[i]
                val type = if (i == 0 || i == chunk.lastIndex) "break" else "through"
                locations.add(
                    JsonObject().apply {
                        addProperty("lat", st.latitude)
                        addProperty("lon", st.longitude)
                        addProperty("type", type)
                        addProperty("radius", 25)
                    },
                )
            }
            val payload = JsonObject().apply {
                add("locations", locations)
                addProperty("costing", "bus")
            }
            val req = Request.Builder()
                .url(valhallaUrl)
                .header("User-Agent", USER_AGENT)
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val body = resp.body.string()
                val root = JsonParser.parseString(body).asJsonObject
                val legs =
                    root.getAsJsonObject("trip")?.getAsJsonArray("legs") ?: return@runCatching null
                val allPts = ArrayList<LatLon>(256)
                for (legElem in legs) {
                    val shapeStr = legElem.asJsonObject.get("shape")?.asString ?: continue
                    val legPts = decodePolyline6(shapeStr)
                    if (allPts.isNotEmpty() && legPts.isNotEmpty()) {
                        val last = allPts.last()
                        val first = legPts.first()
                        val startIdx = if (hypot(
                                first.lon - last.lon,
                                first.lat - last.lat
                            ) < 0.00001
                        ) 1 else 0
                        for (i in startIdx until legPts.size) allPts.add(legPts[i])
                    } else {
                        allPts.addAll(legPts)
                    }
                }
                allPts.takeIf { it.size >= 2 }
            }
        }.getOrNull()
    }

    private fun requestOsrmChunk(chunk: List<RawBusStop>): List<LatLon>? {
        return runCatching {
            val coords = chunk.joinToString(";") { "${it.longitude},${it.latitude}" }
            val url =
                "${osrmBaseUrl.trimEnd('/')}/$coords?overview=full&geometries=geojson&continue_straight=true"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .get()
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val body = resp.body.string()
                val root = JsonParser.parseString(body).asJsonObject
                if (root.get("code")?.asString != "Ok") return@runCatching null
                val coordsArr = root.getAsJsonArray("routes")
                    ?.firstOrNull()?.asJsonObject
                    ?.getAsJsonObject("geometry")
                    ?.getAsJsonArray("coordinates")
                    ?: return@runCatching null
                val pts = ArrayList<LatLon>(coordsArr.size())
                for (ptElem in coordsArr) {
                    val pair = ptElem.asJsonArray
                    if (pair.size() >= 2) {
                        pts.add(LatLon(lat = pair[1].asDouble, lon = pair[0].asDouble))
                    }
                }
                pts.takeIf { it.size >= 2 }
            }
        }.getOrNull()
    }

    companion object {
        const val DEFAULT_VALHALLA_URL = "https://valhalla1.openstreetmap.de/route"
        const val DEFAULT_OSRM_BASE_URL = "https://router.project-osrm.org/route/v1/driving"
        const val MAX_STOPS_PER_CHUNK = 25
        private const val MIN_STOP_SEPARATION_DEG = 0.00007 // ~8 meters
        private const val USER_AGENT =
            "TaipeiBusBackend/1.0 (+https://github.com/CoinVeil4065852/TaipeiBus)"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val HEX_CHARS = "0123456789abcdef".toCharArray()

        internal fun computeStopsHash(stopsByDirection: Map<Int, List<RawBusStop>>): String {
            val digest = MessageDigest.getInstance("SHA-256")
            for (goBack in stopsByDirection.keys.sorted()) {
                val sorted = stopsByDirection[goBack].orEmpty()
                    .sortedWith(compareBy<RawBusStop> { it.seqNo }.thenBy { it.id })
                digest.update("dir=$goBack;".toByteArray())
                for (st in sorted) {
                    val token =
                        "${st.id}:${CoordPacker.toE6(st.latitude)},${CoordPacker.toE6(st.longitude)};"
                    digest.update(token.toByteArray())
                }
            }
            val bytes = digest.digest()
            val sb = StringBuilder(bytes.size * 2)
            for (b in bytes) {
                val v = b.toInt() and 0xFF
                sb.append(HEX_CHARS[v ushr 4])
                sb.append(HEX_CHARS[v and 0x0F])
            }
            return sb.toString()
        }

        internal fun deduplicateCloseStops(stops: List<RawBusStop>): List<RawBusStop> {
            if (stops.size <= 2) return stops
            val out = ArrayList<RawBusStop>(stops.size)
            for (st in stops) {
                if (out.isEmpty()) {
                    out.add(st)
                } else {
                    val prev = out.last()
                    if (hypot(
                            st.longitude - prev.longitude,
                            st.latitude - prev.latitude
                        ) >= MIN_STOP_SEPARATION_DEG
                    ) {
                        out.add(st)
                    }
                }
            }
            return out
        }

        internal fun chunkStopsWithOverlap(
            stops: List<RawBusStop>,
            maxChunkSize: Int = MAX_STOPS_PER_CHUNK,
        ): List<List<RawBusStop>> {
            if (stops.size < 2) return emptyList()
            val size = maxChunkSize.coerceAtLeast(2)
            if (stops.size <= size) return listOf(stops)

            val step = size - 1
            val chunks = ArrayList<List<RawBusStop>>()
            var start = 0
            while (start < stops.size - 1) {
                val end = (start + size).coerceAtMost(stops.size)
                val slice = stops.subList(start, end)
                if (slice.size >= 2) {
                    chunks.add(slice)
                }
                if (end >= stops.size) break
                start += step
            }
            return chunks
        }

        internal fun decodePolyline6(encoded: String): List<LatLon> {
            if (encoded.isEmpty()) return emptyList()
            val out = ArrayList<LatLon>(encoded.length / 4 + 1)
            var index = 0
            val len = encoded.length
            var lat = 0L
            var lon = 0L
            while (index < len) {
                var shift = 0
                var result = 0L
                while (index < len) {
                    val b = encoded[index++].code - 63
                    result = result or ((b and 0x1F).toLong() shl shift)
                    shift += 5
                    if (b < 0x20) break
                }
                val dLat = if ((result and 1L) != 0L) (result shr 1).inv() else (result shr 1)
                lat += dLat

                if (index >= len) break
                shift = 0
                result = 0L
                while (index < len) {
                    val b = encoded[index++].code - 63
                    result = result or ((b and 0x1F).toLong() shl shift)
                    shift += 5
                    if (b < 0x20) break
                }
                val dLon = if ((result and 1L) != 0L) (result shr 1).inv() else (result shr 1)
                lon += dLon

                out.add(LatLon(lat = lat / 1_000_000.0, lon = lon / 1_000_000.0))
            }
            return out
        }
    }
}
