package com.example.taipeibus.data

import android.content.Context
import androidx.annotation.StringRes
import com.example.taipeibus.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class ThemeMode(
    val storageKey: String,
    @param:StringRes @field:StringRes val labelRes: Int,
) {
    SYSTEM("system", R.string.theme_mode_system),
    LIGHT("light", R.string.theme_mode_light),
    DARK("dark", R.string.theme_mode_dark),
    ;

    companion object {
        fun fromStorageKey(key: String?): ThemeMode {
            return entries.firstOrNull { it.storageKey == key } ?: SYSTEM
        }
    }
}

data class AppSettings(
    // Decoupled individual update intervals (in seconds)
    val busUpdateIntervalSeconds: Int = DEFAULT_BUS_UPDATE_INTERVAL_SEC,
    val etaUpdateIntervalSeconds: Int = DEFAULT_ETA_UPDATE_INTERVAL_SEC,
    val youBikeUpdateIntervalSeconds: Int = DEFAULT_YOUBIKE_UPDATE_INTERVAL_SEC,
    val userLocationUpdateIntervalSeconds: Int = DEFAULT_USER_LOCATION_INTERVAL_SEC,
    // Feature toggles
    val isBusEnabled: Boolean = true,
    val isYouBikeEnabled: Boolean = true,
    val isMetroEnabled: Boolean = true,
    // 3D Building settings
    val is3dBuildingsEnabled: Boolean = true,
    val building3dOpacityPercent: Int = DEFAULT_BUILDING_OPACITY_PERCENT,
    val building3dHeightScalePercent: Int = DEFAULT_BUILDING_HEIGHT_SCALE_PERCENT,
    // Appearance & tiles
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val customMbtilesFileName: String? = null,
    val lastTileUpdateEpochMillis: Long = 0L,
) {
    companion object {
        const val DEFAULT_BUS_UPDATE_INTERVAL_SEC = 15
        const val DEFAULT_ETA_UPDATE_INTERVAL_SEC = 15
        const val DEFAULT_YOUBIKE_UPDATE_INTERVAL_SEC = 30
        const val DEFAULT_USER_LOCATION_INTERVAL_SEC = 5

        const val DEFAULT_BUILDING_OPACITY_PERCENT = 86
        const val DEFAULT_BUILDING_HEIGHT_SCALE_PERCENT = 100

        val AVAILABLE_BUS_INTERVALS_SEC = listOf(5, 10, 15, 30, 60)
        val AVAILABLE_ETA_INTERVALS_SEC = listOf(10, 15, 30, 60)
        val AVAILABLE_YOUBIKE_INTERVALS_SEC = listOf(15, 30, 60, 120)
        val AVAILABLE_USER_LOCATION_INTERVALS_SEC = listOf(2, 5, 10, 15, 30)

        val AVAILABLE_BUILDING_OPACITIES_PERCENT = listOf(45, 65, 86, 100)
        val AVAILABLE_BUILDING_HEIGHT_SCALES_PERCENT = listOf(70, 100, 130, 160)
    }
}

class AppSettingsRepository(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(readFromPrefs())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun readFromPrefs(): AppSettings {
        val legacyInterval = prefs.getInt(
            KEY_LEGACY_UPDATE_INTERVAL_SEC,
            AppSettings.DEFAULT_BUS_UPDATE_INTERVAL_SEC,
        ).coerceIn(3, 300)

        val busInterval = prefs.getInt(
            KEY_BUS_UPDATE_INTERVAL_SEC,
            legacyInterval,
        ).coerceIn(3, 300)

        val etaInterval = prefs.getInt(
            KEY_ETA_UPDATE_INTERVAL_SEC,
            legacyInterval,
        ).coerceIn(5, 300)

        val youBikeInterval = prefs.getInt(
            KEY_YOUBIKE_UPDATE_INTERVAL_SEC,
            AppSettings.DEFAULT_YOUBIKE_UPDATE_INTERVAL_SEC,
        ).coerceIn(10, 600)

        val userLocInterval = prefs.getInt(
            KEY_USER_LOC_UPDATE_INTERVAL_SEC,
            AppSettings.DEFAULT_USER_LOCATION_INTERVAL_SEC,
        ).coerceIn(1, 300)

        val themeMode = ThemeMode.fromStorageKey(prefs.getString(KEY_THEME_MODE, null))
        val busEnabled = prefs.getBoolean(KEY_BUS_ENABLED, true)
        val youBikeEnabled = prefs.getBoolean(KEY_YOUBIKE_ENABLED, true)
        val metroEnabled = prefs.getBoolean(KEY_METRO_ENABLED, true)
        val buildings3dEnabled = prefs.getBoolean(KEY_3D_BUILDINGS_ENABLED, true)
        val buildingOpacity = prefs.getInt(
            KEY_3D_BUILDING_OPACITY_PCT,
            AppSettings.DEFAULT_BUILDING_OPACITY_PERCENT,
        ).coerceIn(20, 100)
        val buildingHeightScale = prefs.getInt(
            KEY_3D_BUILDING_HEIGHT_SCALE_PCT,
            AppSettings.DEFAULT_BUILDING_HEIGHT_SCALE_PERCENT,
        ).coerceIn(40, 200)

        val customFile = prefs.getString(KEY_CUSTOM_MBTILES_FILE, null)
            ?.takeIf { it.isNotBlank() }
        val lastUpdate = prefs.getLong(KEY_LAST_TILE_UPDATE_MS, 0L)

        return AppSettings(
            busUpdateIntervalSeconds = busInterval,
            etaUpdateIntervalSeconds = etaInterval,
            youBikeUpdateIntervalSeconds = youBikeInterval,
            userLocationUpdateIntervalSeconds = userLocInterval,
            isBusEnabled = busEnabled,
            isYouBikeEnabled = youBikeEnabled,
            isMetroEnabled = metroEnabled,
            is3dBuildingsEnabled = buildings3dEnabled,
            building3dOpacityPercent = buildingOpacity,
            building3dHeightScalePercent = buildingHeightScale,
            themeMode = themeMode,
            customMbtilesFileName = customFile,
            lastTileUpdateEpochMillis = lastUpdate,
        )
    }

    fun setBusUpdateIntervalSeconds(seconds: Int) {
        val clamped = seconds.coerceIn(3, 300)
        prefs.edit().putInt(KEY_BUS_UPDATE_INTERVAL_SEC, clamped).apply()
        _settings.update { it.copy(busUpdateIntervalSeconds = clamped) }
    }

    fun setEtaUpdateIntervalSeconds(seconds: Int) {
        val clamped = seconds.coerceIn(5, 300)
        prefs.edit().putInt(KEY_ETA_UPDATE_INTERVAL_SEC, clamped).apply()
        _settings.update { it.copy(etaUpdateIntervalSeconds = clamped) }
    }

    fun setYouBikeUpdateIntervalSeconds(seconds: Int) {
        val clamped = seconds.coerceIn(10, 600)
        prefs.edit().putInt(KEY_YOUBIKE_UPDATE_INTERVAL_SEC, clamped).apply()
        _settings.update { it.copy(youBikeUpdateIntervalSeconds = clamped) }
    }

    fun setUserLocationUpdateIntervalSeconds(seconds: Int) {
        val clamped = seconds.coerceIn(1, 300)
        prefs.edit().putInt(KEY_USER_LOC_UPDATE_INTERVAL_SEC, clamped).apply()
        _settings.update { it.copy(userLocationUpdateIntervalSeconds = clamped) }
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.storageKey).apply()
        _settings.update { it.copy(themeMode = mode) }
    }

    fun setBusEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BUS_ENABLED, enabled).apply()
        _settings.update { it.copy(isBusEnabled = enabled) }
    }

    fun setYouBikeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_YOUBIKE_ENABLED, enabled).apply()
        _settings.update { it.copy(isYouBikeEnabled = enabled) }
    }

    fun setMetroEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_METRO_ENABLED, enabled).apply()
        _settings.update { it.copy(isMetroEnabled = enabled) }
    }

    fun getPinnedBusIds(): Set<String> {
        val raw = prefs.getString(KEY_PINNED_BUS_IDS, null).orEmpty()
        if (raw.isBlank()) return emptySet()
        val ordered = LinkedHashSet<String>()
        for (token in raw.split('\n')) {
            val trimmed = token.trim()
            if (trimmed.isNotEmpty()) {
                ordered.add(trimmed)
            }
        }
        return ordered
    }

    fun setPinnedBusIds(ids: Set<String>) {
        val serialized = ids.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
        prefs.edit().putString(KEY_PINNED_BUS_IDS, serialized).apply()
    }

    fun getPinnedLineKeys(): Set<String> {
        val raw = prefs.getString(KEY_PINNED_LINE_KEYS, null).orEmpty()
        if (raw.isBlank()) return emptySet()
        val ordered = LinkedHashSet<String>()
        for (token in raw.split('\n')) {
            val trimmed = token.trim()
            if (trimmed.isNotEmpty()) {
                ordered.add(trimmed)
            }
        }
        return ordered
    }

    fun setPinnedLineKeys(keys: Set<String>) {
        val serialized = keys.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
        prefs.edit().putString(KEY_PINNED_LINE_KEYS, serialized).apply()
    }

    fun set3dBuildingsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_3D_BUILDINGS_ENABLED, enabled).apply()
        _settings.update { it.copy(is3dBuildingsEnabled = enabled) }
    }

    fun setBuilding3dOpacityPercent(percent: Int) {
        val clamped = percent.coerceIn(20, 100)
        prefs.edit().putInt(KEY_3D_BUILDING_OPACITY_PCT, clamped).apply()
        _settings.update { it.copy(building3dOpacityPercent = clamped) }
    }

    fun setBuilding3dHeightScalePercent(percent: Int) {
        val clamped = percent.coerceIn(40, 200)
        prefs.edit().putInt(KEY_3D_BUILDING_HEIGHT_SCALE_PCT, clamped).apply()
        _settings.update { it.copy(building3dHeightScalePercent = clamped) }
    }

    fun recordCustomTilesUpdated(fileName: String, updatedAtMillis: Long) {
        prefs.edit()
            .putString(KEY_CUSTOM_MBTILES_FILE, fileName)
            .putLong(KEY_LAST_TILE_UPDATE_MS, updatedAtMillis)
            .apply()
        _settings.update {
            it.copy(
                customMbtilesFileName = fileName,
                lastTileUpdateEpochMillis = updatedAtMillis,
            )
        }
    }

    fun clearCustomTilesToBundled() {
        prefs.edit()
            .remove(KEY_CUSTOM_MBTILES_FILE)
            .putLong(KEY_LAST_TILE_UPDATE_MS, 0L)
            .apply()
        _settings.update {
            it.copy(
                customMbtilesFileName = null,
                lastTileUpdateEpochMillis = 0L,
            )
        }
    }

    companion object {
        private const val PREFS_NAME = "taipei_bus_settings"
        private const val KEY_LEGACY_UPDATE_INTERVAL_SEC = "update_interval_sec"
        private const val KEY_BUS_UPDATE_INTERVAL_SEC = "bus_update_interval_sec"
        private const val KEY_ETA_UPDATE_INTERVAL_SEC = "eta_update_interval_sec"
        private const val KEY_YOUBIKE_UPDATE_INTERVAL_SEC = "youbike_update_interval_sec"
        private const val KEY_USER_LOC_UPDATE_INTERVAL_SEC = "user_loc_update_interval_sec"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_BUS_ENABLED = "bus_enabled"
        private const val KEY_YOUBIKE_ENABLED = "youbike_enabled"
        private const val KEY_METRO_ENABLED = "metro_enabled"
        private const val KEY_PINNED_BUS_IDS = "pinned_bus_ids_ordered"
        private const val KEY_PINNED_LINE_KEYS = "pinned_line_keys_ordered"
        private const val KEY_3D_BUILDINGS_ENABLED = "buildings_3d_enabled"
        private const val KEY_3D_BUILDING_OPACITY_PCT = "building_3d_opacity_pct"
        private const val KEY_3D_BUILDING_HEIGHT_SCALE_PCT = "building_3d_height_scale_pct"
        private const val KEY_CUSTOM_MBTILES_FILE = "custom_mbtiles_file"
        private const val KEY_LAST_TILE_UPDATE_MS = "last_tile_update_ms"
    }
}
