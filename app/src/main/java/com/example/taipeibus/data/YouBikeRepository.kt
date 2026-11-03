package com.example.taipeibus.data

import android.content.Context
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.InputStreamReader
import java.io.StringReader
import java.nio.charset.StandardCharsets

class YouBikeRepository(context: Context? = null) {

    private val client: OkHttpClient = NetworkClient.getClient(context)

    /**
     * Fetches real-time YouBike 2.0 / 2.0E station availability from official endpoint,
     * keeping strictly Taipei City (`area_code == "00"`) and New Taipei City (`area_code == "05"`).
     */
    suspend fun fetchTaipeiAndNewTaipeiStations(): List<YouBikeStation> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(YOUBIKE_YB2_URL)
            .header("User-Agent", "Mozilla/5.0 TaipeiBusAndroid/1.0")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("YouBike API 回應異常 (HTTP ${response.code})")
            }
            val body = response.body
            JsonReader(InputStreamReader(body.byteStream(), StandardCharsets.UTF_8)).use { reader ->
                parseStationsFromReader(reader)
            }
        }
    }

    companion object {
        const val YOUBIKE_YB2_URL = "https://apis.youbike.com.tw/json/station-yb2.json"

        fun parseStationsFromJsonString(json: String): List<YouBikeStation> {
            return JsonReader(StringReader(json)).use { parseStationsFromReader(it) }
        }

        fun parseStationsFromReader(reader: JsonReader): List<YouBikeStation> {
            val stations = ArrayList<YouBikeStation>(3600)
            if (reader.peek() != JsonToken.BEGIN_ARRAY) {
                reader.skipValue()
                return emptyList()
            }
            reader.beginArray()
            while (reader.hasNext()) {
                val station = readSingleStation(reader)
                if (station != null) {
                    stations.add(station)
                }
            }
            reader.endArray()
            return stations
        }

        private fun readSingleStation(reader: JsonReader): YouBikeStation? {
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
                        areaCode = reader.nextStringOrEmpty()
                        if (!YouBikeStation.isTaipeiOrNewTaipei(areaCode)) {
                            rejectedByArea = true
                        }
                    }
                    "station_no" -> stationNo = reader.nextStringOrEmpty()
                    "name_tw" -> nameTw = reader.nextStringOrEmpty()
                        .removePrefix("YouBike2.0_")
                        .trim()
                    "district_tw" -> districtTw = reader.nextStringOrEmpty()
                    "address_tw" -> addressTw = reader.nextStringOrEmpty()
                    "status" -> status = reader.nextIntOrDefault(0)
                    "parking_spaces" -> parkingSpaces = reader.nextIntOrDefault(0)
                    "available_spaces" -> availableSpaces = reader.nextIntOrDefault(0)
                    "available_spaces_detail" -> {
                        if (reader.peek() == JsonToken.BEGIN_OBJECT) {
                            reader.beginObject()
                            while (reader.hasNext()) {
                                when (reader.nextName()) {
                                    "yb2" -> yb2Ordinary = reader.nextIntOrDefault(0)
                                    "eyb" -> eybElectric = reader.nextIntOrDefault(0)
                                    else -> reader.skipValue()
                                }
                            }
                            reader.endObject()
                        } else {
                            reader.skipValue()
                        }
                    }
                    "empty_spaces" -> emptySpaces = reader.nextIntOrDefault(0)
                    "forbidden_spaces" -> forbiddenSpaces = reader.nextIntOrDefault(0)
                    "lat" -> lat = reader.nextDoubleOrNaN()
                    "lng" -> lng = reader.nextDoubleOrNaN()
                    "updated_at" -> updatedAt = reader.nextStringOrEmpty()
                    else -> reader.skipValue()
                }
            }
            reader.endObject()

            if (rejectedByArea || !YouBikeStation.isTaipeiOrNewTaipei(areaCode)) return null
            if (stationNo.isBlank() || lat.isNaN() || lng.isNaN()) return null
            if (lat !in 24.5..25.5 || lng !in 121.0..122.2) return null

            val resolvedOrdinary = if (yb2Ordinary >= 0) {
                yb2Ordinary.coerceAtLeast(0)
            } else {
                (availableSpaces - eybElectric).coerceAtLeast(0)
            }
            val resolvedElectric = eybElectric.coerceAtLeast(0)
            val resolvedTotalAvailable = availableSpaces.coerceAtLeast(resolvedOrdinary + resolvedElectric)

            return YouBikeStation(
                stationNo = stationNo,
                areaCode = areaCode,
                nameTw = nameTw.ifBlank { stationNo },
                districtTw = districtTw,
                addressTw = addressTw,
                status = status,
                totalSpaces = parkingSpaces.coerceAtLeast(0),
                availableBikes = resolvedTotalAvailable,
                ordinaryBikes = resolvedOrdinary,
                electricBikes = resolvedElectric,
                emptySpaces = emptySpaces.coerceAtLeast(0),
                forbiddenSpaces = forbiddenSpaces.coerceAtLeast(0),
                latitude = lat,
                longitude = lng,
                updatedAt = updatedAt,
            )
        }

        private fun JsonReader.nextStringOrEmpty(): String {
            return when (peek()) {
                JsonToken.NULL -> {
                    nextNull()
                    ""
                }
                JsonToken.STRING, JsonToken.NUMBER -> nextString()
                JsonToken.BOOLEAN -> nextBoolean().toString()
                else -> {
                    skipValue()
                    ""
                }
            }
        }

        private fun JsonReader.nextIntOrDefault(default: Int): Int {
            return when (peek()) {
                JsonToken.NULL -> {
                    nextNull()
                    default
                }
                JsonToken.NUMBER -> try {
                    nextInt()
                } catch (_: Exception) {
                    nextString().toIntOrNull() ?: default
                }
                JsonToken.STRING -> nextString().toIntOrNull() ?: default
                else -> {
                    skipValue()
                    default
                }
            }
        }

        private fun JsonReader.nextDoubleOrNaN(): Double {
            return when (peek()) {
                JsonToken.NULL -> {
                    nextNull()
                    Double.NaN
                }
                JsonToken.NUMBER -> try {
                    nextDouble()
                } catch (_: Exception) {
                    nextString().toDoubleOrNull() ?: Double.NaN
                }
                JsonToken.STRING -> nextString().toDoubleOrNull() ?: Double.NaN
                else -> {
                    skipValue()
                    Double.NaN
                }
            }
        }
    }
}
