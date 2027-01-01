package com.example.taipeibus.map

enum class OfflineMapTier(
    val maxZoom: Int,
    val fileTag: String,
) {
    TAIWAN_STANDARD(maxZoom = 13, fileTag = "z13"),
    TAIWAN_FULL_3D(maxZoom = 14, fileTag = "z14"),
}

data class TileBundleStatus(
    val hasOfflineMap: Boolean,
    val offlineTier: OfflineMapTier? = null,
    val fileSizeBytes: Long,
    val streamedCacheBytes: Long = 0L,
    val lastUpdatedMillis: Long = 0L,
)

object MapDefaults {
    const val TAIPEI_MAIN_STATION_LAT = 25.04625
    const val TAIPEI_MAIN_STATION_LON = 121.51753
}
