package com.example.taipeibus.data

import android.content.Context
import com.example.taipeibus.platform.PlatformSettingsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class AppSettingsRepository(context: Context) : PlatformSettingsStore {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(readFromPrefs())
    override val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun readFromPrefs(): AppSettings {
        val userLocInterval = prefs.getInt(
            KEY_USER_LOC_UPDATE_INTERVAL_SEC,
            AppSettings.DEFAULT_USER_LOCATION_INTERVAL_SEC,
        ).coerceIn(1, 300)

        val themeMode = ThemeMode.fromStorageKey(prefs.getString(KEY_THEME_MODE, null))
        val busEnabled = prefs.getBoolean(KEY_BUS_ENABLED, true)
        val allBusStopsEnabled = prefs.getBoolean(KEY_ALL_BUS_STOPS_ENABLED, false)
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
            userLocationUpdateIntervalSeconds = userLocInterval,
            isBusEnabled = busEnabled,
            isAllBusStopsEnabled = allBusStopsEnabled,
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

    override fun setUserLocationUpdateIntervalSeconds(seconds: Int) {
        val clamped = seconds.coerceIn(1, 300)
        prefs.edit().putInt(KEY_USER_LOC_UPDATE_INTERVAL_SEC, clamped).apply()
        _settings.update { it.copy(userLocationUpdateIntervalSeconds = clamped) }
    }

    override fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.storageKey).apply()
        _settings.update { it.copy(themeMode = mode) }
    }

    override fun setBusEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BUS_ENABLED, enabled).apply()
        _settings.update { it.copy(isBusEnabled = enabled) }
    }

    override fun setAllBusStopsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ALL_BUS_STOPS_ENABLED, enabled).apply()
        _settings.update { it.copy(isAllBusStopsEnabled = enabled) }
    }

    override fun setYouBikeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_YOUBIKE_ENABLED, enabled).apply()
        _settings.update { it.copy(isYouBikeEnabled = enabled) }
    }

    override fun setMetroEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_METRO_ENABLED, enabled).apply()
        _settings.update { it.copy(isMetroEnabled = enabled) }
    }

    override fun getPinnedBusIds(): Set<String> {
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

    override fun setPinnedBusIds(ids: Set<String>) {
        val serialized = ids.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
        prefs.edit().putString(KEY_PINNED_BUS_IDS, serialized).apply()
    }

    override fun getPinnedLineKeys(): Set<String> {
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

    override fun setPinnedLineKeys(keys: Set<String>) {
        val serialized = keys.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
        prefs.edit().putString(KEY_PINNED_LINE_KEYS, serialized).apply()
    }

    override fun getFavoriteGroupsJson(): String {
        return prefs.getString(KEY_FAVORITE_GROUPS_JSON, null).orEmpty()
    }

    override fun setFavoriteGroupsJson(json: String) {
        prefs.edit().putString(KEY_FAVORITE_GROUPS_JSON, json).apply()
    }

    override fun set3dBuildingsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_3D_BUILDINGS_ENABLED, enabled).apply()
        _settings.update { it.copy(is3dBuildingsEnabled = enabled) }
    }

    override fun setBuilding3dOpacityPercent(percent: Int) {
        val clamped = percent.coerceIn(20, 100)
        prefs.edit().putInt(KEY_3D_BUILDING_OPACITY_PCT, clamped).apply()
        _settings.update { it.copy(building3dOpacityPercent = clamped) }
    }

    override fun setBuilding3dHeightScalePercent(percent: Int) {
        val clamped = percent.coerceIn(40, 200)
        prefs.edit().putInt(KEY_3D_BUILDING_HEIGHT_SCALE_PCT, clamped).apply()
        _settings.update { it.copy(building3dHeightScalePercent = clamped) }
    }

    override fun recordCustomTilesUpdated(fileName: String, updatedAtMillis: Long) {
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

    override fun clearCustomTilesToBundled() {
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
        private const val KEY_USER_LOC_UPDATE_INTERVAL_SEC = "user_loc_update_interval_sec"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_BUS_ENABLED = "bus_enabled"
        private const val KEY_ALL_BUS_STOPS_ENABLED = "all_bus_stops_enabled"
        private const val KEY_YOUBIKE_ENABLED = "youbike_enabled"
        private const val KEY_METRO_ENABLED = "metro_enabled"
        private const val KEY_PINNED_BUS_IDS = "pinned_bus_ids_ordered"
        private const val KEY_PINNED_LINE_KEYS = "pinned_line_keys_ordered"
        private const val KEY_FAVORITE_GROUPS_JSON = "favorite_groups_json_v1"
        private const val KEY_3D_BUILDINGS_ENABLED = "buildings_3d_enabled"
        private const val KEY_3D_BUILDING_OPACITY_PCT = "building_3d_opacity_pct"
        private const val KEY_3D_BUILDING_HEIGHT_SCALE_PCT = "building_3d_height_scale_pct"
        private const val KEY_CUSTOM_MBTILES_FILE = "custom_mbtiles_file"
        private const val KEY_LAST_TILE_UPDATE_MS = "last_tile_update_ms"
    }
}
