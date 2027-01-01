package com.example.taipeibus.data

import org.jetbrains.compose.resources.StringResource
import taipeibus.composeapp.generated.resources.Res
import taipeibus.composeapp.generated.resources.theme_mode_dark
import taipeibus.composeapp.generated.resources.theme_mode_light
import taipeibus.composeapp.generated.resources.theme_mode_system

enum class ThemeMode(
    val storageKey: String,
    val labelRes: StringResource,
) {
    SYSTEM("system", Res.string.theme_mode_system),
    LIGHT("light", Res.string.theme_mode_light),
    DARK("dark", Res.string.theme_mode_dark),
    ;

    companion object {
        fun fromStorageKey(key: String?): ThemeMode {
            return entries.firstOrNull { it.storageKey == key } ?: SYSTEM
        }
    }
}

data class AppSettings(
    val userLocationUpdateIntervalSeconds: Int = DEFAULT_USER_LOCATION_INTERVAL_SEC,
    val isBusEnabled: Boolean = true,
    val isAllBusStopsEnabled: Boolean = false,
    val isYouBikeEnabled: Boolean = true,
    val isMetroEnabled: Boolean = true,
    val is3dBuildingsEnabled: Boolean = true,
    val building3dOpacityPercent: Int = DEFAULT_BUILDING_OPACITY_PERCENT,
    val building3dHeightScalePercent: Int = DEFAULT_BUILDING_HEIGHT_SCALE_PERCENT,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val customMbtilesFileName: String? = null,
    val lastTileUpdateEpochMillis: Long = 0L,
) {
    companion object {
        const val DEFAULT_USER_LOCATION_INTERVAL_SEC = 5
        const val DEFAULT_BUILDING_OPACITY_PERCENT = 86
        const val DEFAULT_BUILDING_HEIGHT_SCALE_PERCENT = 100
        val AVAILABLE_USER_LOCATION_INTERVALS_SEC = listOf(2, 5, 10, 15, 30)
        val AVAILABLE_BUILDING_OPACITIES_PERCENT = listOf(45, 65, 86, 100)
        val AVAILABLE_BUILDING_HEIGHT_SCALES_PERCENT = listOf(70, 100, 130, 160)
    }
}
