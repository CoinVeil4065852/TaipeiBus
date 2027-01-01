package com.example.taipeibus.backend.upstream

import com.example.taipeibus.proto.v1.BusRecord
import com.example.taipeibus.proto.v1.EstimateRecord
import com.example.taipeibus.proto.v1.RouteMetaRecord
import com.example.taipeibus.shared.CoordPacker
import com.example.taipeibus.shared.TaipeiTimeUtils
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.slf4j.LoggerFactory
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPInputStream
import kotlin.math.roundToInt

class BusUpstreamClient(
    private val httpClient: OkHttpClient,
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val eventFeedFileName: String? = defaultEventFeedForBaseUrl(baseUrl),
    private val fallbackEventFeedFileName: String? =
        if (eventFeedFileName == BUS_SEAT_EVENT_FEED) GET_BUS_EVENT_FEED else null,
) : BusUpstreamSource {

    private val logger = LoggerFactory.getLogger(BusUpstreamClient::class.java)

    private data class ConditionalHeaders(
        val etag: String?,
        val lastModified: String?,
    )

    private data class RawBusEvent(
        val busId: String,
        val routeIdInt: Int?,
        val goBack: Int?,
        val stopId: Int,
        val carOnStop: Int?,
        val occupancyLevel: Int?,
        val passengerCount: Int?,
        val dataTimeEpochMs: Long,
    )

    private sealed interface EventFetchResult {
        data class Updated(val events: Map<String, RawBusEvent>) : EventFetchResult
        data object NotModified : EventFetchResult
        data object NotFound : EventFetchResult
        data object Failed : EventFetchResult
    }

    private val conditionalCache = ConcurrentHashMap<String, ConditionalHeaders>()

    @Volatile
    private var activeEventFeed: String? = eventFeedFileName

    @Volatile
    private var lastRawBusBatch: LiveBusBatch? = null

    @Volatile
    private var lastEventsByBusId: Map<String, RawBusEvent> = emptyMap()

    override suspend fun fetchRoutes(): RouteCatalogData = withContext(Dispatchers.IO) {
        streamGzJson("GetRoute.gz") { reader ->
            val parsedById = HashMap<Int, RouteMetaRecord>(1024)
            val pathAttrToMain = HashMap<Int, Int>(2048)

            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "BusInfo" -> {
                        reader.beginArray()
                        while (reader.hasNext()) {
                            val meta = readRouteMeta(reader) ?: continue
                            val existing = parsedById[meta.id]
                            if (existing == null || routeMainScore(meta) > routeMainScore(existing)) {
                                parsedById[meta.id] = meta
                            }
                            pathAttrToMain[meta.path_attribute_id] = meta.id
                        }
                        reader.endArray()
                    }
                    else -> reader.skipValue()
                }
            }
            reader.endObject()

            if (parsedById.isEmpty()) {
                throw IllegalStateException("${feedUrl("GetRoute.gz")} contained no valid routes")
            }
            RouteCatalogData(
                byId = parsedById,
                pathAttrToMainId = pathAttrToMain,
            )
        }
    }

    override suspend fun fetchStops(): Map<Int, List<RawBusStop>> = withContext(Dispatchers.IO) {
        streamGzJson("GetStop.gz") { reader ->
            val map = HashMap<Int, MutableList<RawBusStop>>(1024)
            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "BusInfo" -> {
                        reader.beginArray()
                        while (reader.hasNext()) {
                            val stop = readBusStop(reader) ?: continue
                            map.getOrPut(stop.routeId) { ArrayList() }.add(stop)
                        }
                        reader.endArray()
                    }
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
            if (map.isEmpty()) {
                throw IllegalStateException("${feedUrl("GetStop.gz")} contained no valid stops")
            }
            map
        }
    }

    override suspend fun fetchShapes(): List<RawBusShape> = withContext(Dispatchers.IO) {
        streamGzJson("GetBusShape.gz") { reader ->
            val list = ArrayList<RawBusShape>(2048)
            if (reader.peek() == JsonToken.BEGIN_ARRAY) {
                reader.beginArray()
                while (reader.hasNext()) {
                    val rec = readShapeRecord(reader) ?: continue
                    list.add(rec)
                }
                reader.endArray()
            } else {
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "BusInfo" -> {
                            reader.beginArray()
                            while (reader.hasNext()) {
                                val rec = readShapeRecord(reader) ?: continue
                                list.add(rec)
                            }
                            reader.endArray()
                        }
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
            }
            if (list.isEmpty()) {
                throw IllegalStateException("${feedUrl("GetBusShape.gz")} contained no valid shapes")
            }
            list
        }
    }

    override suspend fun fetchLiveBuses(routeCatalog: RouteCatalogData): LiveBusBatch? =
        coroutineScope {
            val busDeferred = async(Dispatchers.IO) { fetchRawLiveBuses(routeCatalog) }
            val eventDeferred = async(Dispatchers.IO) { fetchBusEventsConditional() }
            val rawBusBatch = busDeferred.await()
            val eventsUpdate = eventDeferred.await()

            if (rawBusBatch == null && eventsUpdate == null) {
                return@coroutineScope null
            }

            val effectiveBatch = rawBusBatch ?: lastRawBusBatch ?: return@coroutineScope null
            if (rawBusBatch != null) {
                lastRawBusBatch = rawBusBatch
            }

            val effectiveEvents = if (eventsUpdate != null) {
                lastEventsByBusId = eventsUpdate
                eventsUpdate
            } else {
                lastEventsByBusId
            }

            if (effectiveEvents.isEmpty()) {
                return@coroutineScope effectiveBatch
            }

            val mergedBuses = HashMap<String, BusRecord>(effectiveBatch.buses.size)
            for ((busId, bus) in effectiveBatch.buses) {
                val evt = effectiveEvents[busId]
                mergedBuses[busId] = if (evt != null) {
                    mergeEventIntoBus(bus, evt, routeCatalog)
                } else {
                    bus
                }
            }

            LiveBusBatch(
                updateTime = effectiveBatch.updateTime,
                buses = mergedBuses,
            )
        }

    private fun fetchRawLiveBuses(routeCatalog: RouteCatalogData): LiveBusBatch? {
        return streamGzJsonConditional("GetBusData.gz") { reader ->
            var updateTime = ""
            val buses = HashMap<String, BusRecord>(2500)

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
                            val bus = readLiveBus(reader, routeCatalog) ?: continue
                            buses[bus.bus_id] = bus
                        }
                        reader.endArray()
                    }

                    else -> reader.skipValue()
                }
            }
            reader.endObject()

            LiveBusBatch(
                updateTime = updateTime,
                buses = buses,
            )
        }
    }

    private fun fetchBusEventsConditional(): Map<String, RawBusEvent>? {
        val currentFeed = activeEventFeed ?: return null
        return when (val result = fetchEventFeedOnce(currentFeed)) {
            is EventFetchResult.Updated -> result.events
            EventFetchResult.NotModified, EventFetchResult.Failed -> null
            EventFetchResult.NotFound -> {
                val fallback = fallbackEventFeedFileName
                if (fallback != null && fallback != currentFeed) {
                    activeEventFeed = fallback
                    logger.info(
                        "Upstream event feed '{}' returned 404 for {}; falling back to '{}'",
                        currentFeed,
                        baseUrl,
                        fallback,
                    )
                    when (val fallbackResult = fetchEventFeedOnce(fallback)) {
                        is EventFetchResult.Updated -> fallbackResult.events
                        EventFetchResult.NotModified, EventFetchResult.NotFound, EventFetchResult.Failed -> null
                    }
                } else {
                    null
                }
            }
        }
    }

    private fun fetchEventFeedOnce(fileName: String): EventFetchResult {
        return try {
            val url = feedUrl(fileName)
            val cached = conditionalCache[fileName]
            val reqBuilder = Request.Builder()
                .url(url)
                .header(
                    "User-Agent",
                    "TaipeiBusBackend/1.0 (+https://github.com/CoinVeil4065852/TaipeiBus)"
                )
                .cacheControl(CacheControl.FORCE_NETWORK)
            cached?.etag?.takeIf { it.isNotBlank() }?.let {
                reqBuilder.header("If-None-Match", it)
            }
            cached?.lastModified?.takeIf { it.isNotBlank() }?.let {
                reqBuilder.header("If-Modified-Since", it)
            }

            httpClient.newCall(reqBuilder.build()).execute().use { response ->
                when {
                    response.code == 304 -> EventFetchResult.NotModified
                    response.code == 404 -> EventFetchResult.NotFound
                    !response.isSuccessful -> {
                        logger.warn("Upstream {} failed: HTTP {}", url, response.code)
                        EventFetchResult.Failed
                    }

                    else -> {
                        val parsed =
                            openJsonReaderFromGz(response.body.byteStream()).use { reader ->
                                parseBusEvents(reader)
                            }
                        val nextEtag = response.header("ETag")?.takeIf { it.isNotBlank() }
                        val nextLastMod =
                            response.header("Last-Modified")?.takeIf { it.isNotBlank() }
                        if (nextEtag != null || nextLastMod != null) {
                            conditionalCache[fileName] = ConditionalHeaders(nextEtag, nextLastMod)
                        }
                        EventFetchResult.Updated(parsed)
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            logger.warn(
                "Upstream event feed '{}' poll failed for {}: {}",
                fileName,
                baseUrl,
                e.message
            )
            EventFetchResult.Failed
        }
    }

    private fun parseBusEvents(reader: JsonReader): Map<String, RawBusEvent> {
        val events = HashMap<String, RawBusEvent>(1024)
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "BusInfo" -> {
                    reader.beginArray()
                    while (reader.hasNext()) {
                        val evt = readBusEvent(reader) ?: continue
                        events[evt.busId] = evt
                    }
                    reader.endArray()
                }

                else -> reader.skipValue()
            }
        }
        reader.endObject()
        return events
    }

    private fun readBusEvent(reader: JsonReader): RawBusEvent? {
        var busId = ""
        var routeIdStr: String? = null
        var goBack: Int? = null
        var stopId = 0
        var carOnStop: Int? = null
        var occupancyLevel: Int? = null
        var passengerCount: Int? = null
        var dataTime = ""

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "BusID" -> busId = reader.nextStringSafe().trim()
                "RouteID" -> {
                    val raw = reader.nextStringSafe().trim()
                    routeIdStr = raw.ifBlank { null }
                }

                "GoBack" -> {
                    val raw = reader.nextStringSafe().trim()
                    goBack = raw.toIntOrNull()
                }

                "StopID" -> stopId = reader.nextIntSafe(0)
                "CarOnStop" -> carOnStop = reader.nextOptionalInt()
                "Level" -> occupancyLevel = reader.nextOptionalInt()
                "RemainingNum" -> passengerCount = reader.nextOptionalInt()
                "DataTime" -> dataTime = reader.nextStringSafe()
                else -> reader.skipValue()
            }
        }
        reader.endObject()

        if (busId.isBlank()) return null
        val epochMs = TaipeiTimeUtils.parseTaipeiDataTimeMillis(dataTime) ?: 0L
        return RawBusEvent(
            busId = busId,
            routeIdInt = routeIdStr?.toIntOrNull(),
            goBack = goBack,
            stopId = stopId.coerceAtLeast(0),
            carOnStop = carOnStop?.takeIf { it in 0..1 },
            occupancyLevel = occupancyLevel?.takeIf { it in 0..2 },
            passengerCount = passengerCount?.takeIf { it >= 0 },
            dataTimeEpochMs = epochMs,
        )
    }

    private fun JsonReader.nextOptionalInt(): Int? {
        return when (peek()) {
            JsonToken.NULL -> {
                nextNull()
                null
            }

            JsonToken.NUMBER, JsonToken.STRING -> {
                val raw = nextString().trim()
                if (raw.isEmpty()) null else raw.toIntOrNull() ?: raw.toDoubleOrNull()?.toInt()
            }

            else -> {
                skipValue()
                null
            }
        }
    }

    private fun mergeEventIntoBus(
        bus: BusRecord,
        evt: RawBusEvent,
        routeCatalog: RouteCatalogData,
    ): BusRecord {
        val eventMainRouteId = evt.routeIdInt?.let {
            routeCatalog.pathAttrToMainId[it] ?: if (routeCatalog.byId.containsKey(it)) it else null
        } ?: 0
        val routeMatches = when {
            evt.routeIdInt != null && evt.routeIdInt > 0 && bus.path_attribute_id > 0 &&
                    evt.routeIdInt == bus.path_attribute_id -> true

            eventMainRouteId > 0 && bus.main_route_id > 0 && eventMainRouteId == bus.main_route_id -> true
            evt.routeIdInt == null || evt.routeIdInt <= 0 -> true
            else -> false
        }
        if (!routeMatches) return bus

        if (evt.goBack != null && evt.goBack in 0..1 && bus.go_back in 0..1 && evt.goBack != bus.go_back) {
            return bus
        }

        if (bus.data_time_epoch_ms > 0L && evt.dataTimeEpochMs > 0L &&
            (bus.data_time_epoch_ms - evt.dataTimeEpochMs) > EVENT_MAX_AGE_MS
        ) {
            return bus
        }

        val stopId = evt.stopId.coerceAtLeast(0)
        val carOnStopEncoded = when (evt.carOnStop) {
            0 -> 1
            1 -> 2
            else -> 0
        }
        val occupancyEncoded = when (evt.occupancyLevel) {
            0 -> 1
            1 -> 2
            2 -> 3
            else -> 0
        }
        val passengerEncoded = evt.passengerCount?.takeIf { it >= 0 }?.plus(1) ?: 0

        if (stopId == 0 && carOnStopEncoded == 0 && occupancyEncoded == 0 && passengerEncoded == 0) {
            return bus
        }
        return bus.copy(
            stop_id = stopId,
            car_on_stop = carOnStopEncoded,
            occupancy_level = occupancyEncoded,
            passenger_count_plus_one = passengerEncoded,
        )
    }

    override suspend fun fetchEstimates(): Map<Int, List<EstimateRecord>>? =
        withContext(Dispatchers.IO) {
            streamGzJsonConditional("GetEstimateTime.gz") { reader ->
                val byStop = HashMap<Int, MutableList<EstimateRecord>>(32_768)
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "BusInfo" -> {
                            reader.beginArray()
                            while (reader.hasNext()) {
                                var rId = -1
                                var sId = -1
                                var estSec = Int.MIN_VALUE
                                var goBackStr = ""

                                reader.beginObject()
                                while (reader.hasNext()) {
                                    when (reader.nextName()) {
                                        "RouteID" -> rId = reader.nextIntSafe(-1)
                                        "StopID" -> sId = reader.nextIntSafe(-1)
                                        "EstimateTime" -> estSec = reader.nextIntSafe(Int.MIN_VALUE)
                                        "GoBack" -> goBackStr = reader.nextStringSafe()
                                        else -> reader.skipValue()
                                    }
                                }
                                reader.endObject()

                                if (sId > 0 && estSec != Int.MIN_VALUE) {
                                    val rec = EstimateRecord(
                                        stop_id = sId,
                                        route_id = rId,
                                        estimate_seconds = estSec,
                                        go_back = parseGoBackUint(goBackStr),
                                    )
                                    byStop.getOrPut(sId) { ArrayList(2) }.add(rec)
                                }
                            }
                            reader.endArray()
                        }
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
                byStop
            }
        }

    private fun feedUrl(fileName: String): String = "${baseUrl.trimEnd('/')}/$fileName"

    private fun <T> streamGzJson(fileName: String, parser: (JsonReader) -> T): T {
        val url = feedUrl(fileName)
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "TaipeiBusBackend/1.0 (+https://github.com/CoinVeil4065852/TaipeiBus)")
            .cacheControl(CacheControl.FORCE_NETWORK)
            .build()

        httpClient.newCall(req).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Upstream $url failed: HTTP ${response.code}")
            }
            openJsonReaderFromGz(response.body.byteStream()).use { reader ->
                return parser(reader)
            }
        }
    }

    private fun <T> streamGzJsonConditional(fileName: String, parser: (JsonReader) -> T): T? {
        val url = feedUrl(fileName)
        val cached = conditionalCache[fileName]
        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", "TaipeiBusBackend/1.0 (+https://github.com/CoinVeil4065852/TaipeiBus)")
            .cacheControl(CacheControl.FORCE_NETWORK)
        cached?.etag?.takeIf { it.isNotBlank() }?.let {
            reqBuilder.header("If-None-Match", it)
        }
        cached?.lastModified?.takeIf { it.isNotBlank() }?.let {
            reqBuilder.header("If-Modified-Since", it)
        }

        httpClient.newCall(reqBuilder.build()).execute().use { response ->
            if (response.code == 304) {
                return null
            }
            if (!response.isSuccessful) {
                throw IllegalStateException("Upstream $url failed: HTTP ${response.code}")
            }
            val parsed = openJsonReaderFromGz(response.body.byteStream()).use { reader ->
                parser(reader)
            }
            val nextEtag = response.header("ETag")?.takeIf { it.isNotBlank() }
            val nextLastMod = response.header("Last-Modified")?.takeIf { it.isNotBlank() }
            if (nextEtag != null || nextLastMod != null) {
                conditionalCache[fileName] = ConditionalHeaders(nextEtag, nextLastMod)
            }
            return parsed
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
        val charReader = BufferedReader(InputStreamReader(decodedStream, StandardCharsets.UTF_8), 16 * 1024)
        charReader.mark(2)
        if (charReader.read() != 0xFEFF) {
            charReader.reset()
        }
        return JsonReader(charReader).apply {
            strictness = Strictness.LENIENT
        }
    }

    private fun readRouteMeta(reader: JsonReader): RouteMetaRecord? {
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
        return RouteMetaRecord(
            id = id,
            path_attribute_id = effectivePathAttr,
            name_zh = nameZh.ifBlank { pathAttrName },
            name_en = nameEn,
            path_attribute_name = pathAttrName,
            departure_zh = departureZh,
            destination_zh = destinationZh,
            provider_name = providerName,
        )
    }

    private fun readLiveBus(
        reader: JsonReader,
        routeCatalog: RouteCatalogData,
    ): BusRecord? {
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
                "Speed" -> speed = reader.nextDoubleSafe(0.0).toInt().coerceAtLeast(0)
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
        val resolvedMainId = ridInt?.let {
            routeCatalog.pathAttrToMainId[it] ?: if (routeCatalog.byId.containsKey(it)) it else null
        } ?: 0
        val routeMeta = if (resolvedMainId > 0) routeCatalog.byId[resolvedMainId] else null
        val fallbackName = if (routeMeta != null) {
            ""
        } else {
            routeId.takeIf { it.isNotBlank() && it != "0" } ?: busId
        }
        val normalizedAzimuth = ((azimuth % 360f) + 360f) % 360f
        val epochMs = TaipeiTimeUtils.parseTaipeiDataTimeMillis(dataTime) ?: 0L

        return BusRecord(
            bus_id = busId,
            main_route_id = resolvedMainId,
            path_attribute_id = ridInt ?: resolvedMainId,
            route_name_fallback = fallbackName,
            go_back = parseGoBackUint(goBack),
            lat_e6 = CoordPacker.toE6(lat),
            lon_e6 = CoordPacker.toE6(lon),
            speed = speed,
            azimuth_x10 = (normalizedAzimuth * 10f).roundToInt().coerceIn(0, 3600),
            car_type = carType.toIntOrNull()?.coerceAtLeast(0) ?: 0,
            duty_status = dutyStatus.toIntOrNull()?.coerceAtLeast(0) ?: 0,
            bus_status = busStatus.toIntOrNull()?.coerceAtLeast(0) ?: 0,
            data_time_epoch_ms = epochMs,
        )
    }

    private fun readBusStop(reader: JsonReader): RawBusStop? {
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

        return RawBusStop(
            id = id,
            routeId = routeId,
            nameZh = nameZh,
            nameEn = nameEn,
            seqNo = seqNo.coerceAtLeast(0),
            goBack = parseGoBackUint(goBack),
            longitude = finalLon,
            latitude = finalLat,
            address = address,
        )
    }

    private fun readShapeRecord(reader: JsonReader): RawBusShape? {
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
        return RawBusShape(
            routeId = routeId,
            subRouteId = subRouteId,
            goBack = goBack,
            wkt = wkt,
        )
    }

    private fun parseGoBackUint(raw: String): Int {
        return when (raw.trim()) {
            "0" -> 0
            "1" -> 1
            "2" -> 2
            else -> raw.trim().toIntOrNull()?.coerceAtLeast(0) ?: 2
        }
    }

    companion object {
        const val TAIPEI_BASE_URL = "https://tcgbusfs.blob.core.windows.net/blobbus"
        const val NEW_TAIPEI_BASE_URL = "https://tcgbusfs.blob.core.windows.net/ntpcbus"
        const val DEFAULT_BASE_URL = TAIPEI_BASE_URL

        const val BUS_SEAT_EVENT_FEED = "BusSeatEvent.gz"
        const val GET_BUS_EVENT_FEED = "GetBusEvent.gz"
        private const val EVENT_MAX_AGE_MS = 600_000L

        internal fun defaultEventFeedForBaseUrl(baseUrl: String): String {
            return if (baseUrl.trimEnd('/').endsWith("/ntpcbus", ignoreCase = true)) {
                GET_BUS_EVENT_FEED
            } else {
                BUS_SEAT_EVENT_FEED
            }
        }

        internal fun routeMainScore(meta: RouteMetaRecord): Int {
            var score = 0
            if (meta.id == meta.path_attribute_id) score += 1000
            if (meta.name_zh == meta.path_attribute_name) score += 500
            val sub = meta.path_attribute_name
            if (!sub.contains("調度") && !sub.contains("副") && !sub.contains("區") &&
                !sub.contains("繞") && !sub.contains("延") && !sub.contains("直") &&
                !sub.contains("夜間") && !sub.contains("假日") && !sub.contains("試辦")
            ) {
                score += 200
            }
            if (meta.departure_zh.isNotBlank() && meta.destination_zh.isNotBlank()) score += 50
            score -= sub.length
            return score
        }
    }
}
