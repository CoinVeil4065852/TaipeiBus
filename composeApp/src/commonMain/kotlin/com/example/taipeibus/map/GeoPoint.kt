package com.example.taipeibus.map

data class GeoPoint(
    val longitude: Double,
    val latitude: Double,
) {
    fun longitude(): Double = longitude

    fun latitude(): Double = latitude

    companion object {
        fun fromLngLat(longitude: Double, latitude: Double): GeoPoint =
            GeoPoint(longitude = longitude, latitude = latitude)
    }
}
