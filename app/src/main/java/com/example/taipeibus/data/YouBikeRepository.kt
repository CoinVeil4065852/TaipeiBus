package com.example.taipeibus.data

import android.content.Context
import com.example.taipeibus.data.util.nextDoubleSafe
import com.example.taipeibus.data.util.nextIntSafe
import com.example.taipeibus.data.util.nextStringSafe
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
                throw IllegalStateException("YouBike API HTTP ${response.code}")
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
                        areaCode = reader.nextStringSafe()
                        if (!YouBikeStation.isTaipeiOrNewTaipei(areaCode)) {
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
    }
}
