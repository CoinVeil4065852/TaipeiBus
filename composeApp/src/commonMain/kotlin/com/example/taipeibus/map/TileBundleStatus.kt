package com.example.taipeibus.map

data class TileBundleStatus(
    val isCustomUpdated: Boolean,
    val fileSizeBytes: Long,
    val lastUpdatedMillis: Long,
)

object MapDefaults {
    const val TAIPEI_MAIN_STATION_LAT = 25.04625
    const val TAIPEI_MAIN_STATION_LON = 121.51753
}
