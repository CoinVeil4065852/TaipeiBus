package com.example.taipeibus.backend.upstream

import com.example.taipeibus.proto.v1.YouBikeRecord
import com.example.taipeibus.shared.CoordPacker
import com.example.taipeibus.shared.TaiwanMapBounds
import com.example.taipeibus.shared.TaiwanYouBikeAreas
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.InputStreamReader
import java.io.StringReader
import java.nio.charset.StandardCharsets

class YouBikeUpstreamClient(
    private val httpClient: OkHttpClient,
    private val url: String = DEFAULT_YOUBIKE_URL,
) : YouBikeUpstreamSource {

    @Volatile
    private var cachedEtag: String? = null

    @Volatile
    private var cachedLastModified: String? = null

    override suspend fun fetchStations(): Map<String, YouBikeRecord>? = withContext(Dispatchers.IO) {
        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", "TaipeiBusBackend/1.0 (+https://github.com/CoinVeil4065852/TaipeiBus)")
            .cacheControl(CacheControl.FORCE_NETWORK)
        cachedEtag?.let { reqBuilder.header("If-None-Match", it) }
        cachedLastModified?.let { reqBuilder.header("If-Modified-Since", it) }

        httpClient.newCall(reqBuilder.build()).execute().use { response ->
            if (response.code == 304) {
                return@withContext null
            }
            if (!response.isSuccessful) {
                throw IllegalStateException("YouBike upstream HTTP ${response.code}")
            }
            val parsed = JsonReader(InputStreamReader(response.body.byteStream(), StandardCharsets.UTF_8)).use { reader ->
                parseStationsFromReader(reader)
            }
            response.header("ETag")?.takeIf { it.isNotBlank() }?.let { cachedEtag = it }
            response.header("Last-Modified")?.takeIf { it.isNotBlank() }?.let { cachedLastModified = it }
            parsed
        }
    }

    companion object {
        const val DEFAULT_YOUBIKE_URL = "https://apis.youbike.com.tw/json/station-yb2.json"

        fun parseStationsFromJsonString(json: String): Map<String, YouBikeRecord> {
            return JsonReader(StringReader(json)).use { parseStationsFromReader(it) }
        }

        fun parseStationsFromReader(reader: JsonReader): Map<String, YouBikeRecord> {
            val stations = LinkedHashMap<String, YouBikeRecord>(12000)
            if (reader.peek() != JsonToken.BEGIN_ARRAY) {
                reader.skipValue()
                return emptyMap()
            }
            reader.beginArray()
            while (reader.hasNext()) {
                val st = readSingleStation(reader) ?: continue
                stations[st.station_no] = st
            }
            reader.endArray()
            return stations
        }

        private fun readSingleStation(reader: JsonReader): YouBikeRecord? {
            if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                reader.skipValue()
                return null
            }

            var areaCode = ""
            var stationNo = ""
            var nameTw = ""
            var districtTw = ""
            var addressTw = ""
            var status = 0
            var parkingSpaces = 0
            var availableSpaces = 0
            var yb2Ordinary = -1
            var eybElectric = 0
            var emptySpaces = 0
            var forbiddenSpaces = 0
            var lat = Double.NaN
            var lng = Double.NaN
            var updatedAt = ""
            var rejectedByArea = false

            reader.beginObject()
            while (reader.hasNext()) {
                val key = reader.nextName()
                if (rejectedByArea) {
                    reader.skipValue()
                    continue
                }
                when (key) {
                    "area_code" -> {
                        areaCode = reader.nextStringSafe()
                        if (TaiwanYouBikeAreas.encodeAreaCode(areaCode) == null) {
                            rejectedByArea = true
                        }
                    }
                    "station_no" -> stationNo = reader.nextStringSafe()
                    "name_tw" -> nameTw = reader.nextStringSafe()
                        .removePrefix("YouBike2.0_")
                        .trim()
                    "district_tw" -> districtTw = reader.nextStringSafe()
                    "address_tw" -> addressTw = reader.nextStringSafe()
                    "status" -> status = reader.nextIntSafe(0)
                    "parking_spaces" -> parkingSpaces = reader.nextIntSafe(0)
                    "available_spaces" -> availableSpaces = reader.nextIntSafe(0)
                    "available_spaces_detail" -> {
                        if (reader.peek() == JsonToken.BEGIN_OBJECT) {
                            reader.beginObject()
                            while (reader.hasNext()) {
                                when (reader.nextName()) {
                                    "yb2" -> yb2Ordinary = reader.nextIntSafe(0)
                                    "eyb" -> eybElectric = reader.nextIntSafe(0)
                                    else -> reader.skipValue()
                                }
                            }
                            reader.endObject()
                        } else {
                            reader.skipValue()
                        }
                    }
                    "empty_spaces" -> emptySpaces = reader.nextIntSafe(0)
                    "forbidden_spaces" -> forbiddenSpaces = reader.nextIntSafe(0)
                    "lat" -> lat = reader.nextDoubleSafe()
                    "lng" -> lng = reader.nextDoubleSafe()
                    "updated_at" -> updatedAt = reader.nextStringSafe()
                    else -> reader.skipValue()
                }
            }
            reader.endObject()

            val areaCodeNum =
                if (rejectedByArea) null else TaiwanYouBikeAreas.encodeAreaCode(areaCode)
            if (areaCodeNum == null) return null
            if (stationNo.isBlank() || lat.isNaN() || lng.isNaN()) return null
            if (!TaiwanMapBounds.contains(lat, lng)) return null

            val resolvedOrdinary = if (yb2Ordinary >= 0) {
                yb2Ordinary.coerceAtLeast(0)
            } else {
                (availableSpaces - eybElectric).coerceAtLeast(0)
            }
            val resolvedElectric = eybElectric.coerceAtLeast(0)
            val resolvedTotalAvailable = availableSpaces.coerceAtLeast(resolvedOrdinary + resolvedElectric)

            return YouBikeRecord(
                station_no = stationNo,
                area_code_num = areaCodeNum,
                name_tw = nameTw.ifBlank { stationNo },
                district_tw = districtTw,
                address_tw = addressTw,
                status = status.coerceAtLeast(0),
                total_spaces = parkingSpaces.coerceAtLeast(0),
                available_bikes = resolvedTotalAvailable,
                ordinary_bikes = resolvedOrdinary,
                electric_bikes = resolvedElectric,
                empty_spaces = emptySpaces.coerceAtLeast(0),
                forbidden_spaces = forbiddenSpaces.coerceAtLeast(0),
                lat_e6 = CoordPacker.toE6(lat),
                lon_e6 = CoordPacker.toE6(lng),
                updated_at = updatedAt,
            )
        }
    }
}
