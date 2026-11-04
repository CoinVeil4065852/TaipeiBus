package com.example.taipeibus.ui

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.taipeibus.data.AppSettings
import com.example.taipeibus.data.AppSettingsRepository
import com.example.taipeibus.data.BusInfo
import com.example.taipeibus.data.BusLineSearchResult
import com.example.taipeibus.data.BusRouteMeta
import com.example.taipeibus.data.BusSearchEngine
import com.example.taipeibus.data.BusSearchResults
import com.example.taipeibus.data.BusStop
import com.example.taipeibus.data.SearchFilterTab
import com.example.taipeibus.data.SelectedBusRouteOverlay
import com.example.taipeibus.data.StopEtaInfo
import com.example.taipeibus.data.TaipeiBusRepository
import com.example.taipeibus.data.ThemeMode
import com.example.taipeibus.data.YouBikeRepository
import com.example.taipeibus.data.YouBikeStation
import com.example.taipeibus.map.OfflineTileHelper
import com.example.taipeibus.map.TileBundleStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.maplibre.geojson.Point
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sin

data class UserLocationState(
    val latitude: Double,
    val longitude: Double,
    val bearing: Float = 0f,
    val accuracyMeters: Float = 0f,
)

data class RenderedBusPose(
    val longitude: Double,
    val latitude: Double,
    val azimuth: Float,
)

/**
 * Represents the current MapLibre camera viewport with a precomputed 35% overscan buffer
 * for culling live bus features outside the visible region.
 */
data class CameraViewport(
    val minLat: Double = 24.4,
    val maxLat: Double = 25.6,
    val minLon: Double = 120.5,
    val maxLon: Double = 122.3,
    val zoom: Double = 14.5,
) {
    val latSpan: Double = (maxLat - minLat).coerceAtLeast(0.002)
    val lonSpan: Double = (maxLon - minLon).coerceAtLeast(0.002)

    val paddedMinLat: Double = minLat - latSpan * VIEWPORT_OVERSCAN_RATIO
    val paddedMaxLat: Double = maxLat + latSpan * VIEWPORT_OVERSCAN_RATIO
    val paddedMinLon: Double = minLon - lonSpan * VIEWPORT_OVERSCAN_RATIO
    val paddedMaxLon: Double = maxLon + lonSpan * VIEWPORT_OVERSCAN_RATIO

    fun containsWithOverscan(lat: Double, lon: Double): Boolean {
        return lat in paddedMinLat..paddedMaxLat && lon in paddedMinLon..paddedMaxLon
    }

    /**
     * Returns true if this viewport (plus a 15% inner safety margin on all 4 edges)
     * is completely contained within [built]'s 60%-overscanned bounds, and [built]
     * is not more than 7x larger in area (after zooming in by > ~1.4 zoom levels).
     */
    fun isCoveredBy(built: CameraViewport): Boolean {
        val marginLat = latSpan * SAFETY_MARGIN_RATIO
        val marginLon = lonSpan * SAFETY_MARGIN_RATIO
        val insideBounds = (minLat - marginLat) >= built.paddedMinLat &&
                (maxLat + marginLat) <= built.paddedMaxLat &&
                (minLon - marginLon) >= built.paddedMinLon &&
                (maxLon + marginLon) <= built.paddedMaxLon
        if (!insideBounds) return false
        val areaRatio = (built.latSpan * built.lonSpan) / (latSpan * lonSpan)
        return areaRatio <= 7.0
    }

    companion object {
        const val VIEWPORT_OVERSCAN_RATIO = 0.60
        const val SAFETY_MARGIN_RATIO = 0.15
    }
}

private class BusPoseTrack(
    var startLon: Double,
    var startLat: Double,
    var startAzimuth: Float,
    var targetLon: Double,
    var targetLat: Double,
    var targetAzimuth: Float,
    var currentLon: Double = targetLon,
    var currentLat: Double = targetLat,
    var currentAzimuth: Float = targetAzimuth,
    var hasMovedInBatch: Boolean = false,
)

data class BusMapUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val styleJson: String? = null,
    val styleVersion: Int = 0,
    val isDarkTheme: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val buses: List<BusInfo> = emptyList(),
    val busesById: Map<String, BusInfo> = emptyMap(),
    val allRoutes: List<BusRouteMeta> = emptyList(),
    // Search overlay state
    val isSearchOpen: Boolean = false,
    val searchQuery: String = "",
    val searchFilterTab: SearchFilterTab = SearchFilterTab.ALL,
    val searchResults: BusSearchResults = BusSearchResults(),
    val selectedBus: BusInfo? = null,
    val selectedRoute: SelectedBusRouteOverlay? = null,
    val isRouteDrawerOpen: Boolean = false,
    val isFilteringSelectedLineOnly: Boolean = false,
    val sameLineBusCount: Int = 0,
    val selectedRouteEtas: Map<Int, StopEtaInfo> = emptyMap(),
    val selectedStopId: Int? = null,
    val isRouteLoading: Boolean = false,
    val pinnedBusIds: Set<String> = emptySet(),
    val followingBusId: String? = null,
    val isFollowingUser: Boolean = false,
    val hasLocationPermission: Boolean = false,
    val userLocation: UserLocationState? = null,
    val is3dMode: Boolean = true,
    val is3dBuildingsEnabled: Boolean = true,
    val building3dOpacityPercent: Int = AppSettings.DEFAULT_BUILDING_OPACITY_PERCENT,
    val building3dHeightScalePercent: Int = AppSettings.DEFAULT_BUILDING_HEIGHT_SCALE_PERCENT,
    val lastUpdatedText: String = "載入中…",
    val errorMessage: String? = null,
    // Feature toggles
    val isBusEnabled: Boolean = true,
    val isYouBikeEnabled: Boolean = true,
    val youBikeStations: List<YouBikeStation> = emptyList(),
    val youBikeStationCount: Int = 0,
    val selectedYouBikeStation: YouBikeStation? = null,
    // Settings & manual tile updates (4 decoupled intervals)
    val isSettingsOpen: Boolean = false,
    val busUpdateIntervalSeconds: Int = AppSettings.DEFAULT_BUS_UPDATE_INTERVAL_SEC,
    val etaUpdateIntervalSeconds: Int = AppSettings.DEFAULT_ETA_UPDATE_INTERVAL_SEC,
    val youBikeUpdateIntervalSeconds: Int = AppSettings.DEFAULT_YOUBIKE_UPDATE_INTERVAL_SEC,
    val userLocationUpdateIntervalSeconds: Int = AppSettings.DEFAULT_USER_LOCATION_INTERVAL_SEC,
    val tileBundleStatus: TileBundleStatus? = null,
    val tileUpdateProgress: TileUpdateProgressState = TileUpdateProgressState(),
)

class BusMapViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = TaipeiBusRepository(application.applicationContext)
    private val youBikeRepository = YouBikeRepository(application.applicationContext)
    private val settingsRepository = AppSettingsRepository(application.applicationContext)

    private val _uiState = MutableStateFlow(
        BusMapUiState(
            busUpdateIntervalSeconds = settingsRepository.settings.value.busUpdateIntervalSeconds,
            etaUpdateIntervalSeconds = settingsRepository.settings.value.etaUpdateIntervalSeconds,
            youBikeUpdateIntervalSeconds = settingsRepository.settings.value.youBikeUpdateIntervalSeconds,
            userLocationUpdateIntervalSeconds = settingsRepository.settings.value.userLocationUpdateIntervalSeconds,
            themeMode = settingsRepository.settings.value.themeMode,
            isBusEnabled = settingsRepository.settings.value.isBusEnabled,
            isYouBikeEnabled = settingsRepository.settings.value.isYouBikeEnabled,
            is3dBuildingsEnabled = settingsRepository.settings.value.is3dBuildingsEnabled,
            building3dOpacityPercent = settingsRepository.settings.value.building3dOpacityPercent,
            building3dHeightScalePercent = settingsRepository.settings.value.building3dHeightScalePercent,
        ),
    )
    val uiState: StateFlow<BusMapUiState> = _uiState.asStateFlow()

    /**
     * Dedicated flow for the followed bus pose so Compose UI state does not recompose on
     * every animation frame during bus tracking.
     */
    private val _followedBusPoseFlow = MutableStateFlow<RenderedBusPose?>(null)
    val followedBusPoseFlow: StateFlow<RenderedBusPose?> = _followedBusPoseFlow.asStateFlow()

    private val _userLocationFlow = MutableStateFlow<UserLocationState?>(null)
    val userLocationFlow: StateFlow<UserLocationState?> = _userLocationFlow.asStateFlow()

    /**
     * Emits true while [animationJob] is actively interpolating bus poses, allowing
     * `BusMapScreen` to uncap MapLibre's frame rate (`setMaximumFps(0)`) during animation
     * and throttle (`setMaximumFps(10)`) when idle.
     */
    private val _isBusAnimatingFlow = MutableStateFlow(false)
    val isBusAnimatingFlow: StateFlow<Boolean> = _isBusAnimatingFlow.asStateFlow()

    private val isAppInForeground = MutableStateFlow(true)

    @Volatile
    private var cameraViewport = CameraViewport()

    @Volatile
    private var lastBuiltViewport: CameraViewport? = null

    /**
     * Pre-serialized GeoJSON strings emitted from a background worker thread so that
     * Compose UI state doesn't recompose on animation frames and the main thread only calls
     * `GeoJsonSource.setGeoJson(String)`.
     */
    private val _busesGeoJsonFlow = MutableStateFlow(EMPTY_FEATURE_COLLECTION_JSON)
    val busesGeoJsonFlow: StateFlow<String> = _busesGeoJsonFlow.asStateFlow()

    private val _highlightedBusesGeoJsonFlow = MutableStateFlow(EMPTY_FEATURE_COLLECTION_JSON)
    val highlightedBusesGeoJsonFlow: StateFlow<String> = _highlightedBusesGeoJsonFlow.asStateFlow()

    private val _routeLineGeoJsonFlow = MutableStateFlow(EMPTY_FEATURE_COLLECTION_JSON)
    val routeLineGeoJsonFlow: StateFlow<String> = _routeLineGeoJsonFlow.asStateFlow()

    private val _stopsGeoJsonFlow = MutableStateFlow(EMPTY_FEATURE_COLLECTION_JSON)
    val stopsGeoJsonFlow: StateFlow<String> = _stopsGeoJsonFlow.asStateFlow()

    private val _youBikeGeoJsonFlow = MutableStateFlow(EMPTY_FEATURE_COLLECTION_JSON)
    val youBikeGeoJsonFlow: StateFlow<String> = _youBikeGeoJsonFlow.asStateFlow()

    private val _youBikeStationsByNo = MutableStateFlow<Map<String, YouBikeStation>>(emptyMap())

    /**
     * Coalesced trigger channel for rebuilding the Buses GeoJSON string off the main thread.
     */
    private val geoJsonRebuildRequests = MutableSharedFlow<Unit>(
        replay = 1,
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    private var systemDarkMode: Boolean = false

    @Volatile
    private var poseTracks: Map<String, BusPoseTrack> = HashMap(4096)
    private var animationJob: Job? = null
    private var etaPollingJob: Job? = null
    private var tileUpdateJob: Job? = null
    private var searchComputeJob: Job? = null

    init {
        prepareOfflineMapStyle()
        observeSettingsAndStartPolling()
        observeGeoJsonRebuildRequests()
        observeRouteLineGeoJson()
        observeStopsGeoJson()
        observeYouBikeGeoJson()
        loadInitialRouteCatalog()
    }

    /**
     * Called from `BusMapScreen`'s `LifecycleEventObserver` on `ON_START` (`true`) and `ON_STOP` (`false`).
     * Immediately pauses/resumes polling loops and cancels in-flight interpolation when backgrounded.
     */
    fun setAppInForeground(inForeground: Boolean) {
        if (isAppInForeground.value == inForeground) return
        isAppInForeground.value = inForeground
        if (!inForeground) {
            animationJob?.cancel()
            _isBusAnimatingFlow.value = false
        }
    }

    /**
     * Updates the current MapLibre camera viewport bounds and zoom level.
     * Rebuilds the dynamic Buses GeoJSON with a 60% overscan buffer only when the new viewport
     * is no longer covered by [lastBuiltViewport].
     * Static datasets (YouBike and Bus Stops) are NOT rebuilt on camera pan/zoom.
     */
    fun updateCameraViewport(
        minLat: Double,
        maxLat: Double,
        minLon: Double,
        maxLon: Double,
        zoom: Double,
    ) {
        if (!minLat.isFinite() || !maxLat.isFinite() || !minLon.isFinite() || !maxLon.isFinite() || !zoom.isFinite()) {
            return
        }
        val nextViewport = CameraViewport(
            minLat = min(minLat, maxLat),
            maxLat = max(minLat, maxLat),
            minLon = min(minLon, maxLon),
            maxLon = max(minLon, maxLon),
            zoom = zoom,
        )
        cameraViewport = nextViewport
        val built = lastBuiltViewport
        if (built == null || !nextViewport.isCoveredBy(built)) {
            requestBusesGeoJsonRebuild()
        }
    }

    private fun loadInitialRouteCatalog() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                repository.ensureRoutesLoaded()
                repository.getCachedRoutes()
            }.onSuccess { routes ->
                _uiState.update { it.copy(allRoutes = routes) }
                if (_uiState.value.isSearchOpen) {
                    recomputeSearchResults()
                }
            }
        }
    }

    private fun observeGeoJsonRebuildRequests() {
        viewModelScope.launch(Dispatchers.Default) {
            geoJsonRebuildRequests.collect {
                val state = _uiState.value
                if (!state.isBusEnabled) {
                    lastBuiltViewport = null
                    _busesGeoJsonFlow.value = EMPTY_FEATURE_COLLECTION_JSON
                    _highlightedBusesGeoJsonFlow.value = EMPTY_FEATURE_COLLECTION_JSON
                    return@collect
                }
                val activeViewport = cameraViewport
                val selectedLineKey = state.selectedBus?.lineKey ?: state.selectedRoute?.bus?.lineKey
                val (otherJson, highlightedJson) = buildSplitBusesGeoJsonFromSnapshot(
                    buses = state.buses,
                    tracks = poseTracks,
                    selectedBusId = state.selectedBus?.busId,
                    followingBusId = state.followingBusId,
                    selectedLineKey = selectedLineKey,
                    pinnedBusIds = state.pinnedBusIds,
                    onlySelectedLine = state.isFilteringSelectedLineOnly && !selectedLineKey.isNullOrBlank(),
                    viewport = activeViewport,
                )
                lastBuiltViewport = activeViewport
                _busesGeoJsonFlow.value = otherJson
                _highlightedBusesGeoJsonFlow.value = highlightedJson
            }
        }
    }

    private fun observeRouteLineGeoJson() {
        viewModelScope.launch(Dispatchers.Default) {
            _uiState
                .map { it.selectedRoute?.routeLines.orEmpty() }
                .distinctUntilChanged()
                .collectLatest { lines ->
                    _routeLineGeoJsonFlow.value = buildRouteLineGeoJsonString(lines)
                }
        }
    }

    private fun observeStopsGeoJson() {
        viewModelScope.launch(Dispatchers.Default) {
            _uiState
                .map { Triple(it.selectedRoute?.stops.orEmpty(), it.selectedRouteEtas, it.selectedStopId) }
                .distinctUntilChanged()
                .collectLatest { (stops, etas, selectedStopId) ->
                    _stopsGeoJsonFlow.value = buildStopsGeoJsonString(stops, etas, selectedStopId)
                }
        }
    }

    private fun observeYouBikeGeoJson() {
        viewModelScope.launch(Dispatchers.Default) {
            _uiState
                .map {
                    YouBikeStateKey(
                        enabled = it.isYouBikeEnabled,
                        stations = it.youBikeStations,
                        selectedStationNo = it.selectedYouBikeStation?.stationNo,
                        isDarkTheme = it.isDarkTheme,
                    )
                }
                .distinctUntilChanged()
                .collectLatest { key ->
                    if (!key.enabled || key.stations.isEmpty()) {
                        _youBikeGeoJsonFlow.value = EMPTY_FEATURE_COLLECTION_JSON
                    } else {
                        _youBikeGeoJsonFlow.value = buildYouBikeGeoJsonString(
                            stations = key.stations,
                            selectedStationNo = key.selectedStationNo,
                            isDarkTheme = key.isDarkTheme,
                        )
                    }
                }
        }
    }

    private data class YouBikeStateKey(
        val enabled: Boolean,
        val stations: List<YouBikeStation>,
        val selectedStationNo: String?,
        val isDarkTheme: Boolean,
    )

    private fun requestBusesGeoJsonRebuild() {
        geoJsonRebuildRequests.tryEmit(Unit)
    }

    fun syncResolvedDarkTheme(isDark: Boolean) {
        systemDarkMode = isDark
        if (isDark != _uiState.value.isDarkTheme) {
            _uiState.update { it.copy(isDarkTheme = isDark) }
            prepareOfflineMapStyle(effectiveDarkOverride = isDark)
        }
    }

    fun updateSystemDarkMode(isSystemDark: Boolean) {
        if (systemDarkMode == isSystemDark) return
        systemDarkMode = isSystemDark
        val effectiveDark = resolveEffectiveDarkTheme(_uiState.value.themeMode, systemDarkMode)
        if (effectiveDark != _uiState.value.isDarkTheme) {
            _uiState.update { it.copy(isDarkTheme = effectiveDark) }
            prepareOfflineMapStyle(effectiveDarkOverride = effectiveDark)
        }
    }

    private fun resolveEffectiveDarkTheme(mode: ThemeMode, systemDark: Boolean): Boolean {
        return when (mode) {
            ThemeMode.SYSTEM -> systemDark
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
        }
    }

    private fun prepareOfflineMapStyle(effectiveDarkOverride: Boolean? = null) {
        viewModelScope.launch {
            runCatching {
                val settings = settingsRepository.settings.value
                val isDark = effectiveDarkOverride
                    ?: resolveEffectiveDarkTheme(settings.themeMode, systemDarkMode)
                val (styleJson, bundleStatus) = OfflineTileHelper.prepare3dStyleJson(
                    context = getApplication(),
                    settings = settings,
                    isDarkTheme = isDark,
                )
                Triple(styleJson, bundleStatus, isDark)
            }.onSuccess { (styleJson, bundleStatus, isDark) ->
                _uiState.update {
                    it.copy(
                        styleJson = styleJson,
                        styleVersion = it.styleVersion + 1,
                        isDarkTheme = isDark,
                        tileBundleStatus = bundleStatus,
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(errorMessage = "離線地圖載入失敗: ${err.localizedMessage}")
                }
            }
        }
    }

    private fun observeSettingsAndStartPolling() {
        // Sync settings state into UI state
        viewModelScope.launch {
            settingsRepository.settings.collect { settings ->
                val effectiveDark = resolveEffectiveDarkTheme(settings.themeMode, systemDarkMode)
                val themeChanged = effectiveDark != _uiState.value.isDarkTheme
                val prevBusEnabled = _uiState.value.isBusEnabled
                _uiState.update {
                    it.copy(
                        busUpdateIntervalSeconds = settings.busUpdateIntervalSeconds,
                        etaUpdateIntervalSeconds = settings.etaUpdateIntervalSeconds,
                        youBikeUpdateIntervalSeconds = settings.youBikeUpdateIntervalSeconds,
                        userLocationUpdateIntervalSeconds = settings.userLocationUpdateIntervalSeconds,
                        themeMode = settings.themeMode,
                        isDarkTheme = effectiveDark,
                        isBusEnabled = settings.isBusEnabled,
                        isYouBikeEnabled = settings.isYouBikeEnabled,
                        is3dBuildingsEnabled = settings.is3dBuildingsEnabled,
                        building3dOpacityPercent = settings.building3dOpacityPercent,
                        building3dHeightScalePercent = settings.building3dHeightScalePercent,
                    )
                }
                if (themeChanged) {
                    prepareOfflineMapStyle(effectiveDarkOverride = effectiveDark)
                }
                if (prevBusEnabled != settings.isBusEnabled) {
                    requestBusesGeoJsonRebuild()
                }
            }
        }

        // Independent Bus polling loop driven by (isBusEnabled, busUpdateIntervalSeconds, isAppInForeground)
        viewModelScope.launch {
            combine(
                settingsRepository.settings
                    .map { Pair(it.isBusEnabled, it.busUpdateIntervalSeconds) }
                    .distinctUntilChanged(),
                isAppInForeground,
            ) { (busEnabled, intervalSec), inForeground ->
                Triple(busEnabled, intervalSec, inForeground)
            }.collectLatest { (busEnabled, intervalSec, inForeground) ->
                if (!busEnabled) {
                    animationJob?.cancel()
                    _isBusAnimatingFlow.value = false
                    lastBuiltViewport = null
                    _busesGeoJsonFlow.value = EMPTY_FEATURE_COLLECTION_JSON
                    _highlightedBusesGeoJsonFlow.value = EMPTY_FEATURE_COLLECTION_JSON
                    return@collectLatest
                }
                if (!inForeground) {
                    animationJob?.cancel()
                    _isBusAnimatingFlow.value = false
                    return@collectLatest
                }
                val intervalMs = (intervalSec * 1000L).coerceAtLeast(3_000L)
                while (isActive && isAppInForeground.value) {
                    refreshBusesInternal()
                    delay(intervalMs)
                }
            }
        }

        // Independent YouBike polling loop driven by (isYouBikeEnabled, youBikeUpdateIntervalSeconds, isAppInForeground)
        viewModelScope.launch {
            combine(
                settingsRepository.settings
                    .map { Pair(it.isYouBikeEnabled, it.youBikeUpdateIntervalSeconds) }
                    .distinctUntilChanged(),
                isAppInForeground,
            ) { (enabled, intervalSec), inForeground ->
                Triple(enabled, intervalSec, inForeground)
            }.collectLatest { (enabled, intervalSec, inForeground) ->
                if (!enabled || !inForeground) return@collectLatest
                val youBikeIntervalMs = (intervalSec * 1000L).coerceAtLeast(10_000L)
                while (isActive && isAppInForeground.value) {
                    refreshYouBikeInternal()
                    delay(youBikeIntervalMs)
                }
            }
        }
    }

    fun refreshNow() {
        viewModelScope.launch {
            if (_uiState.value.isBusEnabled) {
                refreshBusesInternal()
            }
            if (_uiState.value.isYouBikeEnabled) {
                refreshYouBikeInternal()
            }
            val selectedRoute = _uiState.value.selectedRoute
            if (selectedRoute != null) {
                refreshSelectedRouteEtas(selectedRoute)
            }
        }
    }

    private suspend fun refreshBusesInternal() {
        _uiState.update { it.copy(isRefreshing = true) }
        try {
            val payload = repository.fetchRunningBuses()
            val allRoutes = repository.getCachedRoutes()
            val byId = HashMap<String, BusInfo>(payload.buses.size * 4 / 3 + 1)
            for (i in payload.buses.indices) {
                val bus = payload.buses[i]
                byId[bus.busId] = bus
            }
            val currentSelectedId = _uiState.value.selectedBus?.busId
            val updatedSelectedBus = currentSelectedId?.let { byId[it] } ?: _uiState.value.selectedBus
            val activeLineKey = updatedSelectedBus?.lineKey ?: _uiState.value.selectedRoute?.bus?.lineKey
            val sameLineCount = if (activeLineKey != null) {
                var count = 0
                for (i in payload.buses.indices) {
                    if (payload.buses[i].lineKey == activeLineKey) count++
                }
                count
            } else {
                0
            }

            _uiState.update { state ->
                state.copy(
                    isLoading = false,
                    isRefreshing = false,
                    buses = payload.buses,
                    busesById = byId,
                    allRoutes = allRoutes,
                    selectedBus = updatedSelectedBus,
                    sameLineBusCount = sameLineCount,
                    lastUpdatedText = "${payload.updateTime} · ${payload.buses.size} 輛營運中",
                    errorMessage = null,
                )
            }

            if (_uiState.value.isSearchOpen) {
                recomputeSearchResults()
            }

            animateBusPosesToNewSnapshot(payload.buses)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            _uiState.update { state ->
                state.copy(
                    isLoading = false,
                    isRefreshing = false,
                    errorMessage = "公車資料更新失敗: ${t.localizedMessage ?: "網路錯誤"}",
                )
            }
        }
    }

    private suspend fun refreshYouBikeInternal() {
        try {
            val stations = youBikeRepository.fetchTaipeiAndNewTaipeiStations()
            val byNo = HashMap<String, YouBikeStation>(stations.size * 4 / 3 + 1)
            for (i in stations.indices) {
                val st = stations[i]
                byNo[st.stationNo] = st
            }
            _youBikeStationsByNo.value = byNo

            _uiState.update { state ->
                val updatedSelected = state.selectedYouBikeStation?.stationNo?.let { byNo[it] }
                state.copy(
                    youBikeStations = stations,
                    youBikeStationCount = stations.size,
                    selectedYouBikeStation = updatedSelected,
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            // Keep existing cached YouBike stations if a transient network glitch occurs
        }
    }

    /**
     * Smoothly interpolates only buses whose coordinates or heading actually changed,
     * while building the MapLibre GeoJSON string on a background dispatcher.
     * When `cameraViewport.zoom < 12.5` or app is in background, skips multi-frame interpolation
     * and emits a single target snapshot update per poll.
     */
    private fun animateBusPosesToNewSnapshot(newBuses: List<BusInfo>) {
        animationJob?.cancel()
        _isBusAnimatingFlow.value = false

        val previousTracks = poseTracks
        if (previousTracks.isEmpty()) {
            val initialTracks = HashMap<String, BusPoseTrack>(newBuses.size * 4 / 3 + 1)
            for (i in newBuses.indices) {
                val bus = newBuses[i]
                initialTracks[bus.busId] = BusPoseTrack(
                    startLon = bus.longitude,
                    startLat = bus.latitude,
                    startAzimuth = bus.azimuth,
                    targetLon = bus.longitude,
                    targetLat = bus.latitude,
                    targetAzimuth = bus.azimuth,
                )
            }
            poseTracks = initialTracks
            val folId = _uiState.value.followingBusId
            _followedBusPoseFlow.value = folId?.let { initialTracks[it] }?.let {
                RenderedBusPose(it.currentLon, it.currentLat, it.currentAzimuth)
            }
            requestBusesGeoJsonRebuild()
            return
        }

        val updatedTracks = HashMap<String, BusPoseTrack>(newBuses.size * 4 / 3 + 1)
        val movingTracks = ArrayList<BusPoseTrack>(512)
        val activeViewport = cameraViewport
        val stateSnap = _uiState.value
        val activeLineKey = stateSnap.selectedBus?.lineKey ?: stateSnap.selectedRoute?.bus?.lineKey
        var hasVisibleMovement = false

        for (i in newBuses.indices) {
            val bus = newBuses[i]
            val prev = previousTracks[bus.busId]
            if (prev == null) {
                updatedTracks[bus.busId] = BusPoseTrack(
                    startLon = bus.longitude,
                    startLat = bus.latitude,
                    startAzimuth = bus.azimuth,
                    targetLon = bus.longitude,
                    targetLat = bus.latitude,
                    targetAzimuth = bus.azimuth,
                )
            } else {
                val dLat = bus.latitude - prev.currentLat
                val dLon = bus.longitude - prev.currentLon
                val movedDistance = abs(dLat) > 1e-5 || abs(dLon) > 1e-5
                val targetHeading = if (movedDistance) {
                    computeBearingDegrees(
                        lat1 = prev.currentLat,
                        lon1 = prev.currentLon,
                        lat2 = bus.latitude,
                        lon2 = bus.longitude,
                    )
                } else {
                    bus.azimuth
                }
                val movedHeading = abs(shortestAngleDelta(prev.currentAzimuth, targetHeading)) > 1.5f
                val hasMoved = movedDistance || movedHeading

                prev.startLon = prev.currentLon
                prev.startLat = prev.currentLat
                prev.startAzimuth = prev.currentAzimuth
                prev.targetLon = bus.longitude
                prev.targetLat = bus.latitude
                prev.targetAzimuth = targetHeading
                prev.hasMovedInBatch = hasMoved

                updatedTracks[bus.busId] = prev
                if (hasMoved) {
                    movingTracks.add(prev)
                    if (!hasVisibleMovement) {
                        val isHighlighted = bus.busId == stateSnap.selectedBus?.busId ||
                                bus.busId == stateSnap.followingBusId ||
                                stateSnap.pinnedBusIds.contains(bus.busId) ||
                                (activeLineKey != null && bus.lineKey == activeLineKey)
                        if (
                            isHighlighted ||
                            activeViewport.containsWithOverscan(bus.latitude, bus.longitude) ||
                            activeViewport.containsWithOverscan(prev.currentLat, prev.currentLon)
                        ) {
                            hasVisibleMovement = true
                        }
                    }
                }
            }
        }
        poseTracks = updatedTracks

        val shouldSkipMultiFrameAnimation = !hasVisibleMovement ||
            !isAppInForeground.value ||
                activeViewport.zoom < MIN_BUS_ANIMATION_ZOOM

        if (shouldSkipMultiFrameAnimation) {
            for (i in 0 until movingTracks.size) {
                val tr = movingTracks[i]
                tr.currentLon = tr.targetLon
                tr.currentLat = tr.targetLat
                tr.currentAzimuth = tr.targetAzimuth
            }
            val folId = _uiState.value.followingBusId
            _followedBusPoseFlow.value = folId?.let { updatedTracks[it] }?.let {
                RenderedBusPose(it.currentLon, it.currentLat, it.currentAzimuth)
            }
            requestBusesGeoJsonRebuild()
            return
        }

        animationJob = viewModelScope.launch(Dispatchers.Default) {
            _isBusAnimatingFlow.value = true
            try {
                val durationMs = ANIMATION_DURATION_MS
                val frameDelayMs = ANIMATION_FRAME_DELAY_MS
                val startRealtime = SystemClock.elapsedRealtime()

                while (isActive && isAppInForeground.value) {
                    if (cameraViewport.zoom < MIN_BUS_ANIMATION_ZOOM) {
                        for (i in 0 until movingTracks.size) {
                            val tr = movingTracks[i]
                            tr.currentLon = tr.targetLon
                            tr.currentLat = tr.targetLat
                            tr.currentAzimuth = tr.targetAzimuth
                        }
                        val state = _uiState.value
                        val folId = state.followingBusId
                        if (folId != null) {
                            val folTrack = updatedTracks[folId]
                            if (folTrack != null) {
                                _followedBusPoseFlow.value = RenderedBusPose(
                                    longitude = folTrack.currentLon,
                                    latitude = folTrack.currentLat,
                                    azimuth = folTrack.currentAzimuth,
                                )
                            }
                        }
                        requestBusesGeoJsonRebuild()
                        break
                    }

                    val elapsed = SystemClock.elapsedRealtime() - startRealtime
                    val rawFraction = (elapsed.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                    // Cubic ease-out: 1 - (1 - t)^3
                    val inv = 1f - rawFraction
                    val eased = 1f - (inv * inv * inv)

                    for (i in 0 until movingTracks.size) {
                        val tr = movingTracks[i]
                        tr.currentLon = tr.startLon + (tr.targetLon - tr.startLon) * eased
                        tr.currentLat = tr.startLat + (tr.targetLat - tr.startLat) * eased
                        tr.currentAzimuth = lerpAngleDegrees(tr.startAzimuth, tr.targetAzimuth, eased)
                    }

                    val state = _uiState.value
                    val folId = state.followingBusId
                    if (folId != null) {
                        val folTrack = updatedTracks[folId]
                        if (folTrack != null) {
                            _followedBusPoseFlow.value = RenderedBusPose(
                                longitude = folTrack.currentLon,
                                latitude = folTrack.currentLat,
                                azimuth = folTrack.currentAzimuth,
                            )
                        }
                    }

                    if (state.isBusEnabled) {
                        requestBusesGeoJsonRebuild()
                    }

                    if (rawFraction >= 1f) break
                    delay(frameDelayMs)
                }
            } finally {
                _isBusAnimatingFlow.value = false
            }
        }
    }

    // ---- Search Overlay Actions ----

    fun openSearch() {
        _uiState.update { it.copy(isSearchOpen = true) }
        recomputeSearchResults()
    }

    fun closeSearch() {
        _uiState.update { it.copy(isSearchOpen = false) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        recomputeSearchResults()
    }

    fun selectSearchFilterTab(tab: SearchFilterTab) {
        if (_uiState.value.searchFilterTab == tab) return
        _uiState.update { it.copy(searchFilterTab = tab) }
        recomputeSearchResults()
    }

    private fun recomputeSearchResults() {
        searchComputeJob?.cancel()
        val snapshotState = _uiState.value
        val query = snapshotState.searchQuery
        val tab = snapshotState.searchFilterTab
        val buses = snapshotState.buses
        val allRoutes = snapshotState.allRoutes
        val pinnedIds = snapshotState.pinnedBusIds

        searchComputeJob = viewModelScope.launch(Dispatchers.Default) {
            val computed = BusSearchEngine.search(
                query = query,
                tab = tab,
                liveBuses = buses,
                allRoutes = allRoutes,
                pinnedBusIds = pinnedIds,
            )
            _uiState.update { it.copy(searchResults = computed) }
        }
    }

    /**
     * Selects a specific bus by its license plate (`busId`) from the search overlay,
     * enabling bus display if disabled, highlighting its line, and following it.
     */
    fun selectLicensePlateFromSearch(busId: String) {
        if (!_uiState.value.isBusEnabled) {
            settingsRepository.setBusEnabled(true)
        }
        _uiState.update {
            it.copy(
                isSearchOpen = false,
                isFollowingUser = false,
                followingBusId = busId,
            )
        }
        selectBusById(busId)
    }

    /**
     * Selects a bus line from the search overlay and opens the vertical Bus Line Bottom Drawer
     * with stops, ETAs, and 去程 / 回程 direction tabs.
     */
    fun selectBusLineFromSearch(
        line: BusLineSearchResult,
        preferredGoBack: String? = null,
    ) {
        if (!_uiState.value.isBusEnabled) {
            settingsRepository.setBusEnabled(true)
        }
        val state = _uiState.value
        val goBack = preferredGoBack ?: if (line.goCount == 0 && line.backCount > 0) "1" else "0"
        val sameLineCount = state.buses.count { it.lineKey == line.lineKey }
        val sampleBus = state.buses.firstOrNull {
            it.lineKey == line.lineKey && it.goBack == goBack
        } ?: state.buses.firstOrNull { it.lineKey == line.lineKey }
        val mainRouteId = line.mainRouteId ?: sampleBus?.mainRouteId ?: line.lineKey.toIntOrNull()

        if (mainRouteId == null && sampleBus == null) return

        _followedBusPoseFlow.value = null
        _uiState.update {
            it.copy(
                isSearchOpen = false,
                selectedBus = null,
                isRouteDrawerOpen = true,
                selectedYouBikeStation = null,
                sameLineBusCount = sameLineCount,
                selectedRouteEtas = emptyMap(),
                selectedStopId = null,
                followingBusId = null,
                isFollowingUser = false,
                isRouteLoading = true,
            )
        }
        requestBusesGeoJsonRebuild()

        viewModelScope.launch {
            val routeOverlay = runCatching {
                val staticOverlay = mainRouteId?.let {
                    repository.getRouteOverlayForStaticRoute(
                        mainRouteId = it,
                        preferredGoBack = goBack,
                    )
                }
                staticOverlay ?: sampleBus?.let { bus ->
                    repository.getRouteOverlayForBus(
                        bus.copy(
                            busId = "ROUTE-${line.lineKey}-$goBack",
                            goBack = goBack,
                            dutyStatus = BusInfo.DUTY_INACTIVE_ROUTE,
                        ),
                    )
                }
            }.getOrNull()

            _uiState.update { current ->
                current.copy(
                    selectedBus = null,
                    selectedRoute = routeOverlay,
                    isRouteDrawerOpen = routeOverlay != null,
                    isRouteLoading = false,
                )
            }

            if (routeOverlay != null) {
                startEtaPollingForRoute(routeOverlay)
            }
            requestBusesGeoJsonRebuild()
        }
    }

    /**
     * Transitions from a selected bus to the Bus Line Bottom Drawer (e.g. when clicking the
     * route line path on the map or tapping "路線站牌" on the bus info card).
     */
    fun selectActiveRouteLine() {
        val state = _uiState.value
        val activeBus = state.selectedBus
        val activeRoute = state.selectedRoute
        if (activeBus == null && activeRoute == null) return

        _followedBusPoseFlow.value = null
        _uiState.update {
            it.copy(
                selectedBus = null,
                isRouteDrawerOpen = true,
                followingBusId = null,
                isFollowingUser = false,
            )
        }
        requestBusesGeoJsonRebuild()

        // If the route overlay is still loading or not yet fetched for activeBus, load it now
        if (activeRoute == null && activeBus != null) {
            viewModelScope.launch {
                val routeOverlay = runCatching {
                    repository.getRouteOverlayForBus(
                        activeBus.copy(
                            busId = "ROUTE-${activeBus.lineKey}-${activeBus.goBack}",
                            dutyStatus = BusInfo.DUTY_INACTIVE_ROUTE,
                        ),
                    )
                }.getOrNull()

                _uiState.update { current ->
                    current.copy(
                        selectedRoute = routeOverlay,
                        isRouteLoading = false,
                    )
                }
                if (routeOverlay != null) {
                    startEtaPollingForRoute(routeOverlay)
                }
            }
        }
    }

    /**
     * Switches between 去程 ("0") and 回程 ("1") in the Bus Line Bottom Drawer.
     */
    fun selectRouteDirection(targetGoBack: String) {
        val state = _uiState.value
        val baseBus = state.selectedRoute?.bus ?: state.selectedBus ?: return
        if (baseBus.goBack == targetGoBack && !state.isRouteLoading && state.selectedRoute != null) {
            return
        }

        val resolvedMainRouteId = baseBus.mainRouteId
            ?: baseBus.lineKey.toIntOrNull()
            ?: state.allRoutes.firstOrNull { it.nameZh == baseBus.routeName }?.id

        val placeholderBus = baseBus.copy(
            busId = "ROUTE-${baseBus.lineKey}-$targetGoBack",
            mainRouteId = resolvedMainRouteId,
            goBack = targetGoBack,
            dutyStatus = BusInfo.DUTY_INACTIVE_ROUTE,
        )

        _followedBusPoseFlow.value = null
        _uiState.update { current ->
            current.copy(
                selectedBus = null,
                isRouteDrawerOpen = true,
                selectedRoute = current.selectedRoute?.copy(bus = placeholderBus),
                selectedRouteEtas = emptyMap(),
                selectedStopId = null,
                followingBusId = null,
                isRouteLoading = true,
            )
        }
        requestBusesGeoJsonRebuild()

        viewModelScope.launch {
            val routeOverlay = runCatching {
                val staticOverlay = resolvedMainRouteId?.let {
                    repository.getRouteOverlayForStaticRoute(
                        mainRouteId = it,
                        preferredGoBack = targetGoBack,
                    )
                }
                staticOverlay ?: repository.getRouteOverlayForBus(placeholderBus)
            }.getOrNull()

            _uiState.update { current ->
                current.copy(
                    selectedRoute = routeOverlay,
                    isRouteLoading = false,
                )
            }

            if (routeOverlay != null) {
                startEtaPollingForRoute(routeOverlay)
            }
            requestBusesGeoJsonRebuild()
        }
    }

    fun selectBusById(busId: String) {
        val bus = _uiState.value.busesById[busId] ?: return
        val sameLineCount = _uiState.value.buses.count { it.lineKey == bus.lineKey }
        val keepFollowing = if (_uiState.value.followingBusId != null) bus.busId else null
        val track = poseTracks[bus.busId]
        _followedBusPoseFlow.value = if (keepFollowing != null) {
            if (track != null) {
                RenderedBusPose(track.currentLon, track.currentLat, track.currentAzimuth)
            } else {
                RenderedBusPose(bus.longitude, bus.latitude, bus.azimuth)
            }
        } else {
            null
        }

        _uiState.update {
            it.copy(
                selectedBus = bus,
                isRouteDrawerOpen = false,
                selectedYouBikeStation = null,
                sameLineBusCount = sameLineCount,
                selectedRouteEtas = emptyMap(),
                selectedStopId = null,
                followingBusId = keepFollowing,
                isRouteLoading = true,
            )
        }
        requestBusesGeoJsonRebuild()

        viewModelScope.launch {
            val routeOverlay = runCatching {
                repository.getRouteOverlayForBus(bus)
            }.getOrNull()

            _uiState.update { state ->
                if (state.selectedBus?.busId == busId) {
                    state.copy(
                        selectedRoute = routeOverlay,
                        isRouteLoading = false,
                    )
                } else {
                    state
                }
            }

            if (routeOverlay != null && _uiState.value.selectedBus?.busId == busId) {
                startEtaPollingForRoute(routeOverlay)
            }
        }
    }

    fun selectYouBikeStation(stationNo: String) {
        val station = _youBikeStationsByNo.value[stationNo] ?: return
        etaPollingJob?.cancel()
        _followedBusPoseFlow.value = null
        _uiState.update {
            it.copy(
                selectedYouBikeStation = station,
                selectedBus = null,
                selectedRoute = null,
                isRouteDrawerOpen = false,
                isFilteringSelectedLineOnly = false,
                sameLineBusCount = 0,
                selectedRouteEtas = emptyMap(),
                selectedStopId = null,
                isRouteLoading = false,
                followingBusId = null,
                isFollowingUser = false,
            )
        }
        requestBusesGeoJsonRebuild()
    }

    fun clearSelectedYouBikeStation() {
        _uiState.update { it.copy(selectedYouBikeStation = null) }
    }

    private fun startEtaPollingForRoute(routeOverlay: SelectedBusRouteOverlay) {
        etaPollingJob?.cancel()
        etaPollingJob = viewModelScope.launch {
            combine(
                settingsRepository.settings
                    .map { it.etaUpdateIntervalSeconds }
                    .distinctUntilChanged(),
                isAppInForeground,
            ) { intervalSec, inForeground ->
                intervalSec to inForeground
            }.collectLatest { (intervalSec, inForeground) ->
                if (!inForeground) return@collectLatest
                val intervalMs = (intervalSec * 1000L).coerceAtLeast(5_000L)
                while (isActive && isAppInForeground.value) {
                    val currentRoute = _uiState.value.selectedRoute
                    if (
                        currentRoute == null ||
                        currentRoute.bus.lineKey != routeOverlay.bus.lineKey ||
                        currentRoute.bus.goBack != routeOverlay.bus.goBack
                    ) {
                        break
                    }
                    refreshSelectedRouteEtas(currentRoute)
                    delay(intervalMs)
                }
            }
        }
    }

    private suspend fun refreshSelectedRouteEtas(routeOverlay: SelectedBusRouteOverlay) {
        val stopIds = routeOverlay.stops.mapTo(HashSet(routeOverlay.stops.size * 4 / 3 + 1)) { it.id }
        if (stopIds.isEmpty()) return
        val etas = runCatching {
            repository.fetchEstimateTimesForStops(
                mainRouteId = routeOverlay.bus.mainRouteId,
                stopIds = stopIds,
            )
        }.getOrDefault(emptyMap())

        if (etas.isNotEmpty()) {
            _uiState.update { state ->
                if (
                    state.selectedRoute?.bus?.lineKey == routeOverlay.bus.lineKey &&
                    state.selectedRoute.bus.goBack == routeOverlay.bus.goBack
                ) {
                    state.copy(selectedRouteEtas = etas)
                } else {
                    state
                }
            }
        }
    }

    fun selectStop(stopId: Int) {
        _followedBusPoseFlow.value = null
        _uiState.update { state ->
            state.copy(
                selectedStopId = stopId,
                selectedBus = null,
                isRouteDrawerOpen = true,
                followingBusId = null,
                isFollowingUser = false,
            )
        }
        requestBusesGeoJsonRebuild()
    }

    fun clearSelectedBus() {
        etaPollingJob?.cancel()
        _followedBusPoseFlow.value = null
        _uiState.update {
            it.copy(
                selectedBus = null,
                selectedRoute = null,
                isRouteDrawerOpen = false,
                isFilteringSelectedLineOnly = false,
                sameLineBusCount = 0,
                selectedRouteEtas = emptyMap(),
                selectedStopId = null,
                isRouteLoading = false,
                followingBusId = null,
            )
        }
        requestBusesGeoJsonRebuild()
    }

    fun toggleFilterSelectedLineOnly() {
        val currentState = _uiState.value
        val hasLine = currentState.selectedBus != null || currentState.selectedRoute != null
        if (!hasLine) return
        _uiState.update {
            it.copy(isFilteringSelectedLineOnly = !it.isFilteringSelectedLineOnly)
        }
        requestBusesGeoJsonRebuild()
    }

    fun disableFilterSelectedLineOnly() {
        if (!_uiState.value.isFilteringSelectedLineOnly) return
        _uiState.update { it.copy(isFilteringSelectedLineOnly = false) }
        requestBusesGeoJsonRebuild()
    }

    fun togglePinBus(busId: String) {
        _uiState.update { state ->
            val updated = state.pinnedBusIds.toMutableSet()
            if (!updated.add(busId)) {
                updated.remove(busId)
            }
            state.copy(pinnedBusIds = updated)
        }
        requestBusesGeoJsonRebuild()
        if (_uiState.value.isSearchOpen) {
            recomputeSearchResults()
        }
    }

    fun clearAllPinnedBuses() {
        _uiState.update { it.copy(pinnedBusIds = emptySet()) }
        requestBusesGeoJsonRebuild()
        if (_uiState.value.isSearchOpen) {
            recomputeSearchResults()
        }
    }

    fun toggleFollowSelectedBus() {
        var nextPose: RenderedBusPose? = null
        var didChange = false
        _uiState.update { state ->
            val selectedBus = state.selectedBus
            if (selectedBus == null || selectedBus.isInactiveRoutePlaceholder) return@update state
            val selectedId = selectedBus.busId
            val newFollowId = if (state.followingBusId == selectedId) null else selectedId
            val track = newFollowId?.let { poseTracks[it] }
            nextPose = if (newFollowId != null) {
                track?.let { RenderedBusPose(it.currentLon, it.currentLat, it.currentAzimuth) }
                    ?: RenderedBusPose(selectedBus.longitude, selectedBus.latitude, selectedBus.azimuth)
            } else {
                null
            }
            didChange = true
            state.copy(
                followingBusId = newFollowId,
                isFollowingUser = newFollowId == null && state.isFollowingUser,
            )
        }
        if (didChange) {
            _followedBusPoseFlow.value = nextPose
            requestBusesGeoJsonRebuild()
        }
    }

    fun stopFollowingBus() {
        if (_uiState.value.followingBusId != null) {
            _followedBusPoseFlow.value = null
            _uiState.update { it.copy(followingBusId = null) }
        }
    }

    fun setFollowUserLocation(follow: Boolean) {
        if (follow) {
            _followedBusPoseFlow.value = null
        }
        _uiState.update { state ->
            state.copy(
                isFollowingUser = follow,
                followingBusId = if (follow) null else state.followingBusId,
            )
        }
    }

    fun toggleFollowUserLocation() {
        val next = !_uiState.value.isFollowingUser
        setFollowUserLocation(next)
    }

    fun onUserGesturePanOrFling() {
        _followedBusPoseFlow.value = null
        _uiState.update { state ->
            if (state.isFollowingUser || state.followingBusId != null) {
                state.copy(
                    isFollowingUser = false,
                    followingBusId = null,
                )
            } else {
                state
            }
        }
    }

    fun updateLocationPermission(granted: Boolean) {
        _uiState.update { it.copy(hasLocationPermission = granted) }
    }

    fun updateUserLocation(location: UserLocationState) {
        val prev = _userLocationFlow.value
        if (prev != null &&
            abs(prev.latitude - location.latitude) < 1e-5 &&
            abs(prev.longitude - location.longitude) < 1e-5 &&
            abs(prev.bearing - location.bearing) < 2f
        ) {
            return
        }
        _userLocationFlow.value = location
    }

    fun toggle3dMode() {
        _uiState.update { it.copy(is3dMode = !it.is3dMode) }
    }

    fun toggleBusEnabled() {
        val next = !_uiState.value.isBusEnabled
        setBusEnabled(next)
    }

    fun setBusEnabled(enabled: Boolean) {
        settingsRepository.setBusEnabled(enabled)
        if (!enabled) {
            etaPollingJob?.cancel()
            _followedBusPoseFlow.value = null
            _uiState.update {
                it.copy(
                    isBusEnabled = false,
                    selectedBus = null,
                    selectedRoute = null,
                    isRouteDrawerOpen = false,
                    isFilteringSelectedLineOnly = false,
                    sameLineBusCount = 0,
                    selectedRouteEtas = emptyMap(),
                    selectedStopId = null,
                    followingBusId = null,
                )
            }
            requestBusesGeoJsonRebuild()
        } else {
            _uiState.update { it.copy(isBusEnabled = true) }
            requestBusesGeoJsonRebuild()
        }
    }

    fun toggleYouBikeEnabled() {
        val next = !_uiState.value.isYouBikeEnabled
        setYouBikeEnabled(next)
    }

    fun setYouBikeEnabled(enabled: Boolean) {
        settingsRepository.setYouBikeEnabled(enabled)
        if (!enabled) {
            _uiState.update {
                it.copy(
                    isYouBikeEnabled = false,
                    selectedYouBikeStation = null,
                )
            }
        }
    }

    fun set3dBuildingsEnabled(enabled: Boolean) {
        settingsRepository.set3dBuildingsEnabled(enabled)
    }

    fun setBuilding3dOpacityPercent(percent: Int) {
        settingsRepository.setBuilding3dOpacityPercent(percent)
    }

    fun setBuilding3dHeightScalePercent(percent: Int) {
        settingsRepository.setBuilding3dHeightScalePercent(percent)
    }

    fun setThemeMode(mode: ThemeMode) {
        settingsRepository.setThemeMode(mode)
    }

    // ---- Settings & Decoupled Interval / Manual Tile Update Actions ----

    fun openSettings() {
        viewModelScope.launch {
            val settings = settingsRepository.settings.value
            val (_, status) = OfflineTileHelper.prepare3dStyleJson(
                context = getApplication(),
                settings = settings,
                isDarkTheme = _uiState.value.isDarkTheme,
            )
            _uiState.update {
                it.copy(
                    isSettingsOpen = true,
                    tileBundleStatus = status,
                )
            }
        }
    }

    fun closeSettings() {
        _uiState.update { it.copy(isSettingsOpen = false) }
    }

    fun setBusUpdateIntervalSeconds(seconds: Int) {
        settingsRepository.setBusUpdateIntervalSeconds(seconds)
    }

    fun setEtaUpdateIntervalSeconds(seconds: Int) {
        settingsRepository.setEtaUpdateIntervalSeconds(seconds)
    }

    fun setYouBikeUpdateIntervalSeconds(seconds: Int) {
        settingsRepository.setYouBikeUpdateIntervalSeconds(seconds)
    }

    fun setUserLocationUpdateIntervalSeconds(seconds: Int) {
        settingsRepository.setUserLocationUpdateIntervalSeconds(seconds)
    }

    fun startManualTileUpdate() {
        if (_uiState.value.tileUpdateProgress.isUpdating) return
        tileUpdateJob?.cancel()
        tileUpdateJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    tileUpdateProgress = TileUpdateProgressState(
                        isUpdating = true,
                        completedTiles = 0,
                        totalTiles = 0,
                        statusMessage = "正在連線 OpenFreeMap 圖磚伺服器…",
                        isError = false,
                    ),
                )
            }

            runCatching {
                OfflineTileHelper.downloadLatestTaipeiTiles(
                    context = getApplication(),
                    onProgress = { done, total ->
                        _uiState.update { state ->
                            state.copy(
                                tileUpdateProgress = state.tileUpdateProgress.copy(
                                    isUpdating = true,
                                    completedTiles = done,
                                    totalTiles = total,
                                    statusMessage = null,
                                ),
                            )
                        }
                    },
                )
            }.onSuccess { updatedFileName ->
                val now = System.currentTimeMillis()
                settingsRepository.recordCustomTilesUpdated(updatedFileName, now)
                val (styleJson, status) = OfflineTileHelper.prepare3dStyleJson(
                    context = getApplication(),
                    settings = settingsRepository.settings.value,
                    isDarkTheme = _uiState.value.isDarkTheme,
                )
                _uiState.update { state ->
                    state.copy(
                        styleJson = styleJson,
                        styleVersion = state.styleVersion + 1,
                        tileBundleStatus = status,
                        tileUpdateProgress = TileUpdateProgressState(
                            isUpdating = false,
                            statusMessage = "圖磚更新完成！已套用最新大台北 3D 地圖圖磚。",
                            isError = false,
                        ),
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) {
                    _uiState.update { state ->
                        state.copy(
                            tileUpdateProgress = TileUpdateProgressState(
                                isUpdating = false,
                                statusMessage = "已取消手動更新地圖圖磚。",
                                isError = false,
                            ),
                        )
                    }
                } else {
                    _uiState.update { state ->
                        state.copy(
                            tileUpdateProgress = TileUpdateProgressState(
                                isUpdating = false,
                                statusMessage = "更新失敗：${err.localizedMessage ?: "網路錯誤"}",
                                isError = true,
                            ),
                        )
                    }
                }
            }
        }
    }

    fun cancelManualTileUpdate() {
        tileUpdateJob?.cancel()
    }

    fun restoreBundledTiles() {
        if (_uiState.value.tileUpdateProgress.isUpdating) return
        viewModelScope.launch {
            OfflineTileHelper.deleteCustomUpdatedTiles(getApplication())
            settingsRepository.clearCustomTilesToBundled()
            val (styleJson, status) = OfflineTileHelper.prepare3dStyleJson(
                context = getApplication(),
                settings = settingsRepository.settings.value,
                isDarkTheme = _uiState.value.isDarkTheme,
            )
            _uiState.update { state ->
                state.copy(
                    styleJson = styleJson,
                    styleVersion = state.styleVersion + 1,
                    tileBundleStatus = status,
                    tileUpdateProgress = TileUpdateProgressState(
                        isUpdating = false,
                        statusMessage = "已還原為應用程式內建離線地圖圖磚。",
                        isError = false,
                    ),
                )
            }
        }
    }

    companion object {
        const val EMPTY_FEATURE_COLLECTION_JSON = """{"type":"FeatureCollection","features":[]}"""

        private const val ANIMATION_DURATION_MS = 1_050L
        private const val ANIMATION_FRAME_DELAY_MS = 33L // 120 FPS high-refresh-rate interpolation
        private const val MIN_BUS_ANIMATION_ZOOM = 12.5

        private val sharedBusGeoJsonBuilder = StringBuilder(262_144)
        private val sharedHighlightedGeoJsonBuilder = StringBuilder(16_384)

        // Feature properties for Buses (minimal set for MapLibre symbol layers & click hit-testing)
        const val PROP_BUS_ID = "busId"
        const val PROP_ROUTE_NAME = "routeName"
        const val PROP_AZIMUTH = "azimuth"
        const val PROP_TIER = "tier"

        // Tier constants for MapLibre layer filtering
        const val TIER_OTHER = 0
        const val TIER_SAME_LINE = 1
        const val TIER_PINNED = 2
        const val TIER_SELECTED = 3

        // Feature properties for Bus Stops (minimal set)
        const val PROP_STOP_ID = "stopId"
        const val PROP_STOP_LABEL = "stopLabel"
        const val PROP_STOP_SELECTED = "stopSelected"

        // Feature properties for YouBike Stations
        const val PROP_YB_NO = "stationNo"
        const val PROP_YB_ICON = "ybIcon"
        const val PROP_YB_SELECTED = "ybSelected"

        fun shortestAngleDelta(fromDeg: Float, toDeg: Float): Float {
            return ((toDeg - fromDeg + 540f) % 360f) - 180f
        }

        fun lerpAngleDegrees(fromDeg: Float, toDeg: Float, fraction: Float): Float {
            val delta = shortestAngleDelta(fromDeg, toDeg)
            return (fromDeg + delta * fraction + 360f) % 360f
        }

        fun computeBearingDegrees(
            lat1: Double,
            lon1: Double,
            lat2: Double,
            lon2: Double,
        ): Float {
            val phi1 = Math.toRadians(lat1)
            val phi2 = Math.toRadians(lat2)
            val dLambda = Math.toRadians(lon2 - lon1)
            val y = sin(dLambda) * cos(phi2)
            val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLambda)
            val theta = Math.toDegrees(atan2(y, x))
            return ((theta + 360.0) % 360.0).toFloat()
        }

        /**
         * Appends a coordinate rounded to 6 decimal places (~11 cm precision) without
         * allocating `String.format` / `Formatter` / `Locale` objects.
         */
        fun appendFixed6(sb: StringBuilder, value: Double) {
            if (!value.isFinite()) {
                sb.append("0.0")
                return
            }
            var scaled = (value * 1_000_000.0).roundToLong()
            if (scaled < 0L) {
                sb.append('-')
                scaled = -scaled
            }
            val intPart = scaled / 1_000_000L
            val fracPart = scaled % 1_000_000L
            sb.append(intPart).append('.')
            when {
                fracPart < 10L -> sb.append("00000")
                fracPart < 100L -> sb.append("0000")
                fracPart < 1_000L -> sb.append("000")
                fracPart < 10_000L -> sb.append("00")
                fracPart < 100_000L -> sb.append('0')
            }
            sb.append(fracPart)
        }

        /**
         * Appends a heading angle rounded to 1 decimal place without allocations.
         */
        fun appendFixed1(sb: StringBuilder, value: Float) {
            if (!value.isFinite()) {
                sb.append("0.0")
                return
            }
            var scaled = (value * 10f).roundToLong()
            if (scaled < 0L) {
                sb.append('-')
                scaled = -scaled
            }
            sb.append(scaled / 10L).append('.').append(scaled % 10L)
        }

        fun appendJsonEscaped(sb: StringBuilder, text: String) {
            for (i in 0 until text.length) {
                when (val ch = text[i]) {
                    '"' -> sb.append("\\\"")
                    '\\' -> sb.append("\\\\")
                    '\n' -> sb.append("\\n")
                    '\r' -> sb.append("\\r")
                    '\t' -> sb.append("\\t")
                    else -> sb.append(ch)
                }
            }
        }

        private fun buildSplitBusesGeoJsonFromSnapshot(
            buses: List<BusInfo>,
            tracks: Map<String, BusPoseTrack>,
            selectedBusId: String?,
            followingBusId: String?,
            selectedLineKey: String?,
            pinnedBusIds: Set<String>,
            onlySelectedLine: Boolean = false,
            viewport: CameraViewport? = null,
        ): Pair<String, String> {
            if (buses.isEmpty()) {
                return EMPTY_FEATURE_COLLECTION_JSON to EMPTY_FEATURE_COLLECTION_JSON
            }
            synchronized(sharedBusGeoJsonBuilder) {
                val otherSb = sharedBusGeoJsonBuilder
                val highSb = sharedHighlightedGeoJsonBuilder
                otherSb.setLength(0)
                highSb.setLength(0)
                otherSb.append("""{"type":"FeatureCollection","features":[""")
                highSb.append("""{"type":"FeatureCollection","features":[""")

                var hasOther = false
                var hasHigh = false

                for (i in buses.indices) {
                    val bus = buses[i]
                    val isSelected = bus.busId == selectedBusId
                    val isFollowed = bus.busId == followingBusId
                    val isPinned = pinnedBusIds.contains(bus.busId)
                    val isSameLine = selectedLineKey != null && bus.lineKey == selectedLineKey

                    if (onlySelectedLine && !isSelected && !isSameLine && !isPinned) {
                        continue
                    }

                    val track = tracks[bus.busId]
                    val lon = track?.currentLon ?: bus.longitude
                    val lat = track?.currentLat ?: bus.latitude
                    val azimuth = track?.currentAzimuth ?: bus.azimuth

                    val tier = when {
                        isSelected -> TIER_SELECTED
                        isPinned -> TIER_PINNED
                        isSameLine -> TIER_SAME_LINE
                        else -> TIER_OTHER
                    }

                    if (tier == TIER_OTHER) {
                        if (!isFollowed && viewport != null && !viewport.containsWithOverscan(
                                lat,
                                lon
                            )
                        ) {
                            continue
                        }
                        if (hasOther) otherSb.append(',')
                        hasOther = true
                        appendBusFeatureJson(otherSb, bus, lon, lat, azimuth, TIER_OTHER)
                    } else {
                        if (hasHigh) highSb.append(',')
                        hasHigh = true
                        appendBusFeatureJson(highSb, bus, lon, lat, azimuth, tier)
                    }
                }
                otherSb.append("]}")
                highSb.append("]}")
                val otherJson = if (hasOther) otherSb.toString() else EMPTY_FEATURE_COLLECTION_JSON
                val highJson = if (hasHigh) highSb.toString() else EMPTY_FEATURE_COLLECTION_JSON
                return otherJson to highJson
            }
        }

        /**
         * Public helper for unit tests and direct `RenderedBusPose` map serialization.
         */
        fun buildBusesGeoJsonString(
            buses: List<BusInfo>,
            poses: Map<String, RenderedBusPose>,
            selectedBusId: String?,
            selectedLineKey: String?,
            pinnedBusIds: Set<String>,
            onlySelectedLine: Boolean = false,
            followingBusId: String? = null,
            viewport: CameraViewport? = null,
        ): String {
            if (buses.isEmpty()) return EMPTY_FEATURE_COLLECTION_JSON
            val sb = StringBuilder(buses.size * 120 + 64)
            sb.append("""{"type":"FeatureCollection","features":[""")
            var hasWritten = false
            for (i in buses.indices) {
                val bus = buses[i]
                val isSelected = bus.busId == selectedBusId
                val isFollowed = bus.busId == followingBusId
                val isPinned = pinnedBusIds.contains(bus.busId)
                val isSameLine = selectedLineKey != null && bus.lineKey == selectedLineKey
                if (onlySelectedLine && !isSelected && !isSameLine) {
                    continue
                }
                val pose = poses[bus.busId]
                val lon = pose?.longitude ?: bus.longitude
                val lat = pose?.latitude ?: bus.latitude
                val azimuth = pose?.azimuth ?: bus.azimuth

                val alwaysInclude = isSelected || isFollowed || isPinned || isSameLine
                if (!alwaysInclude && viewport != null && !viewport.containsWithOverscan(lat, lon)) {
                    continue
                }

                val tier = when {
                    isSelected -> TIER_SELECTED
                    isPinned -> TIER_PINNED
                    isSameLine -> TIER_SAME_LINE
                    else -> TIER_OTHER
                }

                if (hasWritten) sb.append(',')
                hasWritten = true
                appendBusFeatureJson(sb, bus, lon, lat, azimuth, tier)
            }
            sb.append("]}")
            return sb.toString()
        }

        private fun appendBusFeatureJson(
            sb: StringBuilder,
            bus: BusInfo,
            lon: Double,
            lat: Double,
            azimuth: Float,
            tier: Int,
        ) {
            sb.append("""{"type":"Feature","geometry":{"type":"Point","coordinates":[""")
            appendFixed6(sb, lon)
            sb.append(',')
            appendFixed6(sb, lat)
            sb.append("""]},"properties":{"busId":"""")
            appendJsonEscaped(sb, bus.busId)
            sb.append("""","routeName":"""")
            appendJsonEscaped(sb, bus.routeName)
            sb.append("""","azimuth":""")
            appendFixed1(sb, azimuth)
            sb.append(""","tier":""")
            sb.append(tier)
            sb.append("}}")
        }

        fun buildRouteLineGeoJsonString(lines: List<List<Point>>): String {
            if (lines.isEmpty()) return EMPTY_FEATURE_COLLECTION_JSON
            val sb = StringBuilder(4096)
            sb.append("""{"type":"FeatureCollection","features":[""")
            var writtenLines = 0
            for (i in lines.indices) {
                val segment = lines[i]
                if (segment.size < 2) continue
                if (writtenLines > 0) sb.append(',')
                writtenLines++
                sb.append("""{"type":"Feature","geometry":{"type":"LineString","coordinates":[""")
                for (j in segment.indices) {
                    if (j > 0) sb.append(',')
                    val pt = segment[j]
                    sb.append('[')
                    appendFixed6(sb, pt.longitude())
                    sb.append(',')
                    appendFixed6(sb, pt.latitude())
                    sb.append(']')
                }
                sb.append("""]},"properties":{}}""")
            }
            sb.append("]}")
            return sb.toString()
        }

        fun buildStopsGeoJsonString(
            stops: List<BusStop>,
            etas: Map<Int, StopEtaInfo>,
            selectedStopId: Int?,
        ): String {
            if (stops.isEmpty()) return EMPTY_FEATURE_COLLECTION_JSON
            val sb = StringBuilder(stops.size * 120 + 64)
            sb.append("""{"type":"FeatureCollection","features":[""")
            for (i in stops.indices) {
                val stop = stops[i]
                val eta = etas[stop.id]
                val shortMapEta = eta?.shortMapLabel.orEmpty()
                val isSelected = if (stop.id == selectedStopId) 1 else 0

                if (i > 0) sb.append(',')
                sb.append("""{"type":"Feature","geometry":{"type":"Point","coordinates":[""")
                appendFixed6(sb, stop.longitude)
                sb.append(',')
                appendFixed6(sb, stop.latitude)
                sb.append("""]},"properties":{"stopId":""")
                sb.append(stop.id)
                sb.append(""","stopLabel":"""")
                sb.append(stop.seqNo).append(". ")
                appendJsonEscaped(sb, stop.nameZh)
                if (shortMapEta.isNotBlank()) {
                    sb.append(" · ")
                    appendJsonEscaped(sb, shortMapEta)
                }
                sb.append("""","stopSelected":""")
                sb.append(isSelected)
                sb.append("}}")
            }
            sb.append("]}")
            return sb.toString()
        }

        fun buildYouBikeGeoJsonString(
            stations: List<YouBikeStation>,
            selectedStationNo: String?,
            isDarkTheme: Boolean = false,
        ): String {
            if (stations.isEmpty()) return EMPTY_FEATURE_COLLECTION_JSON
            val sb = StringBuilder(stations.size * 145 + 64)
            sb.append("""{"type":"FeatureCollection","features":[""")
            for (i in stations.indices) {
                val st = stations[i]
                val isSel = st.stationNo == selectedStationNo
                if (i > 0) sb.append(',')
                sb.append("""{"type":"Feature","geometry":{"type":"Point","coordinates":[""")
                appendFixed6(sb, st.longitude)
                sb.append(',')
                appendFixed6(sb, st.latitude)
                sb.append("""]},"properties":{"stationNo":"""")
                appendJsonEscaped(sb, st.stationNo)
                sb.append("""","ybIcon":"""")
                appendJsonEscaped(sb, st.markerImageId(selected = isSel, isDarkTheme = isDarkTheme))
                sb.append("""","ybSelected":""")
                sb.append(if (isSel) 1 else 0)
                sb.append("}}")
            }
            sb.append("]}")
            return sb.toString()
        }
    }
}
