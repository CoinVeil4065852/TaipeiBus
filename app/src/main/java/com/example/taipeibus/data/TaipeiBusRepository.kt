package com.example.taipeibus.data

import android.content.Context
import com.example.taipeibus.data.util.TaipeiTimeParser
import com.example.taipeibus.data.util.nextDoubleSafe
import com.example.taipeibus.data.util.nextFloatSafe
import com.example.taipeibus.data.util.nextIntSafe
import com.example.taipeibus.data.util.nextStringSafe
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.maplibre.geojson.Point
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPInputStream

class TaipeiBusRepository(context: Context) {

    private val appContext = context.applicationContext
    private val cacheDir = File(appContext.cacheDir, "taipei_bus_api").apply { mkdirs() }
    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val client: OkHttpClient = NetworkClient.getClient(appContext)

    private val routeMutex = Mutex()
    private val stopsMutex = Mutex()
    private val shapesMutex = Mutex()
    private var routesById: Map<Int, BusRouteMeta>? = null
    private var routesByPathAttr: Map<Int, BusRouteMeta>? = null

    @Volatile
    private var uniqueRoutesList: List<BusRouteMeta> = emptyList()

    @Volatile
    private var uniqueStopsList: List<BusStopSearchResult> = emptyList()

    fun getCachedRoutes(): List<BusRouteMeta> = uniqueRoutesList

    fun getCachedStops(): List<BusStopSearchResult> = uniqueStopsList

    private var stopsDeferred: Deferred<Map<Int, List<BusStop>>>? = null
    private var shapesDeferred: Deferred<ShapeIndex>? = null

    private data class ShapeIndex(
        val bySubRouteId: Map<Int, List<BusShapeRecord>>,
        val byRouteId: Map<Int, List<BusShapeRecord>>,
    )

    private class StopCatalogAccumulator(
        val representativeStopId: Int,
        var stopNameEn: String,
        var address: String,
        var latSum: Double = 0.0,
        var lonSum: Double = 0.0,
        var coordCount: Int = 0,
    ) {
        val routeIds = LinkedHashSet<Int>()
        val routeNames = LinkedHashSet<String>()
    }

    data class LiveBusesPayload(
        val updateTime: String,
        val buses: List<BusInfo>,
    )

    fun close() {
        repoScope.cancel()
    }

    fun warmUpStaticIndexesAsync() {
        val unusedStops = ensureStopsDeferred()
        val unusedShapes = ensureShapesDeferred()
        if (unusedStops.isCancelled && unusedShapes.isCancelled) Unit
    }

    suspend fun ensureStopsCatalogLoaded(): List<BusStopSearchResult> =
        withContext(Dispatchers.IO) {
            val cached = uniqueStopsList
            if (cached.isNotEmpty()) return@withContext cached
            ensureRoutesLoaded()
            val stopsByRoute = awaitStopsIndex()
            buildAndCacheStopCatalog(stopsByRoute)
        }

    private fun buildAndCacheStopCatalog(
        stopsByRoute: Map<Int, List<BusStop>>,
    ): List<BusStopSearchResult> {
        val existing = uniqueStopsList
        if (existing.isNotEmpty()) return existing
        val byId = routesById.orEmpty()
        val byPath = routesByPathAttr.orEmpty()
        val accByName = LinkedHashMap<String, StopCatalogAccumulator>(4096)

        for (routeStops in stopsByRoute.values) {
            for (i in routeStops.indices) {
                val st = routeStops[i]
                val name = st.nameZh
                if (name.isBlank()) continue
                val acc = accByName.getOrPut(name) {
                    StopCatalogAccumulator(
                        representativeStopId = st.id,
                        stopNameEn = st.nameEn,
                        address = st.address,
                    )
                }
                if (acc.stopNameEn.isBlank() && st.nameEn.isNotBlank()) {
                    acc.stopNameEn = st.nameEn
                }
                if (acc.address.isBlank() && st.address.isNotBlank()) {
                    acc.address = st.address
                }
                acc.latSum += st.latitude
                acc.lonSum += st.longitude
                acc.coordCount++

                val meta = byId[st.routeId] ?: byPath[st.routeId]
                val mainId = meta?.id ?: st.routeId
                val routeName = meta?.nameZh?.takeIf { it.isNotBlank() } ?: mainId.toString()
                acc.routeIds.add(mainId)
                acc.routeNames.add(routeName)
            }
        }

        val built = ArrayList<BusStopSearchResult>(accByName.size)
        for ((nameZh, acc) in accByName) {
            if (acc.coordCount <= 0) continue
            built.add(
                BusStopSearchResult(
                    stopNameZh = nameZh,
                    stopNameEn = acc.stopNameEn,
                    representativeStopId = acc.representativeStopId,
                    latitude = acc.latSum / acc.coordCount,
                    longitude = acc.lonSum / acc.coordCount,
                    address = acc.address,
                    routeCount = acc.routeIds.size,
                    sampleRouteNames = acc.routeNames.take(5),
                ),
            )
        }
        built.sortWith(
            compareByDescending<BusStopSearchResult> { it.routeCount }
                .thenBy { it.stopNameZh.length }
                .thenBy { it.stopNameZh },
        )
        uniqueStopsList = built
        return built
    }

    private fun ensureStopsDeferred(): Deferred<Map<Int, List<BusStop>>> {
        synchronized(this) {
            val current = stopsDeferred
            if (current != null && !current.isCancelled) return current
            val created = repoScope.async { loadStopsIndex() }
            stopsDeferred = created
            return created
        }
    }

    private fun ensureShapesDeferred(): Deferred<ShapeIndex> {
        synchronized(this) {
            val current = shapesDeferred
            if (current != null && !current.isCancelled) return current
            val created = repoScope.async { loadShapesIndex() }
            shapesDeferred = created
            return created
        }
    }

    private suspend fun awaitStopsIndex(): Map<Int, List<BusStop>> {
        return try {
            ensureStopsDeferred().await()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            synchronized(this) { stopsDeferred = null }
            ensureStopsDeferred().await()
        }
    }

    private suspend fun awaitShapesIndex(): ShapeIndex {
        return try {
            ensureShapesDeferred().await()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            synchronized(this) { shapesDeferred = null }
            ensureShapesDeferred().await()
        }
    }

    suspend fun ensureRoutesLoaded() = withContext(Dispatchers.IO) {
        if (routesById != null && routesByPathAttr != null) return@withContext
        routeMutex.withLock {
            if (routesById != null && routesByPathAttr != null) return@withLock
            val (byId, byPath) = parseCachedOrRefetchGz(
                fileName = "GetRoute.gz",
                maxAgeMillis = 12 * 3600_000L,
            ) { gzFile ->
                val parsedById = HashMap<Int, BusRouteMeta>(1024)
                val parsedByPath = HashMap<Int, BusRouteMeta>(1024)
                FileInputStream(gzFile).use { fis ->
                    openJsonReaderFromGz(fis).use { reader ->
                        reader.beginObject()
                        while (reader.hasNext()) {
                            when (reader.nextName()) {
                                "BusInfo" -> {
                                    reader.beginArray()
                                    while (reader.hasNext()) {
                                        val meta = readRouteMeta(reader)
                                        if (meta != null) {
                                            val existing = parsedById[meta.id]
                                            if (existing == null || routeMainScore(meta) > routeMainScore(
                                                    existing
                                                )
                                            ) {
                                                parsedById[meta.id] = meta
                                            }
                                            parsedByPath[meta.pathAttributeId] = meta
                                        }
                                    }
                                    reader.endArray()
                                }

                                else -> reader.skipValue()
                            }
                        }
                        reader.endObject()
                    }
                }
                if (parsedById.isEmpty()) {
                    throw IllegalStateException("GetRoute.gz contained no valid routes")
                }
                parsedById to parsedByPath
            }
            routesById = byId
            routesByPathAttr = byPath
            uniqueRoutesList = ArrayList(byId.values)
        }
    }

    private fun routeMainScore(meta: BusRouteMeta): Int {
        var score = 0
        if (meta.id == meta.pathAttributeId) score += 1000
        if (meta.nameZh == meta.pathAttributeName) score += 500
        val sub = meta.pathAttributeName
        if (!sub.contains("調度") && !sub.contains("副") && !sub.contains("區") &&
            !sub.contains("繞") && !sub.contains("延") && !sub.contains("直") &&
            !sub.contains("夜間") && !sub.contains("假日") && !sub.contains("試辦")
        ) {
            score += 200
        }
        if (meta.departureZh.isNotBlank() && meta.destinationZh.isNotBlank()) score += 50
        score -= sub.length
        return score
    }

    suspend fun fetchRunningBuses(): LiveBusesPayload = withContext(Dispatchers.IO) {
        ensureRoutesLoaded()
        warmUpStaticIndexesAsync()

        val byId = routesById.orEmpty()
        val byPath = routesByPathAttr.orEmpty()

        val req = Request.Builder()
            .url("$BASE_URL/GetBusData.gz")
            .cacheControl(CacheControl.FORCE_NETWORK)
            .build()

        client.newCall(req).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("GetBusData failed: HTTP ${response.code}")
            }
            val body = response.body
            var updateTime = ""
            val buses = ArrayList<BusInfo>(1500)

            openJsonReaderFromGz(body.byteStream()).use { reader ->
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "EssentialInfo" -> {
                            reader.beginObject()
                            while (reader.hasNext()) {
                                when (reader.nextName()) {
                                    "UpdateTime" -> updateTime = reader.nextStringSafe()
                                    else -> reader.skipValue()
                                }
                            }
                            reader.endObject()
                        }
                        "BusInfo" -> {
                            reader.beginArray()
                            while (reader.hasNext()) {
                                val bus = readLiveBus(reader, byPath, byId)
                                if (bus != null) {
                                    buses.add(bus)
                                }
                            }
                            reader.endArray()
                        }
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
            }

            LiveBusesPayload(
                updateTime = updateTime,
                buses = buses,
            )
        }
    }

    /**
     * Streams GetEstimateTime.gz and extracts estimated arrival times for the target [stopIds].
     */
    suspend fun fetchEstimateTimesForStops(
        mainRouteId: Int?,
        stopIds: Set<Int>,
    ): Map<Int, StopEtaInfo> = withContext(Dispatchers.IO) {
        if (stopIds.isEmpty()) return@withContext emptyMap()

        val req = Request.Builder()
            .url("$BASE_URL/GetEstimateTime.gz")
            .cacheControl(CacheControl.FORCE_NETWORK)
            .build()

        client.newCall(req).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("GetEstimateTime failed: HTTP ${response.code}")
            }
            val result = HashMap<Int, StopEtaInfo>(stopIds.size * 2)
            openJsonReaderFromGz(response.body.byteStream()).use { reader ->
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "BusInfo" -> {
                            reader.beginArray()
                            while (reader.hasNext()) {
                                var rId = -1
                                var sId = -1
                                var estSec = Int.MIN_VALUE
                                var goBack = ""

                                reader.beginObject()
                                while (reader.hasNext()) {
                                    when (reader.nextName()) {
                                        "RouteID" -> rId = reader.nextIntSafe(-1)
                                        "StopID" -> sId = reader.nextIntSafe(-1)
                                        "EstimateTime" -> estSec = reader.nextIntSafe(Int.MIN_VALUE)
                                        "GoBack" -> goBack = reader.nextStringSafe()
                                        else -> reader.skipValue()
                                    }
                                }
                                reader.endObject()

                                if (sId in stopIds && estSec != Int.MIN_VALUE) {
                                    if (mainRouteId == null || rId == mainRouteId || !result.containsKey(sId)) {
                                        val existing = result[sId]
                                        val isBetterEstimate = existing == null ||
                                                (existing.estimateSeconds < 0 && estSec >= 0) ||
                                                (existing.estimateSeconds >= 0 && estSec >= 0 && estSec < existing.estimateSeconds)
                                        val shouldWrite = existing == null ||
                                                (mainRouteId != null && rId == mainRouteId && isBetterEstimate) ||
                                                (mainRouteId == null && isBetterEstimate)
                                        if (shouldWrite) {
                                            result[sId] = StopEtaInfo(
                                                stopId = sId,
                                                estimateSeconds = estSec,
                                                goBack = goBack,
                                            )
                                        }
                                    }
                                }
                            }
                            reader.endArray()
                        }
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
            }
            result
        }
    }

    suspend fun getStopGroupOverlay(
        targetStopId: Int,
        fallbackStopNameZh: String? = null,
    ): SelectedStopGroupOverlay? = withContext(Dispatchers.IO) {
        ensureRoutesLoaded()
        val byId = routesById.orEmpty()
        val byPath = routesByPathAttr.orEmpty()

        val stopsByRoute = awaitStopsIndex()
        val shapeIndex = awaitShapesIndex()

        var targetStop: BusStop? = null
        for (routeStops in stopsByRoute.values) {
            for (i in routeStops.indices) {
                val s = routeStops[i]
                if (s.id == targetStopId) {
                    targetStop = s
                    break
                }
            }
            if (targetStop != null) break
        }

        val resolvedNameZh = targetStop?.nameZh?.takeIf { it.isNotBlank() }
            ?: fallbackStopNameZh?.takeIf { it.isNotBlank() }
            ?: return@withContext null

        val matchingStops = ArrayList<BusStop>(32)
        for (routeStops in stopsByRoute.values) {
            for (i in routeStops.indices) {
                val s = routeStops[i]
                if (s.nameZh == resolvedNameZh) {
                    matchingStops.add(s)
                }
            }
        }
        if (matchingStops.isEmpty()) return@withContext null

        // Group same-name stops into physical pole clusters within ~24m (0.00022 deg)
        val clusterRadiusSq = 0.00022 * 0.00022
        val rawClusters = ArrayList<MutableList<BusStop>>(4)
        for (i in matchingStops.indices) {
            val stop = matchingStops[i]
            var assigned: MutableList<BusStop>? = null
            for (j in rawClusters.indices) {
                val group = rawClusters[j]
                val rep = group[0]
                if (sqDist(
                        stop.longitude,
                        stop.latitude,
                        rep.longitude,
                        rep.latitude
                    ) <= clusterRadiusSq
                ) {
                    assigned = group
                    break
                }
            }
            if (assigned != null) {
                assigned.add(stop)
            } else {
                rawClusters.add(mutableListOf(stop))
            }
        }

        // Sort clusters geographically (north-to-south, west-to-east) for stable A, B, C codes
        rawClusters.sortWith { a, b ->
            val aLat = a.sumOf { it.latitude } / a.size
            val bLat = b.sumOf { it.latitude } / b.size
            val latCmp = bLat.compareTo(aLat)
            if (latCmp != 0) {
                latCmp
            } else {
                val aLon = a.sumOf { it.longitude } / a.size
                val bLon = b.sumOf { it.longitude } / b.size
                aLon.compareTo(bLon)
            }
        }

        var selectedClusterCode = "A"
        val builtClusters = ArrayList<StopLocationCluster>(rawClusters.size)

        for (clusterIdx in rawClusters.indices) {
            val group = rawClusters[clusterIdx]
            val code = indexToClusterCode(clusterIdx)
            val avgLat = group.sumOf { it.latitude } / group.size
            val avgLon = group.sumOf { it.longitude } / group.size
            val stopIds = HashSet<Int>(group.size * 4 / 3 + 1)
            val routeEntriesByKey = LinkedHashMap<String, StopRouteEntry>()
            val routeLinesByLineKey = LinkedHashMap<String, List<List<Point>>>()
            val servingRouteLines = ArrayList<TaggedRoutePolyline>()
            val routeLookupContextByLineKey = LinkedHashMap<String, Triple<Int, Int, String>>()
            var address = ""

            for (i in group.indices) {
                val st = group[i]
                stopIds.add(st.id)
                if (st.id == targetStopId) {
                    selectedClusterCode = code
                }
                if (address.isBlank() && st.address.isNotBlank()) {
                    address = st.address
                }

                val meta = byId[st.routeId] ?: byPath[st.routeId]
                val mainRouteId = meta?.id ?: st.routeId
                val pathAttrId = meta?.pathAttributeId ?: st.routeId
                val lineKey = mainRouteId.toString()
                val routeName = meta?.nameZh?.takeIf { it.isNotBlank() } ?: lineKey
                val dedupKey = "${mainRouteId}_${st.goBack}"

                if (!routeEntriesByKey.containsKey(dedupKey)) {
                    val allRouteStops = stopsByRoute[mainRouteId]
                        ?: stopsByRoute[st.routeId]
                        ?: emptyList()
                    val candidateShapes = selectDirectionalShapes(
                        shapeIndex = shapeIndex,
                        mainRouteId = mainRouteId,
                        pathAttrId = pathAttrId,
                        targetGoBack = st.goBack,
                    )
                    val (directionalStops, lines) = resolveDirectionStopsAndLines(
                        allRouteStops = allRouteStops,
                        candidateShapes = candidateShapes,
                        targetGoBack = st.goBack,
                        fallbackToAll = true,
                    )

                    val currentIdx = directionalStops.indexOfFirst { it.id == st.id }
                        .takeIf { it >= 0 }
                        ?: directionalStops.indexOfFirst { it.nameZh == resolvedNameZh }
                    val subsequentOffsets = LinkedHashMap<String, Int>()
                    if (currentIdx >= 0) {
                        for (idx in (currentIdx + 1) until directionalStops.size) {
                            val passName = directionalStops[idx].nameZh
                            if (passName.isNotBlank() && passName != resolvedNameZh) {
                                subsequentOffsets.putIfAbsent(passName, idx - currentIdx)
                            }
                        }
                    }
                    val passingNames =
                        LinkedHashSet<String>(directionalStops.size + allRouteStops.size)
                    for (idx in directionalStops.indices) {
                        val passName = directionalStops[idx].nameZh
                        if (passName.isNotBlank() && passName != resolvedNameZh) {
                            passingNames.add(passName)
                        }
                    }
                    for (idx in allRouteStops.indices) {
                        val passName = allRouteStops[idx].nameZh
                        if (passName.isNotBlank() && passName != resolvedNameZh) {
                            passingNames.add(passName)
                        }
                    }

                    routeEntriesByKey[dedupKey] = StopRouteEntry(
                        lineKey = lineKey,
                        mainRouteId = mainRouteId,
                        routeName = routeName,
                        goBack = st.goBack,
                        departureZh = meta?.departureZh.orEmpty(),
                        destinationZh = meta?.destinationZh.orEmpty(),
                        providerName = meta?.providerName.orEmpty(),
                        stopId = st.id,
                        seqNo = st.seqNo,
                        passingStopNames = passingNames,
                        subsequentStopOffsets = subsequentOffsets,
                    )
                    routeLookupContextByLineKey.putIfAbsent(
                        lineKey,
                        Triple(mainRouteId, pathAttrId, routeName),
                    )

                    if (lines.isNotEmpty()) {
                        val existingLines = routeLinesByLineKey[lineKey].orEmpty()
                        routeLinesByLineKey[lineKey] = existingLines + lines
                        for (pts in lines) {
                            if (pts.size >= 2) {
                                servingRouteLines.add(
                                    TaggedRoutePolyline(
                                        lineKey = lineKey,
                                        mainRouteId = mainRouteId,
                                        routeName = routeName,
                                        goBack = st.goBack,
                                        stopId = st.id,
                                        points = pts,
                                    ),
                                )
                            }
                        }
                    }
                }
            }

            val servingDirectionsSet = routeEntriesByKey.values
                .mapTo(HashSet()) { it.lineKey to it.goBack }
            val oppositeRouteLines = ArrayList<TaggedRoutePolyline>()
            for ((lineKey, ctx) in routeLookupContextByLineKey) {
                val (mainRouteId, pathAttrId, routeName) = ctx
                for (oppGoBack in listOf("0", "1")) {
                    if ((lineKey to oppGoBack) in servingDirectionsSet) continue
                    val allRouteStops = stopsByRoute[mainRouteId].orEmpty()
                    val candidateShapes = selectDirectionalShapes(
                        shapeIndex = shapeIndex,
                        mainRouteId = mainRouteId,
                        pathAttrId = pathAttrId,
                        targetGoBack = oppGoBack,
                    )
                    val (_, oppLines) = resolveDirectionStopsAndLines(
                        allRouteStops = allRouteStops,
                        candidateShapes = candidateShapes,
                        targetGoBack = oppGoBack,
                        fallbackToAll = false,
                    )
                    for (pts in oppLines) {
                        if (pts.size >= 2) {
                            oppositeRouteLines.add(
                                TaggedRoutePolyline(
                                    lineKey = lineKey,
                                    mainRouteId = mainRouteId,
                                    routeName = routeName,
                                    goBack = oppGoBack,
                                    stopId = null,
                                    points = pts,
                                ),
                            )
                        }
                    }
                }
            }

            val sortedRoutes = routeEntriesByKey.values.sortedWith(
                compareBy<StopRouteEntry> { it.routeName.length }
                    .thenBy { it.routeName }
                    .thenBy { it.goBack },
            )

            val topTargets = sortedRoutes.asSequence()
                .mapNotNull { entry ->
                    val target = if (entry.goBack == "1") entry.departureZh else entry.destinationZh
                    target.takeIf { it.isNotBlank() }
                }
                .distinct()
                .take(2)
                .toList()
            val directionHint = when {
                topTargets.isNotEmpty() -> "往" + topTargets.joinToString("、")
                address.isNotBlank() -> address
                else -> ""
            }

            builtClusters.add(
                StopLocationCluster(
                    code = code,
                    nameZh = resolvedNameZh,
                    latitude = avgLat,
                    longitude = avgLon,
                    address = address,
                    directionHint = directionHint,
                    stopIds = stopIds,
                    routes = sortedRoutes,
                    routeLinesByLineKey = routeLinesByLineKey,
                    servingRouteLines = servingRouteLines,
                    oppositeRouteLines = oppositeRouteLines,
                ),
            )
        }

        SelectedStopGroupOverlay(
            stopNameZh = resolvedNameZh,
            selectedClusterCode = selectedClusterCode,
            clusters = builtClusters,
        )
    }

    private fun indexToClusterCode(index: Int): String {
        if (index in 0..25) return ('A' + index).toString()
        val first = ('A' + (index / 26 - 1).coerceAtLeast(0))
        val second = ('A' + (index % 26))
        return "$first$second"
    }

    suspend fun getRouteOverlayForStaticRoute(
        mainRouteId: Int,
        preferredGoBack: String = "0",
    ): SelectedBusRouteOverlay? = withContext(Dispatchers.IO) {
        ensureRoutesLoaded()
        val meta = routesById?.get(mainRouteId)
            ?: routesByPathAttr?.get(mainRouteId)
            ?: return@withContext null
        val resolved = resolveStopsAndRouteLines(
            mainRouteId = meta.id,
            pathAttrId = meta.pathAttributeId,
            goBack = preferredGoBack,
        )
        val anchorStop = resolved.stops.firstOrNull()
        val anchorPoint = resolved.routeLines.firstOrNull()?.firstOrNull()
        val lon = anchorStop?.longitude ?: anchorPoint?.longitude() ?: 121.5175
        val lat = anchorStop?.latitude ?: anchorPoint?.latitude() ?: 25.0462

        val syntheticBus = BusInfo(
            busId = "ROUTE-${meta.id}-$preferredGoBack",
            routeId = meta.id.toString(),
            mainRouteId = meta.id,
            pathAttributeId = meta.pathAttributeId,
            routeName = meta.nameZh,
            subRouteName = meta.pathAttributeName,
            departureZh = meta.departureZh,
            destinationZh = meta.destinationZh,
            providerName = meta.providerName,
            goBack = preferredGoBack,
            longitude = lon,
            latitude = lat,
            speed = 0,
            azimuth = 0f,
            carType = "0",
            dutyStatus = BusInfo.DUTY_INACTIVE_ROUTE,
            busStatus = "0",
            dataTime = "",
            dataTimeEpochMillis = null,
        )
        SelectedBusRouteOverlay(
            bus = syntheticBus,
            routeLines = resolved.routeLines,
            stops = resolved.stops,
            oppositeRouteLines = resolved.oppositeRouteLines,
            oppositeStops = resolved.oppositeStops,
        )
    }

    suspend fun getRouteOverlayForBus(bus: BusInfo): SelectedBusRouteOverlay = withContext(Dispatchers.IO) {
        ensureRoutesLoaded()
        val rawIdInt = bus.routeId.toIntOrNull()
        val mainRouteId = bus.mainRouteId
            ?: rawIdInt?.let { routesByPathAttr?.get(it)?.id ?: routesById?.get(it)?.id }
        val pathAttrId = bus.pathAttributeId ?: rawIdInt
        val resolved = resolveStopsAndRouteLines(
            mainRouteId = mainRouteId,
            pathAttrId = pathAttrId,
            goBack = bus.goBack,
        )

        SelectedBusRouteOverlay(
            bus = bus,
            routeLines = resolved.routeLines,
            stops = resolved.stops,
            oppositeRouteLines = resolved.oppositeRouteLines,
            oppositeStops = resolved.oppositeStops,
        )
    }

    private data class ResolvedDirectionalOverlayData(
        val stops: List<BusStop>,
        val routeLines: List<List<Point>>,
        val oppositeStops: List<BusStop>,
        val oppositeRouteLines: List<List<Point>>,
    )

    private suspend fun resolveStopsAndRouteLines(
        mainRouteId: Int?,
        pathAttrId: Int?,
        goBack: String,
    ): ResolvedDirectionalOverlayData {
        val stopsByRoute = awaitStopsIndex()
        val shapeIndex = awaitShapesIndex()

        val allRouteStops = when {
            mainRouteId != null && !stopsByRoute[mainRouteId].isNullOrEmpty() ->
                stopsByRoute[mainRouteId].orEmpty()

            pathAttrId != null && !stopsByRoute[pathAttrId].isNullOrEmpty() ->
                stopsByRoute[pathAttrId].orEmpty()

            else -> emptyList()
        }

        val primaryCandidateShapes = selectDirectionalShapes(
            shapeIndex = shapeIndex,
            mainRouteId = mainRouteId,
            pathAttrId = pathAttrId,
            targetGoBack = goBack,
        )

        val (primaryStops, primaryLines) = resolveDirectionStopsAndLines(
            allRouteStops = allRouteStops,
            candidateShapes = primaryCandidateShapes,
            targetGoBack = goBack,
            fallbackToAll = true,
        )

        val oppositeGoBack = when (goBack) {
            "0" -> "1"
            "1" -> "0"
            else -> null
        }
        val (oppositeStops, oppositeLines) = if (oppositeGoBack != null) {
            val oppositeCandidateShapes = selectDirectionalShapes(
                shapeIndex = shapeIndex,
                mainRouteId = mainRouteId,
                pathAttrId = pathAttrId,
                targetGoBack = oppositeGoBack,
            )
            resolveDirectionStopsAndLines(
                allRouteStops = allRouteStops,
                candidateShapes = oppositeCandidateShapes,
                targetGoBack = oppositeGoBack,
                fallbackToAll = false,
            )
        } else {
            emptyList<BusStop>() to emptyList()
        }

        return ResolvedDirectionalOverlayData(
            stops = primaryStops,
            routeLines = primaryLines,
            oppositeStops = oppositeStops,
            oppositeRouteLines = oppositeLines,
        )
    }

    /**
     * Picks sub-route shapes if they cover [targetGoBack]; otherwise supplements with
     * canonical main-route shapes (`subRouteId == -1` preferred) so opposite directions
     * and main routes never lose geometry when a sub-route only defines one direction.
     */
    private fun selectDirectionalShapes(
        shapeIndex: ShapeIndex,
        mainRouteId: Int?,
        pathAttrId: Int?,
        targetGoBack: String,
    ): List<BusShapeRecord> {
        val goBackInt = targetGoBack.toIntOrNull()
        val subShapes = if (pathAttrId != null) {
            shapeIndex.bySubRouteId[pathAttrId].orEmpty()
        } else {
            emptyList()
        }
        val subHasTargetDirection = if (goBackInt == 0 || goBackInt == 1) {
            subShapes.any { it.goBack == goBackInt || it.goBack == 2 }
        } else {
            subShapes.isNotEmpty()
        }
        if (subHasTargetDirection) return subShapes

        val mainShapes = if (mainRouteId != null) {
            val allMain = shapeIndex.byRouteId[mainRouteId].orEmpty()
            val canonical = allMain.filter { it.subRouteId == -1 }
            val canonicalHasDir = if (goBackInt == 0 || goBackInt == 1) {
                canonical.any { it.goBack == goBackInt || it.goBack == 2 }
            } else {
                canonical.isNotEmpty()
            }
            if (canonicalHasDir) canonical else allMain
        } else {
            emptyList()
        }
        return mainShapes.ifEmpty { subShapes }
    }

    private fun resolveDirectionStopsAndLines(
        allRouteStops: List<BusStop>,
        candidateShapes: List<BusShapeRecord>,
        targetGoBack: String,
        fallbackToAll: Boolean,
    ): Pair<List<BusStop>, List<List<Point>>> {
        val goBackInt = targetGoBack.toIntOrNull()
        val directionalStops = if (targetGoBack == "0" || targetGoBack == "1") {
            val filtered = allRouteStops.filter { it.goBack == targetGoBack }
            if (filtered.isEmpty() && fallbackToAll) allRouteStops else filtered
        } else {
            allRouteStops
        }.sortedWith(compareBy<BusStop> { it.goBack }.thenBy { it.seqNo })

        val matchedShapes = if (goBackInt != null && (goBackInt == 0 || goBackInt == 1)) {
            val strict = candidateShapes.filter { it.goBack == goBackInt }
            if (strict.isNotEmpty()) {
                strict
            } else {
                val withBoth = candidateShapes.filter { it.goBack == 2 }
                if (withBoth.isNotEmpty()) {
                    withBoth
                } else if (fallbackToAll) {
                    candidateShapes
                } else {
                    emptyList()
                }
            }
        } else {
            candidateShapes
        }

        val rawLines: List<List<Point>> = matchedShapes
            .flatMap { it.lines }
            .filter { it.size >= 2 }
            .ifEmpty {
                if (directionalStops.size >= 2) {
                    listOf(directionalStops.map { Point.fromLngLat(it.longitude, it.latitude) })
                } else {
                    emptyList()
                }
            }

        val orientedLines = orientLinesAlongStops(rawLines, directionalStops)
        return directionalStops to orientedLines
    }

    /**
     * Ensures each polyline segment points along the travel direction of [stops] (increasing seqNo)
     * so MapLibre `symbol-placement: "line"` places `>` chevron symbols pointing in the bus travel direction.
     */
    private fun orientLinesAlongStops(
        lines: List<List<Point>>,
        stops: List<BusStop>,
    ): List<List<Point>> {
        if (lines.isEmpty() || stops.size < 2) return lines
        return lines.map { segment ->
            if (segment.size < 2) return@map segment
            val firstPt = segment.first()
            val lastPt = segment.last()
            val startStopIdx = findNearestStopIndex(firstPt, stops)
            val endStopIdx = findNearestStopIndex(lastPt, stops)
            if (startStopIdx > endStopIdx) {
                segment.asReversed()
            } else if (startStopIdx == endStopIdx && stops.size >= 2) {
                val firstStop = stops.first()
                val lastStop = stops.last()
                val dFirstToStart = sqDist(
                    firstPt.longitude(),
                    firstPt.latitude(),
                    firstStop.longitude,
                    firstStop.latitude
                )
                val dLastToStart = sqDist(
                    lastPt.longitude(),
                    lastPt.latitude(),
                    firstStop.longitude,
                    firstStop.latitude
                )
                val dFirstToEnd = sqDist(
                    firstPt.longitude(),
                    firstPt.latitude(),
                    lastStop.longitude,
                    lastStop.latitude
                )
                val dLastToEnd = sqDist(
                    lastPt.longitude(),
                    lastPt.latitude(),
                    lastStop.longitude,
                    lastStop.latitude
                )
                if (dLastToStart + dFirstToEnd < dFirstToStart + dLastToEnd) {
                    segment.asReversed()
                } else {
                    segment
                }
            } else {
                segment
            }
        }
    }

    private fun findNearestStopIndex(pt: Point, stops: List<BusStop>): Int {
        var bestIdx = 0
        var bestDist = Double.MAX_VALUE
        val lon = pt.longitude()
        val lat = pt.latitude()
        for (i in stops.indices) {
            val s = stops[i]
            val d = sqDist(lon, lat, s.longitude, s.latitude)
            if (d < bestDist) {
                bestDist = d
                bestIdx = i
            }
        }
        return bestIdx
    }

    private fun sqDist(lon1: Double, lat1: Double, lon2: Double, lat2: Double): Double {
        val dx = lon1 - lon2
        val dy = lat1 - lat2
        return dx * dx + dy * dy
    }

    private suspend fun loadStopsIndex(): Map<Int, List<BusStop>> = stopsMutex.withLock {
        parseCachedOrRefetchGz(
            fileName = "GetStop.gz",
            maxAgeMillis = 24 * 3600_000L,
        ) { gzFile ->
            val map = HashMap<Int, MutableList<BusStop>>(1024)
            FileInputStream(gzFile).use { fis ->
                openJsonReaderFromGz(fis).use { reader ->
                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "BusInfo" -> {
                                reader.beginArray()
                                while (reader.hasNext()) {
                                    val stop = readBusStop(reader)
                                    if (stop != null) {
                                        map.getOrPut(stop.routeId) { ArrayList() }.add(stop)
                                    }
                                }
                                reader.endArray()
                            }

                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()
                }
            }
            if (map.isEmpty()) {
                throw IllegalStateException("GetStop.gz contained no valid stops")
            }
            map
        }
    }

    private suspend fun loadShapesIndex(): ShapeIndex = shapesMutex.withLock {
        parseCachedOrRefetchGz(
            fileName = "GetBusShape.gz",
            maxAgeMillis = 24 * 3600_000L,
        ) { gzFile ->
            val bySub = HashMap<Int, MutableList<BusShapeRecord>>(256)
            val byRoute = HashMap<Int, MutableList<BusShapeRecord>>(1024)

            FileInputStream(gzFile).use { fis ->
                openJsonReaderFromGz(fis).use { reader ->
                    if (reader.peek() == JsonToken.BEGIN_ARRAY) {
                        reader.beginArray()
                        while (reader.hasNext()) {
                            val rec = readShapeRecord(reader)
                            if (rec != null) {
                                byRoute.getOrPut(rec.routeId) { ArrayList() }.add(rec)
                                if (rec.subRouteId > 0) {
                                    bySub.getOrPut(rec.subRouteId) { ArrayList() }.add(rec)
                                }
                            }
                        }
                        reader.endArray()
                    } else {
                        reader.beginObject()
                        while (reader.hasNext()) {
                            when (reader.nextName()) {
                                "BusInfo" -> {
                                    reader.beginArray()
                                    while (reader.hasNext()) {
                                        val rec = readShapeRecord(reader)
                                        if (rec != null) {
                                            byRoute.getOrPut(rec.routeId) { ArrayList() }.add(rec)
                                            if (rec.subRouteId > 0) {
                                                bySub.getOrPut(rec.subRouteId) { ArrayList() }
                                                    .add(rec)
                                            }
                                        }
                                    }
                                    reader.endArray()
                                }

                                else -> reader.skipValue()
                            }
                        }
                        reader.endObject()
                    }
                }
            }
            if (byRoute.isEmpty()) {
                throw IllegalStateException("GetBusShape.gz contained no valid shapes")
            }
            ShapeIndex(bySubRouteId = bySub, byRouteId = byRoute)
        }
    }

    /**
     * Parses a cached `.gz` dataset, and if the cached file is truncated or corrupted,
     * deletes it and immediately re-fetches a fresh copy bypassing HTTP cache.
     */
    private fun <T> parseCachedOrRefetchGz(
        fileName: String,
        maxAgeMillis: Long,
        parser: (File) -> T,
    ): T {
        val initialFile = fetchOrUseCachedGz(
            fileName = fileName,
            maxAgeMillis = maxAgeMillis,
            forceNetwork = false,
        )
        return try {
            parser(initialFile)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            initialFile.delete()
            val freshFile = fetchOrUseCachedGz(
                fileName = fileName,
                maxAgeMillis = maxAgeMillis,
                forceNetwork = true,
            )
            try {
                parser(freshFile)
            } catch (ce: CancellationException) {
                throw ce
            } catch (retryEx: Exception) {
                freshFile.delete()
                throw retryEx
            }
        }
    }

    private fun fetchOrUseCachedGz(
        fileName: String,
        maxAgeMillis: Long,
        forceNetwork: Boolean = false,
    ): File {
        val target = File(cacheDir, fileName)
        val now = System.currentTimeMillis()
        if (!forceNetwork &&
            target.exists() &&
            target.length() > 128 &&
            (now - target.lastModified()) < maxAgeMillis
        ) {
            return target
        }

        val tmp = File.createTempFile("dl_${fileName.replace('.', '_')}_", ".tmp", cacheDir)
        try {
            val reqBuilder = Request.Builder().url("$BASE_URL/$fileName")
            if (forceNetwork) {
                reqBuilder.cacheControl(CacheControl.FORCE_NETWORK)
            }
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    tmp.delete()
                    if (!forceNetwork && target.exists() && target.length() > 128) return target
                    throw IllegalStateException("Download $fileName failed: HTTP ${resp.code}")
                }
                resp.body.byteStream().use { input ->
                    tmp.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            }
            if (tmp.length() <= 128L) {
                tmp.delete()
                if (!forceNetwork && target.exists() && target.length() > 128) return target
                throw IllegalStateException("Downloaded $fileName is unexpectedly empty (${tmp.length()} bytes)")
            }
            if (target.exists() && !target.delete()) {
                // Overwrite via stream copy if file handle prevents delete
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
                return target
            }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            return target
        } catch (ce: CancellationException) {
            tmp.delete()
            throw ce
        } catch (e: Exception) {
            tmp.delete()
            if (!forceNetwork && target.exists() && target.length() > 128) return target
            throw e
        }
    }

    private fun openJsonReaderFromGz(rawStream: InputStream): JsonReader {
        val buffered = BufferedInputStream(rawStream, 32 * 1024)
        buffered.mark(4)
        val b0 = buffered.read()
        val b1 = buffered.read()
        buffered.reset()
        val decodedStream = if (b0 == 0x1f && b1 == 0x8b) {
            GZIPInputStream(buffered, 32 * 1024)
        } else {
            buffered
        }
        val charReader =
            BufferedReader(InputStreamReader(decodedStream, StandardCharsets.UTF_8), 16 * 1024)
        charReader.mark(2)
        if (charReader.read() != 0xFEFF) {
            charReader.reset()
        }
        return JsonReader(charReader).apply {
            isLenient = true
        }
    }

    private fun readRouteMeta(reader: JsonReader): BusRouteMeta? {
        var id = -1
        var pathAttrId = -1
        var nameZh = ""
        var nameEn = ""
        var pathAttrName = ""
        var departureZh = ""
        var destinationZh = ""
        var providerName = ""

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "Id" -> id = reader.nextIntSafe(-1)
                "pathAttributeId" -> pathAttrId = reader.nextIntSafe(-1)
                "nameZh" -> nameZh = reader.nextStringSafe()
                "nameEn" -> nameEn = reader.nextStringSafe()
                "pathAttributeName" -> pathAttrName = reader.nextStringSafe()
                "departureZh" -> departureZh = reader.nextStringSafe()
                "destinationZh" -> destinationZh = reader.nextStringSafe()
                "providerName" -> providerName = reader.nextStringSafe()
                else -> reader.skipValue()
            }
        }
        reader.endObject()

        if (id <= 0) return null
        val effectivePathAttr = if (pathAttrId > 0) pathAttrId else id
        return BusRouteMeta(
            id = id,
            pathAttributeId = effectivePathAttr,
            nameZh = nameZh.ifBlank { pathAttrName },
            nameEn = nameEn,
            pathAttributeName = pathAttrName,
            departureZh = departureZh,
            destinationZh = destinationZh,
            providerName = providerName,
        )
    }

    private fun readLiveBus(
        reader: JsonReader,
        byPath: Map<Int, BusRouteMeta>,
        byId: Map<Int, BusRouteMeta>,
    ): BusInfo? {
        var busId = ""
        var routeId = ""
        var goBack = "0"
        var lon = Double.NaN
        var lat = Double.NaN
        var speed = 0
        var azimuth = 0f
        var carType = "0"
        var dutyStatus = "0"
        var busStatus = "0"
        var dataTime = ""

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "BusID" -> busId = reader.nextStringSafe()
                "RouteID" -> routeId = reader.nextStringSafe()
                "GoBack" -> goBack = reader.nextStringSafe()
                "Longitude" -> lon = reader.nextDoubleSafe()
                "Latitude" -> lat = reader.nextDoubleSafe()
                "Speed" -> speed = reader.nextDoubleSafe(0.0).toInt()
                "Azimuth" -> azimuth = reader.nextFloatSafe(0f)
                "CarType" -> carType = reader.nextStringSafe()
                "DutyStatus" -> dutyStatus = reader.nextStringSafe()
                "BusStatus" -> busStatus = reader.nextStringSafe()
                "DataTime" -> dataTime = reader.nextStringSafe()
                else -> reader.skipValue()
            }
        }
        reader.endObject()

        if (busId.isBlank()) return null
        if (dutyStatus == "2" || busStatus == "99") return null
        if (lon.isNaN() || lat.isNaN()) return null
        if (lon !in 120.5..122.3 || lat !in 24.4..25.6) return null

        val ridInt = routeId.toIntOrNull()
        val routeMeta = ridInt?.let { byPath[it] ?: byId[it] }
        val displayRouteName = routeMeta?.nameZh?.takeIf { it.isNotBlank() }
            ?: routeId.takeIf { it.isNotBlank() && it != "0" }
            ?: busId

        return BusInfo(
            busId = busId,
            routeId = routeId,
            mainRouteId = routeMeta?.id,
            pathAttributeId = routeMeta?.pathAttributeId ?: ridInt,
            routeName = displayRouteName,
            subRouteName = routeMeta?.pathAttributeName.orEmpty(),
            departureZh = routeMeta?.departureZh.orEmpty(),
            destinationZh = routeMeta?.destinationZh.orEmpty(),
            providerName = routeMeta?.providerName.orEmpty(),
            goBack = goBack,
            longitude = lon,
            latitude = lat,
            speed = speed,
            azimuth = azimuth,
            carType = carType,
            dutyStatus = dutyStatus,
            busStatus = busStatus,
            dataTime = dataTime,
            dataTimeEpochMillis = TaipeiTimeParser.parseTaipeiDataTimeMillis(dataTime),
        )
    }

    private fun readBusStop(reader: JsonReader): BusStop? {
        var id = -1
        var routeId = -1
        var nameZh = ""
        var nameEn = ""
        var seqNo = 0
        var goBack = "0"
        var lon = Double.NaN
        var lat = Double.NaN
        var showLon = Double.NaN
        var showLat = Double.NaN
        var address = ""

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "Id" -> id = reader.nextIntSafe(-1)
                "routeId" -> routeId = reader.nextIntSafe(-1)
                "nameZh" -> nameZh = reader.nextStringSafe()
                "nameEn" -> nameEn = reader.nextStringSafe()
                "seqNo" -> seqNo = reader.nextIntSafe(0)
                "goBack" -> goBack = reader.nextStringSafe()
                "longitude" -> lon = reader.nextDoubleSafe()
                "latitude" -> lat = reader.nextDoubleSafe()
                "showLon" -> showLon = reader.nextDoubleSafe()
                "showLat" -> showLat = reader.nextDoubleSafe()
                "address" -> address = reader.nextStringSafe()
                else -> reader.skipValue()
            }
        }
        reader.endObject()

        val finalLon = if (!showLon.isNaN() && showLon in 120.5..122.3) showLon else lon
        val finalLat = if (!showLat.isNaN() && showLat in 24.4..25.6) showLat else lat
        if (id <= 0 || routeId <= 0 || finalLon.isNaN() || finalLat.isNaN()) return null
        if (finalLon !in 120.5..122.3 || finalLat !in 24.4..25.6) return null

        return BusStop(
            id = id,
            routeId = routeId,
            nameZh = nameZh,
            nameEn = nameEn,
            seqNo = seqNo,
            goBack = goBack,
            longitude = finalLon,
            latitude = finalLat,
            address = address,
        )
    }

    private fun readShapeRecord(reader: JsonReader): BusShapeRecord? {
        var routeId = -1
        var subRouteId = -1
        var goBack = -1
        var wkt = ""
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "RouteID" -> routeId = reader.nextIntSafe(-1)
                "SubRouteID" -> subRouteId = reader.nextIntSafe(-1)
                "GoBack" -> goBack = reader.nextIntSafe(-1)
                "wkt" -> wkt = reader.nextStringSafe()
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        if (routeId <= 0 || wkt.isBlank()) return null
        return BusShapeRecord(
            routeId = routeId,
            subRouteId = subRouteId,
            goBack = goBack,
            wkt = wkt,
        )
    }

    companion object {
        private const val BASE_URL = "https://tcgbusfs.blob.core.windows.net/blobbus"
    }
}
