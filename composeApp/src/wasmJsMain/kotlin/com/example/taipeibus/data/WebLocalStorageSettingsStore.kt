package com.example.taipeibus.data

import com.example.taipeibus.platform.PlatformSettingsStore
import kotlinx.browser.window
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class WebLocalStorageSettingsStore : PlatformSettingsStore {

    private val _settings = MutableStateFlow(readFromStorage())
    override val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun getItem(key: String): String? = runCatching {
        window.localStorage.getItem(key)
    }.getOrNull()

    private fun setItem(key: String, value: String) {
        runCatching {
            window.localStorage.setItem(key, value)
        }
    }

    private fun getBoolean(key: String, default: Boolean): Boolean {
        return when (getItem(key)) {
            "true" -> true
            "false" -> false
            else -> default
        }
    }

    private fun getInt(key: String, default: Int): Int {
        return getItem(key)?.toIntOrNull() ?: default
    }

    private fun readFromStorage(): AppSettings {
        val userLocInterval = getInt(
            KEY_USER_LOC_UPDATE_INTERVAL_SEC,
            AppSettings.DEFAULT_USER_LOCATION_INTERVAL_SEC,
        ).coerceIn(1, 300)

        val themeMode = ThemeMode.fromStorageKey(getItem(KEY_THEME_MODE))
        val busEnabled = getBoolean(KEY_BUS_ENABLED, true)
        val allBusStopsEnabled = getBoolean(KEY_ALL_BUS_STOPS_ENABLED, false)
        val youBikeEnabled = getBoolean(KEY_YOUBIKE_ENABLED, true)
        val metroEnabled = getBoolean(KEY_METRO_ENABLED, true)
        val buildings3dEnabled = getBoolean(KEY_3D_BUILDINGS_ENABLED, true)
        val buildingOpacity = getInt(
            KEY_3D_BUILDING_OPACITY_PCT,
            AppSettings.DEFAULT_BUILDING_OPACITY_PERCENT,
        ).coerceIn(20, 100)
        val buildingHeightScale = getInt(
            KEY_3D_BUILDING_HEIGHT_SCALE_PCT,
            AppSettings.DEFAULT_BUILDING_HEIGHT_SCALE_PERCENT,
        ).coerceIn(40, 200)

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
            customMbtilesFileName = null,
            lastTileUpdateEpochMillis = 0L,
        )
    }

    override fun setUserLocationUpdateIntervalSeconds(seconds: Int) {
        val clamped = seconds.coerceIn(1, 300)
        setItem(KEY_USER_LOC_UPDATE_INTERVAL_SEC, clamped.toString())
        _settings.update { it.copy(userLocationUpdateIntervalSeconds = clamped) }
    }

    override fun setThemeMode(mode: ThemeMode) {
        setItem(KEY_THEME_MODE, mode.storageKey)
        _settings.update { it.copy(themeMode = mode) }
    }

    override fun setBusEnabled(enabled: Boolean) {
        setItem(KEY_BUS_ENABLED, enabled.toString())
        _settings.update { it.copy(isBusEnabled = enabled) }
    }

    override fun setAllBusStopsEnabled(enabled: Boolean) {
        setItem(KEY_ALL_BUS_STOPS_ENABLED, enabled.toString())
        _settings.update { it.copy(isAllBusStopsEnabled = enabled) }
    }

    override fun setYouBikeEnabled(enabled: Boolean) {
        setItem(KEY_YOUBIKE_ENABLED, enabled.toString())
        _settings.update { it.copy(isYouBikeEnabled = enabled) }
    }

    override fun setMetroEnabled(enabled: Boolean) {
        setItem(KEY_METRO_ENABLED, enabled.toString())
        _settings.update { it.copy(isMetroEnabled = enabled) }
    }

    override fun getPinnedBusIds(): Set<String> {
        val raw = getItem(KEY_PINNED_BUS_IDS).orEmpty()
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
        setItem(KEY_PINNED_BUS_IDS, serialized)
    }

    override fun getPinnedLineKeys(): Set<String> {
        val raw = getItem(KEY_PINNED_LINE_KEYS).orEmpty()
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
        setItem(KEY_PINNED_LINE_KEYS, serialized)
    }

    override fun getFavoriteGroupsJson(): String {
        return getItem(KEY_FAVORITE_GROUPS_JSON).orEmpty()
    }

    override fun setFavoriteGroupsJson(json: String) {
        setItem(KEY_FAVORITE_GROUPS_JSON, json)
    }

    override fun set3dBuildingsEnabled(enabled: Boolean) {
        setItem(KEY_3D_BUILDINGS_ENABLED, enabled.toString())
        _settings.update { it.copy(is3dBuildingsEnabled = enabled) }
    }

    override fun setBuilding3dOpacityPercent(percent: Int) {
        val clamped = percent.coerceIn(20, 100)
        setItem(KEY_3D_BUILDING_OPACITY_PCT, clamped.toString())
        _settings.update { it.copy(building3dOpacityPercent = clamped) }
    }

    override fun setBuilding3dHeightScalePercent(percent: Int) {
        val clamped = percent.coerceIn(40, 200)
        setItem(KEY_3D_BUILDING_HEIGHT_SCALE_PCT, clamped.toString())
        _settings.update { it.copy(building3dHeightScalePercent = clamped) }
    }

    override fun recordCustomTilesUpdated(fileName: String, updatedAtMillis: Long) = Unit

    override fun clearCustomTilesToBundled() = Unit

    companion object {
        private const val KEY_USER_LOC_UPDATE_INTERVAL_SEC = "taipei_bus_user_loc_update_interval_sec"
        private const val KEY_THEME_MODE = "taipei_bus_theme_mode"
        private const val KEY_BUS_ENABLED = "taipei_bus_bus_enabled"
        private const val KEY_ALL_BUS_STOPS_ENABLED = "taipei_bus_all_bus_stops_enabled"
        private const val KEY_YOUBIKE_ENABLED = "taipei_bus_youbike_enabled"
        private const val KEY_METRO_ENABLED = "taipei_bus_metro_enabled"
        private const val KEY_PINNED_BUS_IDS = "taipei_bus_pinned_bus_ids_ordered"
        private const val KEY_PINNED_LINE_KEYS = "taipei_bus_pinned_line_keys_ordered"
        private const val KEY_FAVORITE_GROUPS_JSON = "taipei_bus_favorite_groups_json_v1"
        private const val KEY_3D_BUILDINGS_ENABLED = "taipei_bus_buildings_3d_enabled"
        private const val KEY_3D_BUILDING_OPACITY_PCT = "taipei_bus_building_3d_opacity_pct"
        private const val KEY_3D_BUILDING_HEIGHT_SCALE_PCT = "taipei_bus_building_3d_height_scale_pct"
    }
}
