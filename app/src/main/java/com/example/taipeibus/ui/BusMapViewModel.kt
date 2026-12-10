package com.example.taipeibus.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.taipeibus.R
import com.example.taipeibus.data.AppliedLiveState
import com.example.taipeibus.data.AppSettingsRepository
import com.example.taipeibus.data.BusInfo
import com.example.taipeibus.data.BusLineSearchResult
import com.example.taipeibus.data.BusStop
import com.example.taipeibus.data.BusStopSearchResult
import com.example.taipeibus.data.LiveStreamAccumulator
import com.example.taipeibus.data.LiveStreamClient
import com.example.taipeibus.data.LiveStreamEvent
import com.example.taipeibus.data.MetroGeoJsonBundle
import com.example.taipeibus.data.MetroRepository
import com.example.taipeibus.data.SearchFilterTab
import com.example.taipeibus.data.SelectedBusRouteOverlay
import com.example.taipeibus.data.SelectedStopGroupOverlay
import com.example.taipeibus.data.StopEtaInfo
import com.example.taipeibus.data.StopRouteEntry
import com.example.taipeibus.data.TaggedRoutePolyline
import com.example.taipeibus.data.TaipeiBusRepository
import com.example.taipeibus.data.ThemeMode
import com.example.taipeibus.data.ViewportFilterHelper
import com.example.taipeibus.data.YouBikeStation
import com.example.taipeibus.domain.BusSearchEngine
import com.example.taipeibus.map.BusPoseInterpolator
import com.example.taipeibus.map.CameraViewport
import com.example.taipeibus.map.GeoJsonSerializer
import com.example.taipeibus.map.GeoJsonSerializer.EMPTY_FEATURE_COLLECTION_JSON
import com.example.taipeibus.map.OfflineTileHelper
import com.example.taipeibus.map.RenderedBusPose
import com.example.taipeibus.proto.v1.BBox
import com.example.taipeibus.proto.v1.SubscribeFilter
import com.example.taipeibus.ui.util.shortMapLabel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.maplibre.geojson.Point
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

class BusMapViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val repository = TaipeiBusRepository(appContext)
    private val liveStreamClient = LiveStreamClient(appContext)
    private val liveAccumulator = LiveStreamAccumulator()
    private val settingsRepository = AppSettingsRepository(appContext)

    private val geoJsonRebuildRequests = MutableSharedFlow<Unit>(
        replay = 1,
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    private val poseInterpolator = BusPoseInterpolator(
        scope = viewModelScope,
        onRebuildRequested = ::requestBusesGeoJsonRebuild,
    )

    private val selectionBackStack = ArrayDeque<SelectionHistoryEntry>()

    private val _uiState = MutableStateFlow(
        BusMapUiState(
            lastUpdatedText = appContext.getString(R.string.loading_short),
            busUpdateIntervalSeconds = settingsRepository.settings.value.busUpdateIntervalSeconds,
            etaUpdateIntervalSeconds = settingsRepository.settings.value.etaUpdateIntervalSeconds,
            youBikeUpdateIntervalSeconds = settingsRepository.settings.value.youBikeUpdateIntervalSeconds,
            userLocationUpdateIntervalSeconds = settingsRepository.settings.value.userLocationUpdateIntervalSeconds,
            themeMode = settingsRepository.settings.value.themeMode,
            isBusEnabled = settingsRepository.settings.value.isBusEnabled,
            isMetroEnabled = settingsRepository.settings.value.isMetroEnabled,
            isYouBikeEnabled = settingsRepository.settings.value.isYouBikeEnabled,
            is3dBuildingsEnabled = settingsRepository.settings.value.is3dBuildingsEnabled,
            building3dOpacityPercent = settingsRepository.settings.value.building3dOpacityPercent,
            building3dHeightScalePercent = settingsRepository.settings.value.building3dHeightScalePercent,
            pinnedBusIds = settingsRepository.getPinnedBusIds(),
            pinnedLineKeys = settingsRepository.getPinnedLineKeys(),
        ),
    )
    val uiState: StateFlow<BusMapUiState> = _uiState.asStateFlow()

    private val _metroBundleFlow = MutableStateFlow<MetroGeoJsonBundle?>(null)
    val metroBundleFlow: StateFlow<MetroGeoJsonBundle?> = _metroBundleFlow.asStateFlow()

    val followedBusPoseFlow: StateFlow<RenderedBusPose?> = poseInterpolator.followedBusPoseFlow
    val isBusAnimatingFlow: StateFlow<Boolean> = poseInterpolator.isBusAnimatingFlow

    private val _userLocationFlow = MutableStateFlow<UserLocationState?>(null)
    val userLocationFlow: StateFlow<UserLocationState?> = _userLocationFlow.asStateFlow()

    private val isAppInForeground = MutableStateFlow(true)

    @Volatile
    private var cameraViewport = CameraViewport()

    @Volatile
    private var lastBuiltViewport: CameraViewport? = null

    @Volatile
    private var viewedRouteStop: BusStop? = null

    private var nextCameraCommandId: Long = 1L

    private val _busesGeoJsonFlow = MutableStateFlow(EMPTY_FEATURE_COLLECTION_JSON)
    val busesGeoJsonFlow: StateFlow<String> = _busesGeoJsonFlow.asStateFlow()

    private val _highlightedBusesGeoJsonFlow = MutableStateFlow(EMPTY_FEATURE_COLLECTION_JSON)
    val highlightedBusesGeoJsonFlow: StateFlow<String> = _highlightedBusesGeoJsonFlow.asStateFlow()

    private val _routeLineGeoJsonFlow = MutableStateFlow(EMPTY_FEATURE_COLLECTION_JSON)
    val routeLineGeoJsonFlow: StateFlow<String> = _routeLineGeoJsonFlow.asStateFlow()

    private val _oppositeRouteLineGeoJsonFlow = MutableStateFlow(EMPTY_FEATURE_COLLECTION_JSON)
    val oppositeRouteLineGeoJsonFlow: StateFlow<String> =
        _oppositeRouteLineGeoJsonFlow.asStateFlow()

    private val _pinnedRoutesLineGeoJsonFlow = MutableStateFlow(EMPTY_FEATURE_COLLECTION_JSON)
    val pinnedRoutesLineGeoJsonFlow: StateFlow<String> = _pinnedRoutesLineGeoJsonFlow.asStateFlow()

    private val _stopsGeoJsonFlow = MutableStateFlow(EMPTY_FEATURE_COLLECTION_JSON)
    val stopsGeoJsonFlow: StateFlow<String> = _stopsGeoJsonFlow.asStateFlow()

    private val _oppositeStopsGeoJsonFlow = MutableStateFlow(EMPTY_FEATURE_COLLECTION_JSON)
    val oppositeStopsGeoJsonFlow: StateFlow<String> = _oppositeStopsGeoJsonFlow.asStateFlow()

    private val _youBikeGeoJsonFlow = MutableStateFlow(EMPTY_FEATURE_COLLECTION_JSON)
    val youBikeGeoJsonFlow: StateFlow<String> = _youBikeGeoJsonFlow.asStateFlow()

    private val _youBikeStationsByNo = MutableStateFlow<Map<String, YouBikeStation>>(emptyMap())

    private val viewportFilterSignals = MutableStateFlow(0L)

    @Volatile
    private var lastSentPaddedBBox: BBox? = null

    @Volatile
    private var lastSentFilterZoom: Double? = null

    private var systemDarkMode: Boolean? = null
    private var selectionLoadJob: Job? = null
    private var tileUpdateJob: Job? = null
    private var searchComputeJob: Job? = null

    init {
        prepareOfflineMapStyle()
        loadMetroDataset()
        observeSettingsAndLiveStream()
        observeLiveStreamEvents()
        observeGeoJsonRebuildRequests()
        observeRouteLineGeoJson()
        observeOppositeRouteGeoJson()
        observePinnedRoutesLineGeoJson()
        observeStopsGeoJson()
        observeYouBikeGeoJson()
        loadInitialRouteCatalog()
        restorePersistedPinnedLineOverlays()
    }

    private fun loadMetroDataset() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                MetroRepository.loadMetroBundle(appContext)
            }.onSuccess { bundle ->
                _metroBundleFlow.value = bundle
            }
        }
    }

    private fun restorePersistedPinnedLineOverlays() {
        val persistedKeys = settingsRepository.getPinnedLineKeys()
        if (persistedKeys.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.ensureRoutesLoaded() }
            val allRoutes = repository.getCachedRoutes()
            for (lineKey in persistedKeys) {
                if (!_uiState.value.pinnedLineKeys.contains(lineKey)) continue
                if (_uiState.value.pinnedRoutesOverlays.containsKey(lineKey)) continue
                val sampleBus = _uiState.value.buses.firstOrNull { it.lineKey == lineKey }
                val mainRouteId = sampleBus?.mainRouteId
                    ?: lineKey.toIntOrNull()
                    ?: allRoutes.firstOrNull { it.id.toString() == lineKey || it.nameZh == lineKey }?.id
                val overlay = resolveRouteOverlayForLineKey(
                    lineKey = lineKey,
                    mainRouteId = mainRouteId,
                    goBack = "0",
                    sampleBus = sampleBus,
                )
                if (overlay != null) {
                    _uiState.update { current ->
                        if (current.pinnedLineKeys.contains(lineKey)) {
                            current.copy(
                                pinnedRoutesOverlays = current.pinnedRoutesOverlays + (lineKey to overlay),
                            )
                        } else {
                            current
                        }
                    }
                }
            }
        }
    }

    fun consumeCameraCommand(requestId: Long) {
        _uiState.update { state ->
            if (state.cameraCommand?.requestId == requestId) {
                state.copy(cameraCommand = null)
            } else {
                state
            }
        }
    }

    fun onViewedRouteStopChanged(stop: BusStop?) {
        viewedRouteStop = stop
    }

    private fun pushCurrentSelectionToBackStack() {
        val current = _uiState.value
        val sel = current.selection
        if (sel is MapSelectionState.None) return
        val top = selectionBackStack.lastOrNull()
        val entry = SelectionHistoryEntry(
            selection = sel,
            selectedStopId = current.selectedStopId,
            isFilteringSelectedLineOnly = current.isFilteringSelectedLineOnly,
            followingBusId = current.followingBusId,
        )
        if (top != entry) {
            selectionBackStack.addLast(entry)
            while (selectionBackStack.size > 16) {
                selectionBackStack.removeFirst()
            }
        }
    }

    fun navigateBack(): Boolean {
        val current = _uiState.value
        if (current.isSettingsOpen) {
            closeSettings()
            return true
        }
        if (current.isSearchOpen) {
            closeSearch()
            return true
        }
        val previous = selectionBackStack.removeLastOrNull()
        if (previous != null) {
            restoreSelectionHistoryEntry(previous)
            return true
        }
        if (current.selection != MapSelectionState.None) {
            clearSelectedBus(recordHistory = false)
            return true
        }
        return false
    }

    private fun restoreSelectionHistoryEntry(entry: SelectionHistoryEntry) {
        selectionLoadJob?.cancel()
        val restoredFollowId = entry.followingBusId
        if (restoredFollowId != null) {
            val targetBus = _uiState.value.busesById[restoredFollowId]
            if (targetBus != null) {
                poseInterpolator.updateFollowedBusPoseImmediate(targetBus)
            } else {
                poseInterpolator.clearFollowedBusPose()
            }
        } else {
            poseInterpolator.clearFollowedBusPose()
        }

        _uiState.update { state ->
            val activeLineKey = when (val sel = entry.selection) {
                is MapSelectionState.BusSelected -> sel.bus.lineKey
                is MapSelectionState.RouteStopsOpen ->
                    sel.routeOverlay?.bus?.lineKey ?: sel.pendingBus?.lineKey

                else -> null
            }
            val sameLineCount = if (activeLineKey != null) {
                state.buses.count { it.lineKey == activeLineKey }
            } else {
                0
            }
            state.copy(
                selection = entry.selection,
                hasSelectionBackStack = selectionBackStack.isNotEmpty(),
                selectedStopId = entry.selectedStopId,
                isFilteringSelectedLineOnly = entry.isFilteringSelectedLineOnly &&
                        (activeLineKey != null || entry.selection is MapSelectionState.StopSelected),
                sameLineBusCount = sameLineCount,
                selectedRouteEtas = emptyMap(),
                followingBusId = restoredFollowId,
                isRouteLoading = false,
            )
        }
        requestBusesGeoJsonRebuild()
    }

    fun setAppInForeground(inForeground: Boolean) {
        if (isAppInForeground.value == inForeground) return
        isAppInForeground.value = inForeground
        if (!inForeground) {
            poseInterpolator.cancelAnimation()
        }
    }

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
        if (ViewportFilterHelper.needsFilterUpdateForViewport(
                viewport = nextViewport,
                lastSentPaddedBBox = lastSentPaddedBBox,
                lastSentZoom = lastSentFilterZoom,
            )
        ) {
            viewportFilterSignals.update { it + 1L }
        }
    }

    private fun cameraCenterCoordinates(): Pair<Double, Double> {
        val vp = cameraViewport
        return ((vp.minLat + vp.maxLat) * 0.5) to ((vp.minLon + vp.maxLon) * 0.5)
    }

    private fun findNearestStopId(
        stops: List<BusStop>,
        targetLat: Double,
        targetLon: Double,
    ): Int? {
        if (stops.isEmpty()) return null
        val cosLat = cos(Math.toRadians(targetLat))
        var bestStopId: Int? = null
        var bestDistSq = Double.MAX_VALUE
        for (i in stops.indices) {
            val stop = stops[i]
            val dLat = stop.latitude - targetLat
            val dLon = (stop.longitude - targetLon) * cosLat
            val distSq = dLat * dLat + dLon * dLon
            if (distSq < bestDistSq) {
                bestDistSq = distSq
                bestStopId = stop.id
            }
        }
        return bestStopId
    }

    private fun withInitialScrollStop(
        overlay: SelectedBusRouteOverlay?,
        referenceLat: Double,
        referenceLon: Double,
    ): SelectedBusRouteOverlay? {
        if (overlay == null) return null
        val nearestId = findNearestStopId(overlay.stops, referenceLat, referenceLon)
        return overlay.copy(initialScrollStopId = nearestId)
    }

    private fun loadInitialRouteCatalog() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                repository.ensureStaticBundleLoaded()
            }.onSuccess {
                val routes = repository.getCachedRoutes()
                val stops = repository.getCachedStops()
                val enriched = liveAccumulator.enrichBusesWithStaticRoutes(
                    routesById = repository.getCachedRoutesById(),
                    routesByPathAttr = repository.getCachedRoutesByPathAttr(),
                )
                _uiState.update { state ->
                    if (enriched != null) {
                        state.copy(
                            allRoutes = routes,
                            allStops = stops,
                            buses = enriched.buses,
                            busesById = enriched.busesById,
                        )
                    } else {
                        state.copy(allRoutes = routes, allStops = stops)
                    }
                }
                if (enriched != null) {
                    requestBusesGeoJsonRebuild()
                }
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
                val selectedLineKey = state.activeLineKey
                val activeStopLineKeys = state.activeStopLineKeys
                val activeStopLineDirections = state.activeStopLineDirections
                val hasActiveOrPinned = !selectedLineKey.isNullOrBlank() ||
                        state.selectedBus != null ||
                        state.pinnedBusIds.isNotEmpty() ||
                        state.pinnedLineKeys.isNotEmpty() ||
                        activeStopLineKeys.isNotEmpty()

                if (!state.isBusEnabled && !hasActiveOrPinned) {
                    lastBuiltViewport = null
                    _busesGeoJsonFlow.value = EMPTY_FEATURE_COLLECTION_JSON
                    _highlightedBusesGeoJsonFlow.value = EMPTY_FEATURE_COLLECTION_JSON
                    return@collect
                }
                val activeViewport = cameraViewport
                val (otherJson, highlightedJson) = GeoJsonSerializer.buildSplitBusesGeoJsonFromSnapshot(
                    buses = state.buses,
                    tracks = poseInterpolator.poseTracks,
                    selectedBusId = state.selectedBus?.busId,
                    followingBusId = state.followingBusId,
                    selectedLineKey = selectedLineKey,
                    activeGoBack = state.activeGoBack,
                    pinnedBusIds = state.pinnedBusIds,
                    pinnedLineKeys = state.pinnedLineKeys,
                    activeStopLineKeys = activeStopLineKeys,
                    activeStopLineDirections = activeStopLineDirections,
                    onlySelectedLine = state.isFilteringSelectedLineOnly &&
                            (!selectedLineKey.isNullOrBlank() || activeStopLineKeys.isNotEmpty()),
                    includeOtherBuses = state.isBusEnabled,
                    viewport = activeViewport,
                )
                lastBuiltViewport = activeViewport
                _busesGeoJsonFlow.value = otherJson
                _highlightedBusesGeoJsonFlow.value = highlightedJson
            }
        }
    }

    private data class PrimaryRouteRenderKey(
        val routeLines: List<List<Point>>,
        val lineKey: String?,
        val goBack: String?,
        val stopServingLines: List<TaggedRoutePolyline>,
    )

    private data class OppositeRouteRenderKey(
        val oppositeRouteLines: List<List<Point>>,
        val lineKey: String?,
        val goBack: String?,
        val oppositeStops: List<BusStop>,
        val stopOppositeLines: List<TaggedRoutePolyline>,
    )

    private fun observeRouteLineGeoJson() {
        viewModelScope.launch(Dispatchers.Default) {
            _uiState
                .map { state ->
                    val route = state.selectedRoute
                    if (route != null) {
                        PrimaryRouteRenderKey(
                            routeLines = route.routeLines,
                            lineKey = route.bus.lineKey,
                            goBack = route.bus.goBack,
                            stopServingLines = emptyList(),
                        )
                    } else {
                        val rawServing = state.activeStopCluster?.servingRouteLines.orEmpty()
                        val filteredServing = if (state.stopPassingFilter.isNullOrBlank()) {
                            rawServing
                        } else {
                            val allowedDirs = state.activeStopLineDirections
                            rawServing.filter { (it.lineKey to it.goBack) in allowedDirs }
                        }
                        PrimaryRouteRenderKey(
                            routeLines = emptyList(),
                            lineKey = null,
                            goBack = null,
                            stopServingLines = filteredServing,
                        )
                    }
                }
                .distinctUntilChanged()
                .collectLatest { key ->
                    _routeLineGeoJsonFlow.value = if (key.routeLines.isNotEmpty()) {
                        GeoJsonSerializer.buildRouteLineGeoJsonString(
                            lines = key.routeLines,
                            lineKey = key.lineKey,
                            goBack = key.goBack,
                        )
                    } else if (key.stopServingLines.isNotEmpty()) {
                        GeoJsonSerializer.buildTaggedRouteLinesGeoJsonString(key.stopServingLines)
                    } else {
                        EMPTY_FEATURE_COLLECTION_JSON
                    }
                }
        }
    }

    private fun observeOppositeRouteGeoJson() {
        viewModelScope.launch(Dispatchers.Default) {
            _uiState
                .map { state ->
                    val route = state.selectedRoute
                    if (route != null) {
                        val oppGoBack = if (route.bus.goBack == "1") "0" else "1"
                        OppositeRouteRenderKey(
                            oppositeRouteLines = route.oppositeRouteLines,
                            lineKey = route.bus.lineKey,
                            goBack = oppGoBack,
                            oppositeStops = route.oppositeStops,
                            stopOppositeLines = emptyList(),
                        )
                    } else {
                        val rawOpp = state.activeStopCluster?.oppositeRouteLines.orEmpty()
                        val filteredOpp = if (state.stopPassingFilter.isNullOrBlank()) {
                            rawOpp
                        } else {
                            val allowedKeys = state.activeStopLineKeys
                            rawOpp.filter { it.lineKey in allowedKeys }
                        }
                        OppositeRouteRenderKey(
                            oppositeRouteLines = emptyList(),
                            lineKey = null,
                            goBack = null,
                            oppositeStops = emptyList(),
                            stopOppositeLines = filteredOpp,
                        )
                    }
                }
                .distinctUntilChanged()
                .collectLatest { key ->
                    _oppositeRouteLineGeoJsonFlow.value = if (key.oppositeRouteLines.isNotEmpty()) {
                        GeoJsonSerializer.buildRouteLineGeoJsonString(
                            lines = key.oppositeRouteLines,
                            lineKey = key.lineKey,
                            goBack = key.goBack,
                        )
                    } else if (key.stopOppositeLines.isNotEmpty()) {
                        GeoJsonSerializer.buildTaggedRouteLinesGeoJsonString(key.stopOppositeLines)
                    } else {
                        EMPTY_FEATURE_COLLECTION_JSON
                    }
                    _oppositeStopsGeoJsonFlow.value =
                        GeoJsonSerializer.buildOppositeStopsGeoJsonString(key.oppositeStops)
                }
        }
    }

    private fun observePinnedRoutesLineGeoJson() {
        viewModelScope.launch(Dispatchers.Default) {
            _uiState
                .map { state ->
                    val activeKey = state.activeLineKey
                    val stopLineKeys = state.activeStopLineKeys
                    val map = HashMap<String, List<List<Point>>>()
                    for ((lineKey, overlay) in state.pinnedRoutesOverlays) {
                        if (lineKey == activeKey || stopLineKeys.contains(lineKey)) continue
                        val combined = overlay.routeLines + overlay.oppositeRouteLines
                        if (combined.isNotEmpty()) {
                            map[lineKey] = combined
                        }
                    }
                    map
                }
                .distinctUntilChanged()
                .collectLatest { routesByLineKey ->
                    _pinnedRoutesLineGeoJsonFlow.value =
                        GeoJsonSerializer.buildMultiRoutesLineGeoJsonString(routesByLineKey)
                }
        }
    }

    private fun observeStopsGeoJson() {
        viewModelScope.launch(Dispatchers.Default) {
            _uiState
                .map { state ->
                    StopsRenderKey(
                        stops = state.selectedRoute?.stops.orEmpty(),
                        etas = state.selectedRouteEtas,
                        selectedStopId = state.selectedStopId,
                        selectedStopGroup = state.selectedStopGroup,
                    )
                }
                .distinctUntilChanged()
                .collectLatest { key ->
                    val stopGroup = key.selectedStopGroup
                    _stopsGeoJsonFlow.value = if (stopGroup != null) {
                        GeoJsonSerializer.buildStopClustersGeoJsonString(stopGroup)
                    } else {
                        GeoJsonSerializer.buildStopsGeoJsonString(
                            stops = key.stops,
                            etas = key.etas,
                            selectedStopId = key.selectedStopId,
                            shortEtaLabelProvider = { eta -> eta.shortMapLabel(appContext) },
                        )
                    }
                }
        }
    }

    private data class StopsRenderKey(
        val stops: List<BusStop>,
        val etas: Map<Int, StopEtaInfo>,
        val selectedStopId: Int?,
        val selectedStopGroup: SelectedStopGroupOverlay?,
    )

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
                        _youBikeGeoJsonFlow.value = GeoJsonSerializer.buildYouBikeGeoJsonString(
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

    fun updateSystemDarkMode(isSystemDark: Boolean) {
        if (systemDarkMode == isSystemDark) return
        systemDarkMode = isSystemDark
        val effectiveDark = resolveEffectiveDarkTheme(_uiState.value.themeMode, isSystemDark)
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
                    ?: resolveEffectiveDarkTheme(settings.themeMode, systemDarkMode ?: false)
                val (styleJson, bundleStatus) = OfflineTileHelper.prepare3dStyleJson(
                    context = appContext,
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
                    it.copy(
                        errorMessage = appContext.getString(
                            R.string.error_offline_map_load_failed,
                            err.localizedMessage
                                ?: appContext.getString(R.string.error_network_generic),
                        ),
                    )
                }
            }
        }
    }

    private data class StructuralSubscribeKey(
        val enableBuses: Boolean,
        val enableYouBike: Boolean,
        val includeAllBuses: Boolean,
        val pinnedRouteIds: List<Int>,
        val pinnedBusIds: List<String>,
        val watchStopIds: List<Int>,
        val watchEtaRouteId: Int,
    )

    @OptIn(FlowPreview::class)
    private fun observeSettingsAndLiveStream() {
        viewModelScope.launch {
            settingsRepository.settings.collect { settings ->
                val effectiveDark =
                    resolveEffectiveDarkTheme(settings.themeMode, systemDarkMode ?: false)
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
                        isMetroEnabled = settings.isMetroEnabled,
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

        // Control WebSocket connection lifecycle strictly based on foreground + active features
        viewModelScope.launch {
            combine(
                _uiState.map { state ->
                    val hasSelectedOrPinned = state.activeLineKey != null ||
                        state.selectedBus != null ||
                        state.pinnedBusIds.isNotEmpty() ||
                        state.pinnedLineKeys.isNotEmpty() ||
                        state.activeStopLineKeys.isNotEmpty() ||
                        state.selectedRoute != null ||
                        state.selectedStopGroup != null
                    Pair(state.isBusEnabled || hasSelectedOrPinned, state.isYouBikeEnabled)
                }.distinctUntilChanged(),
                isAppInForeground,
            ) { (wantsBuses, wantsYouBike), inForeground ->
                Triple(wantsBuses, wantsYouBike, inForeground)
            }.collect { (wantsBuses, wantsYouBike, inForeground) ->
                if (!wantsBuses) {
                    poseInterpolator.cancelAnimation()
                    lastBuiltViewport = null
                    _busesGeoJsonFlow.value = EMPTY_FEATURE_COLLECTION_JSON
                    _highlightedBusesGeoJsonFlow.value = EMPTY_FEATURE_COLLECTION_JSON
                }
                val shouldConnect = inForeground && (wantsBuses || wantsYouBike)
                if (!shouldConnect) {
                    poseInterpolator.cancelAnimation()
                }
                liveStreamClient.setActive(shouldConnect)
            }
        }

        // Build & push SubscribeFilter on structural changes (immediate) or viewport pans/zooms (250ms debounce)
        val structuralFlow = _uiState.map { state ->
            val pinnedRouteIds = LinkedHashSet<Int>()
            for (lineKey in state.pinnedLineKeys) {
                lineKey.toIntOrNull()?.let { pinnedRouteIds.add(it) }
            }
            state.activeLineKey?.toIntOrNull()?.let { pinnedRouteIds.add(it) }
            state.selectedRoute?.bus?.mainRouteId?.let { pinnedRouteIds.add(it) }
            state.selectedBus?.mainRouteId?.let { pinnedRouteIds.add(it) }
            for (lineKey in state.activeStopLineKeys) {
                lineKey.toIntOrNull()?.let { pinnedRouteIds.add(it) }
            }

            val pinnedBusIds = LinkedHashSet<String>()
            pinnedBusIds.addAll(state.pinnedBusIds)
            state.selectedBus?.takeIf { !it.isInactiveRoutePlaceholder }?.busId?.let {
                pinnedBusIds.add(it)
            }
            state.followingBusId?.let { pinnedBusIds.add(it) }

            val watchStopIds = ArrayList<Int>()
            var watchEtaRouteId = 0
            val route = state.selectedRoute
            val stopGroup = state.selectedStopGroup
            if (route != null) {
                for (st in route.stops) watchStopIds.add(st.id)
                watchEtaRouteId = route.bus.mainRouteId ?: 0
            } else if (stopGroup != null) {
                val uniqueIds = LinkedHashSet<Int>()
                for (cluster in stopGroup.clusters) {
                    uniqueIds.addAll(cluster.stopIds)
                }
                watchStopIds.addAll(uniqueIds)
            }

            val filteringOnly = state.isFilteringSelectedLineOnly &&
                (!state.activeLineKey.isNullOrBlank() || state.activeStopLineKeys.isNotEmpty())

            StructuralSubscribeKey(
                enableBuses = state.isBusEnabled || pinnedRouteIds.isNotEmpty() || pinnedBusIds.isNotEmpty(),
                enableYouBike = state.isYouBikeEnabled,
                includeAllBuses = state.isBusEnabled && !filteringOnly,
                pinnedRouteIds = pinnedRouteIds.sorted(),
                pinnedBusIds = pinnedBusIds.sorted(),
                watchStopIds = watchStopIds.distinct().sorted(),
                watchEtaRouteId = watchEtaRouteId,
            )
        }.distinctUntilChanged()

        viewModelScope.launch(Dispatchers.Default) {
            combine(
                structuralFlow,
                viewportFilterSignals.debounce(250L),
            ) { structural, _ ->
                structural
            }.collect { structural ->
                val vp = cameraViewport
                val paddedBBox = ViewportFilterHelper.computePaddedBBox(vp)
                lastSentPaddedBBox = paddedBBox
                lastSentFilterZoom = vp.zoom

                val filter = SubscribeFilter(
                    bbox = paddedBBox,
                    zoom_level = vp.zoom.toFloat(),
                    pinned_route_ids = structural.pinnedRouteIds,
                    pinned_bus_ids = structural.pinnedBusIds,
                    watch_stop_ids = structural.watchStopIds,
                    enable_buses = structural.enableBuses,
                    enable_youbike = structural.enableYouBike,
                    last_revision = liveAccumulator.lastRevision,
                    include_all_buses = structural.includeAllBuses,
                    watch_eta_route_id = structural.watchEtaRouteId,
                )
                liveStreamClient.updateFilter(filter)
            }
        }
    }

    private fun observeLiveStreamEvents() {
        viewModelScope.launch(Dispatchers.Default) {
            liveStreamClient.events.collect { event ->
                when (event) {
                    is LiveStreamEvent.Connected -> {
                        _uiState.update { it.copy(errorMessage = null) }
                    }

                    is LiveStreamEvent.Disconnected -> Unit

                    is LiveStreamEvent.Error -> {
                        _uiState.update { state ->
                            if (state.isLoading || state.isRefreshing) {
                                state.copy(
                                    isLoading = false,
                                    isRefreshing = false,
                                    errorMessage = appContext.getString(
                                        R.string.error_bus_update_failed,
                                        event.message,
                                    ),
                                )
                            } else {
                                state
                            }
                        }
                    }

                    is LiveStreamEvent.MessageReceived -> {
                        val applied = liveAccumulator.apply(
                            message = event.message,
                            routesById = repository.getCachedRoutesById(),
                            routesByPathAttr = repository.getCachedRoutesByPathAttr(),
                        ) ?: return@collect
                        applyLiveStateToUi(applied)
                    }
                }
            }
        }
    }

    private fun applyLiveStateToUi(applied: AppliedLiveState) {
        if (applied.youBikeChanged) {
            _youBikeStationsByNo.value = applied.youBikeByNo
        }
        val allRoutes = repository.getCachedRoutes()

        _uiState.update { state ->
            val updatedSelection = when (val sel = state.selection) {
                is MapSelectionState.BusSelected -> {
                    val refreshedBus = applied.busesById[sel.bus.busId] ?: sel.bus
                    sel.copy(bus = refreshedBus)
                }

                is MapSelectionState.YouBikeSelected -> {
                    if (applied.youBikeChanged) {
                        val refreshed = applied.youBikeByNo[sel.station.stationNo]
                        if (refreshed != null) MapSelectionState.YouBikeSelected(refreshed) else sel
                    } else {
                        sel
                    }
                }

                else -> sel
            }

            val activeLineKey = when (updatedSelection) {
                is MapSelectionState.BusSelected -> updatedSelection.bus.lineKey
                is MapSelectionState.RouteStopsOpen ->
                    updatedSelection.routeOverlay?.bus?.lineKey
                        ?: updatedSelection.pendingBus?.lineKey
                else -> null
            }
            val sameLineCount = if (activeLineKey != null) {
                var count = 0
                for (i in applied.buses.indices) {
                    if (applied.buses[i].lineKey == activeLineKey) count++
                }
                count
            } else {
                0
            }

            val hasEtaTarget = state.selectedRoute != null || state.selectedStopGroup != null
            val updatedEtas = if (hasEtaTarget && applied.estimatesChanged) {
                applied.estimatesByStopId
            } else {
                state.selectedRouteEtas
            }

            val displayCount = if (applied.totalActiveBuses > 0) {
                applied.totalActiveBuses
            } else {
                applied.buses.size
            }
            val updatedTimeText = if (applied.busUpdateTime.isNotBlank()) {
                appContext.getString(
                    R.string.status_last_updated_buses,
                    applied.busUpdateTime,
                    displayCount,
                )
            } else {
                state.lastUpdatedText
            }

            state.copy(
                isLoading = false,
                isRefreshing = false,
                buses = applied.buses,
                busesById = applied.busesById,
                allRoutes = if (allRoutes.isNotEmpty()) allRoutes else state.allRoutes,
                selection = updatedSelection,
                sameLineBusCount = sameLineCount,
                selectedRouteEtas = updatedEtas,
                youBikeStations = if (applied.youBikeChanged) applied.youBikeStations else state.youBikeStations,
                youBikeStationCount = if (applied.youBikeChanged) applied.youBikeStations.size else state.youBikeStationCount,
                lastUpdatedText = updatedTimeText,
                errorMessage = null,
            )
        }

        if (_uiState.value.isSearchOpen && applied.busesChanged) {
            recomputeSearchResults()
        }

        if (applied.busesChanged) {
            val currentSnap = _uiState.value
            poseInterpolator.animateBusPosesToNewSnapshot(
                newBuses = applied.buses,
                selectedBusId = currentSnap.selectedBus?.busId,
                followingBusIdProvider = { _uiState.value.followingBusId },
                pinnedBusIds = currentSnap.pinnedBusIds,
                pinnedLineKeys = currentSnap.pinnedLineKeys,
                activeLineKey = currentSnap.activeLineKey,
                activeStopLineKeys = currentSnap.activeStopLineKeys,
                isBusEnabledProvider = { _uiState.value.isBusEnabled },
                isAppInForegroundProvider = { isAppInForeground.value },
                cameraViewportProvider = { cameraViewport },
            )
        }
    }

    fun refreshNow() {
        _uiState.update { it.copy(isRefreshing = true) }
        liveStreamClient.requestForceRefresh()
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.ensureStaticBundleLoaded() }
            delay(1_200L)
            _uiState.update { it.copy(isRefreshing = false) }
        }
    }

    // ---- Search Overlay Actions ----

    fun openSearch() {
        _uiState.update {
            it.copy(
                isSearchOpen = true,
                isPickingPassingStopFilter = false,
            )
        }
        recomputeSearchResults()
    }

    fun openPassingStopFilterSearch() {
        val currentStopSel = _uiState.value.selection as? MapSelectionState.StopSelected ?: return
        _uiState.update {
            it.copy(
                isSearchOpen = true,
                isPickingPassingStopFilter = true,
                searchFilterTab = SearchFilterTab.STOPS,
                searchQuery = currentStopSel.passingStopFilter.orEmpty(),
            )
        }
        recomputeSearchResults()
    }

    fun closeSearch() {
        _uiState.update {
            it.copy(
                isSearchOpen = false,
                isPickingPassingStopFilter = false,
            )
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        recomputeSearchResults()
    }

    fun selectSearchFilterTab(tab: SearchFilterTab) {
        if (_uiState.value.isPickingPassingStopFilter) return
        if (_uiState.value.searchFilterTab == tab) return
        _uiState.update { it.copy(searchFilterTab = tab) }
        recomputeSearchResults()
    }

    private fun recomputeSearchResults() {
        searchComputeJob?.cancel()
        val snapshotState = _uiState.value
        val query = snapshotState.searchQuery
        val isPickingPassingStop = snapshotState.isPickingPassingStopFilter
        val stopGroup = snapshotState.selectedStopGroup
        val tab = if (isPickingPassingStop) SearchFilterTab.STOPS else snapshotState.searchFilterTab
        val buses = snapshotState.buses
        val allRoutes = snapshotState.allRoutes
        val allStops = snapshotState.allStops
        val pinnedIds = snapshotState.pinnedBusIds
        val pinnedLines = snapshotState.pinnedLineKeys

        searchComputeJob = viewModelScope.launch(Dispatchers.Default) {
            val resolvedStops = if (allStops.isNotEmpty()) {
                allStops
            } else {
                val cached = repository.getCachedStops()
                if (cached.isNotEmpty()) {
                    _uiState.update { it.copy(allStops = cached) }
                    cached
                } else {
                    val loaded =
                        runCatching { repository.ensureStopsCatalogLoaded() }.getOrDefault(emptyList())
                    if (loaded.isNotEmpty()) {
                        _uiState.update { it.copy(allStops = loaded) }
                    }
                    loaded
                }
            }
            val effectiveStops =
                if (isPickingPassingStop && stopGroup != null && stopGroup.clusters.isNotEmpty()) {
                    buildPassingStopSearchResultsForGroup(stopGroup, resolvedStops)
                } else {
                    resolvedStops
                }
            val computed = BusSearchEngine.search(
                query = query,
                tab = tab,
                liveBuses = if (isPickingPassingStop) emptyList() else buses,
                allRoutes = if (isPickingPassingStop) emptyList() else allRoutes,
                allStops = effectiveStops,
                pinnedBusIds = pinnedIds,
                pinnedLineKeys = pinnedLines,
                maxStops = if (isPickingPassingStop) 120 else 40,
            )
            _uiState.update { it.copy(searchResults = computed) }

            // Also search city-wide live license plates on backend when query is non-blank
            if (!isPickingPassingStop && query.isNotBlank() &&
                (tab == SearchFilterTab.ALL || tab == SearchFilterTab.PLATES ||
                    (computed.lines.isEmpty() && computed.stops.isEmpty()))
            ) {
                delay(180L)
                val remoteBuses = runCatching {
                    repository.searchRemoteBusesByPlate(query)
                }.getOrDefault(emptyList())
                if (remoteBuses.isNotEmpty()) {
                    val mergedById = LinkedHashMap<String, BusInfo>(buses.size + remoteBuses.size)
                    for (b in buses) mergedById[b.busId] = b
                    for (b in remoteBuses) mergedById.putIfAbsent(b.busId, b)
                    val mergedComputed = BusSearchEngine.search(
                        query = query,
                        tab = tab,
                        liveBuses = ArrayList(mergedById.values),
                        allRoutes = allRoutes,
                        allStops = effectiveStops,
                        pinnedBusIds = pinnedIds,
                        pinnedLineKeys = pinnedLines,
                        maxStops = 40,
                    )
                    _uiState.update { it.copy(searchResults = mergedComputed) }
                }
            }
        }
    }

    private fun buildPassingStopSearchResultsForGroup(
        stopGroup: SelectedStopGroupOverlay,
        catalogStops: List<BusStopSearchResult>,
    ): List<BusStopSearchResult> {
        val catalogByName = HashMap<String, BusStopSearchResult>(catalogStops.size * 4 / 3 + 1)
        for (i in catalogStops.indices) {
            val st = catalogStops[i]
            catalogByName[st.stopNameZh] = st
        }

        val routeNamesByStop = HashMap<String, LinkedHashSet<String>>()
        val candidates = stopGroup.mergedPassingStopCandidatesForActiveCluster()
        val activeCluster = stopGroup.activeCluster
        val orderedClusters = if (activeCluster != null) {
            listOf(activeCluster) + stopGroup.clusters.filter { it.code != activeCluster.code }
        } else {
            stopGroup.clusters
        }

        for (cluster in orderedClusters) {
            for (route in cluster.routes) {
                for (stopName in route.passingStopNames) {
                    if (stopName == stopGroup.stopNameZh) continue
                    routeNamesByStop.getOrPut(stopName) { LinkedHashSet() }.add(route.routeName)
                }
            }
        }

        val results = ArrayList<BusStopSearchResult>(candidates.size)
        for (i in candidates.indices) {
            val cand = candidates[i]
            if (cand.stopNameZh == stopGroup.stopNameZh) continue
            val catalogEntry = catalogByName[cand.stopNameZh]
            val routeNames = routeNamesByStop[cand.stopNameZh]?.toList().orEmpty()
            results.add(
                BusStopSearchResult(
                    stopNameZh = cand.stopNameZh,
                    stopNameEn = catalogEntry?.stopNameEn.orEmpty(),
                    representativeStopId = catalogEntry?.representativeStopId ?: 0,
                    longitude = catalogEntry?.longitude ?: (activeCluster?.longitude ?: 0.0),
                    latitude = catalogEntry?.latitude ?: (activeCluster?.latitude ?: 0.0),
                    routeCount = routeNames.size.coerceAtLeast(cand.routeCount),
                    sampleRouteNames = routeNames.take(5),
                    address = catalogEntry?.address.orEmpty(),
                ),
            )
        }
        return results
    }

    fun selectStopFromSearch(stop: BusStopSearchResult) {
        if (_uiState.value.isPickingPassingStopFilter) {
            _uiState.update {
                it.copy(
                    isSearchOpen = false,
                    isPickingPassingStopFilter = false,
                    searchQuery = "",
                )
            }
            updateStopPassingFilter(stop.stopNameZh)
            return
        }
        _uiState.update {
            it.copy(
                isSearchOpen = false,
                isPickingPassingStopFilter = false,
                isFollowingUser = false,
                followingBusId = null,
            )
        }
        openStopInfoCard(
            stopId = stop.representativeStopId,
            fallbackNameZh = stop.stopNameZh,
            moveCameraToLatLon = stop.latitude to stop.longitude,
        )
    }

    fun selectLicensePlateFromSearch(busId: String) {
        _uiState.update {
            it.copy(
                isSearchOpen = false,
                isFollowingUser = false,
                followingBusId = busId,
            )
        }
        selectBusById(busId = busId, moveCamera = true)
    }

    fun selectPinnedBusFromTopBar(busId: String) {
        selectBusById(busId = busId, moveCamera = true)
    }

    fun selectBusLineFromSearch(
        line: BusLineSearchResult,
        preferredGoBack: String? = null,
    ) {
        val state = _uiState.value
        val userLoc = _userLocationFlow.value ?: state.userLocation
        val (refLat, refLon) = if (userLoc != null) {
            userLoc.latitude to userLoc.longitude
        } else {
            cameraCenterCoordinates()
        }
        selectBusLineByKey(
            lineKey = line.lineKey,
            mainRouteIdHint = line.mainRouteId,
            preferredGoBack = preferredGoBack,
            scrollRefLat = refLat,
            scrollRefLon = refLon,
            shouldFitCamera = true,
        )
    }

    fun selectPinnedLineFromTopBar(lineKey: String) {
        val state = _uiState.value
        val userLoc = _userLocationFlow.value ?: state.userLocation
        val (refLat, refLon) = if (userLoc != null) {
            userLoc.latitude to userLoc.longitude
        } else {
            cameraCenterCoordinates()
        }
        selectBusLineByKey(
            lineKey = lineKey,
            mainRouteIdHint = lineKey.toIntOrNull(),
            preferredGoBack = null,
            scrollRefLat = refLat,
            scrollRefLon = refLon,
            shouldFitCamera = true,
        )
    }

    fun selectPinnedLine(lineKey: String) {
        val (centerLat, centerLon) = cameraCenterCoordinates()
        selectBusLineByKey(
            lineKey = lineKey,
            mainRouteIdHint = lineKey.toIntOrNull(),
            preferredGoBack = null,
            scrollRefLat = centerLat,
            scrollRefLon = centerLon,
            shouldFitCamera = false,
        )
    }

    fun onMapRouteLineClicked(
        lineKey: String?,
        goBack: String?,
        stopId: Int?,
        isOppositeLayer: Boolean,
    ) {
        val state = _uiState.value
        if (state.selection is MapSelectionState.StopSelected) {
            if (lineKey.isNullOrBlank()) return
            val activeCluster = state.activeStopCluster
            val (refLat, refLon) = if (activeCluster != null) {
                activeCluster.latitude to activeCluster.longitude
            } else {
                cameraCenterCoordinates()
            }
            val matchedServingEntry = activeCluster?.routes?.firstOrNull { entry ->
                entry.lineKey == lineKey && (goBack == null || entry.goBack == goBack)
            } ?: activeCluster?.routes?.firstOrNull { entry ->
                entry.lineKey == lineKey
            }
            selectBusLineByKey(
                lineKey = lineKey,
                mainRouteIdHint = matchedServingEntry?.mainRouteId ?: lineKey.toIntOrNull(),
                preferredGoBack = goBack ?: matchedServingEntry?.goBack,
                scrollRefLat = refLat,
                scrollRefLon = refLon,
                shouldFitCamera = false,
                initialSelectedStopId = if (!isOppositeLayer) {
                    stopId ?: matchedServingEntry?.stopId
                } else {
                    null
                },
            )
            return
        }

        if (isOppositeLayer) {
            selectOppositeRouteDirection()
        } else {
            selectActiveRouteLine(fromBusCard = false)
        }
    }

    private fun selectBusLineByKey(
        lineKey: String,
        mainRouteIdHint: Int?,
        preferredGoBack: String?,
        scrollRefLat: Double,
        scrollRefLon: Double,
        shouldFitCamera: Boolean,
        initialSelectedStopId: Int? = null,
    ) {
        val state = _uiState.value
        val goCount = state.buses.count { it.lineKey == lineKey && it.goBack == "0" }
        val backCount = state.buses.count { it.lineKey == lineKey && it.goBack == "1" }
        val goBack = preferredGoBack ?: if (goCount == 0 && backCount > 0) "1" else "0"
        val sameLineCount = state.buses.count { it.lineKey == lineKey }
        val sampleBus = state.buses.firstOrNull {
            it.lineKey == lineKey && it.goBack == goBack
        } ?: state.buses.firstOrNull { it.lineKey == lineKey }
        val matchingRoute = state.allRoutes.firstOrNull {
            it.id == mainRouteIdHint || it.id.toString() == lineKey || it.nameZh == lineKey
        }
        val mainRouteId =
            mainRouteIdHint ?: matchingRoute?.id ?: sampleBus?.mainRouteId ?: lineKey.toIntOrNull()

        if (mainRouteId == null && sampleBus == null) return

        pushCurrentSelectionToBackStack()

        val pendingPlaceholder = sampleBus?.copy(
            busId = "ROUTE-$lineKey-$goBack",
            goBack = goBack,
            dutyStatus = BusInfo.DUTY_INACTIVE_ROUTE,
        ) ?: matchingRoute?.let { meta ->
            BusInfo(
                busId = "ROUTE-$lineKey-$goBack",
                routeId = meta.id.toString(),
                pathAttributeId = meta.id,
                mainRouteId = meta.id,
                routeName = meta.nameZh,
                subRouteName = meta.nameZh,
                departureZh = meta.departureZh,
                destinationZh = meta.destinationZh,
                goBack = goBack,
                latitude = OfflineTileHelper.TAIPEI_MAIN_STATION_LAT,
                longitude = OfflineTileHelper.TAIPEI_MAIN_STATION_LON,
                azimuth = 0f,
                speed = 0,
                dutyStatus = BusInfo.DUTY_INACTIVE_ROUTE,
                busStatus = "0",
                carType = "0",
                providerName = meta.providerName,
                dataTime = "",
            )
        }

        poseInterpolator.clearFollowedBusPose()
        _uiState.update {
            it.copy(
                isSearchOpen = false,
                selection = MapSelectionState.RouteStopsOpen(
                    routeOverlay = null,
                    pendingBus = pendingPlaceholder,
                ),
                hasSelectionBackStack = selectionBackStack.isNotEmpty(),
                sameLineBusCount = sameLineCount,
                selectedRouteEtas = emptyMap(),
                selectedStopId = initialSelectedStopId,
                followingBusId = null,
                isFollowingUser = false,
                isRouteLoading = true,
            )
        }
        requestBusesGeoJsonRebuild()

        selectionLoadJob?.cancel()
        selectionLoadJob = viewModelScope.launch {
            val rawOverlay = resolveRouteOverlayForLineKey(
                lineKey = lineKey,
                mainRouteId = mainRouteId,
                goBack = goBack,
                sampleBus = sampleBus ?: pendingPlaceholder,
            )
            val routeOverlay = withInitialScrollStop(rawOverlay, scrollRefLat, scrollRefLon)

            _uiState.update { current ->
                val updatedPinnedOverlays =
                    if (routeOverlay != null && current.pinnedLineKeys.contains(lineKey)) {
                        current.pinnedRoutesOverlays + (lineKey to routeOverlay)
                    } else {
                        current.pinnedRoutesOverlays
                    }
                current.copy(
                    selection = if (routeOverlay != null) {
                        MapSelectionState.RouteStopsOpen(routeOverlay = routeOverlay)
                    } else {
                        MapSelectionState.None
                    },
                    cameraCommand = if (shouldFitCamera && routeOverlay != null) {
                        MapCameraCommand.FitRoute(
                            requestId = nextCameraCommandId++,
                            route = routeOverlay,
                        )
                    } else {
                        current.cameraCommand
                    },
                    pinnedRoutesOverlays = updatedPinnedOverlays,
                    isRouteLoading = false,
                )
            }

            requestBusesGeoJsonRebuild()
        }
    }

    private suspend fun resolveRouteOverlayForLineKey(
        lineKey: String,
        mainRouteId: Int?,
        goBack: String,
        sampleBus: BusInfo?,
    ): SelectedBusRouteOverlay? {
        return runCatching {
            val staticOverlay = mainRouteId?.let {
                repository.getRouteOverlayForStaticRoute(
                    mainRouteId = it,
                    preferredGoBack = goBack,
                )
            }
            staticOverlay ?: sampleBus?.let { bus ->
                repository.getRouteOverlayForBus(
                    bus.copy(
                        busId = "ROUTE-$lineKey-$goBack",
                        goBack = goBack,
                        dutyStatus = BusInfo.DUTY_INACTIVE_ROUTE,
                    ),
                )
            }
        }.getOrNull()
    }

    fun selectActiveRouteLine(fromBusCard: Boolean = false) {
        val state = _uiState.value
        val activeBus = state.selectedBus
        val activeRoute = state.selectedRoute
        if (activeBus == null && activeRoute == null) return

        val (refLat, refLon) = if (fromBusCard && activeBus != null && !activeBus.isInactiveRoutePlaceholder) {
            activeBus.latitude to activeBus.longitude
        } else {
            cameraCenterCoordinates()
        }

        val routeOverlayForLine = activeRoute?.let { overlay ->
            val withPlaceholderBus = if (!overlay.bus.isInactiveRoutePlaceholder) {
                overlay.copy(
                    bus = overlay.bus.copy(
                        busId = "ROUTE-${overlay.bus.lineKey}-${overlay.bus.goBack}",
                        dutyStatus = BusInfo.DUTY_INACTIVE_ROUTE,
                    ),
                )
            } else {
                overlay
            }
            withInitialScrollStop(withPlaceholderBus, refLat, refLon)
        }

        if (state.selection is MapSelectionState.BusSelected) {
            pushCurrentSelectionToBackStack()
        }

        poseInterpolator.clearFollowedBusPose()
        _uiState.update {
            it.copy(
                selection = MapSelectionState.RouteStopsOpen(
                    routeOverlay = routeOverlayForLine,
                    pendingBus = activeBus,
                ),
                hasSelectionBackStack = selectionBackStack.isNotEmpty(),
                followingBusId = null,
                isFollowingUser = false,
            )
        }
        requestBusesGeoJsonRebuild()

        if (routeOverlayForLine == null && activeBus != null) {
            selectionLoadJob?.cancel()
            selectionLoadJob = viewModelScope.launch {
                val rawOverlay = runCatching {
                    repository.getRouteOverlayForBus(
                        activeBus.copy(
                            busId = "ROUTE-${activeBus.lineKey}-${activeBus.goBack}",
                            dutyStatus = BusInfo.DUTY_INACTIVE_ROUTE,
                        ),
                    )
                }.getOrNull()
                val routeOverlay = withInitialScrollStop(rawOverlay, refLat, refLon)

                _uiState.update { current ->
                    current.copy(
                        selection = if (routeOverlay != null) {
                            MapSelectionState.RouteStopsOpen(routeOverlay = routeOverlay)
                        } else {
                            MapSelectionState.None
                        },
                        isRouteLoading = false,
                    )
                }
                requestBusesGeoJsonRebuild()
            }
        }
    }

    fun selectOppositeRouteDirection() {
        val currentGoBack = _uiState.value.activeGoBack ?: return
        val oppositeGoBack = if (currentGoBack == "1") "0" else "1"
        selectRouteDirection(oppositeGoBack, referenceStop = null)
    }

    fun selectRouteDirection(
        targetGoBack: String,
        referenceStop: BusStop? = null,
    ) {
        val state = _uiState.value
        val baseBus = state.selectedRoute?.bus ?: state.selectedBus ?: return
        if (baseBus.goBack == targetGoBack && !state.isRouteLoading && state.selectedRoute != null) {
            return
        }

        val currentStops = state.selectedRoute?.stops.orEmpty()
        val resolvedRefStop = referenceStop
            ?: state.selectedStopId?.let { id -> currentStops.firstOrNull { it.id == id } }
            ?: viewedRouteStop?.takeIf { vs -> currentStops.any { it.id == vs.id } }
            ?: state.selectedRoute?.initialScrollStopId?.let { id ->
                currentStops.firstOrNull { it.id == id }
            }
        val (refLat, refLon) = if (resolvedRefStop != null) {
            resolvedRefStop.latitude to resolvedRefStop.longitude
        } else {
            cameraCenterCoordinates()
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

        poseInterpolator.clearFollowedBusPose()
        _uiState.update { current ->
            val prevRoute = current.selectedRoute
            val immediateSwappedOverlay =
                if (prevRoute != null && prevRoute.oppositeStops.isNotEmpty()) {
                    SelectedBusRouteOverlay(
                        bus = placeholderBus,
                        routeLines = prevRoute.oppositeRouteLines,
                        stops = prevRoute.oppositeStops,
                        oppositeRouteLines = prevRoute.routeLines,
                        oppositeStops = prevRoute.stops,
                        initialScrollStopId = findNearestStopId(
                            prevRoute.oppositeStops,
                            refLat,
                            refLon,
                        ),
                    )
                } else {
                    prevRoute?.copy(bus = placeholderBus)
                }
            current.copy(
                selection = MapSelectionState.RouteStopsOpen(
                    routeOverlay = immediateSwappedOverlay,
                    pendingBus = placeholderBus,
                ),
                selectedRouteEtas = emptyMap(),
                selectedStopId = null,
                followingBusId = null,
                isRouteLoading = true,
            )
        }
        requestBusesGeoJsonRebuild()

        selectionLoadJob?.cancel()
        selectionLoadJob = viewModelScope.launch {
            val rawOverlay = runCatching {
                val staticOverlay = resolvedMainRouteId?.let {
                    repository.getRouteOverlayForStaticRoute(
                        mainRouteId = it,
                        preferredGoBack = targetGoBack,
                    )
                }
                staticOverlay ?: repository.getRouteOverlayForBus(placeholderBus)
            }.getOrNull()
            val routeOverlay = withInitialScrollStop(rawOverlay, refLat, refLon)

            _uiState.update { current ->
                current.copy(
                    selection = if (routeOverlay != null) {
                        MapSelectionState.RouteStopsOpen(routeOverlay = routeOverlay)
                    } else {
                        current.selection
                    },
                    isRouteLoading = false,
                )
            }

            requestBusesGeoJsonRebuild()
        }
    }

    fun selectBusById(
        busId: String,
        moveCamera: Boolean = false,
    ) {
        val bus = _uiState.value.busesById[busId]
            ?: _uiState.value.searchResults.buses.firstOrNull { it.busId == busId }
            ?: return
        val currentSelection = _uiState.value.selection
        if (currentSelection !is MapSelectionState.BusSelected || currentSelection.bus.busId != busId) {
            pushCurrentSelectionToBackStack()
        }
        val sameLineCount = _uiState.value.buses.count { it.lineKey == bus.lineKey }
        val keepFollowing = if (_uiState.value.followingBusId != null) bus.busId else null
        if (keepFollowing != null) {
            poseInterpolator.updateFollowedBusPoseImmediate(bus)
        } else {
            poseInterpolator.clearFollowedBusPose()
        }

        _uiState.update {
            it.copy(
                selection = MapSelectionState.BusSelected(bus = bus, routeOverlay = null),
                hasSelectionBackStack = selectionBackStack.isNotEmpty(),
                cameraCommand = if (moveCamera) {
                    MapCameraCommand.MoveToPoint(
                        requestId = nextCameraCommandId++,
                        latitude = bus.latitude,
                        longitude = bus.longitude,
                        minZoom = 15.6,
                    )
                } else {
                    it.cameraCommand
                },
                sameLineBusCount = sameLineCount,
                selectedRouteEtas = emptyMap(),
                selectedStopId = null,
                followingBusId = keepFollowing,
                isRouteLoading = true,
            )
        }
        requestBusesGeoJsonRebuild()

        selectionLoadJob?.cancel()
        selectionLoadJob = viewModelScope.launch {
            val rawOverlay = runCatching {
                repository.getRouteOverlayForBus(bus)
            }.getOrNull()
            val routeOverlay = withInitialScrollStop(rawOverlay, bus.latitude, bus.longitude)

            _uiState.update { state ->
                val sel = state.selection
                if (sel is MapSelectionState.BusSelected && sel.bus.busId == busId) {
                    state.copy(
                        selection = sel.copy(routeOverlay = routeOverlay),
                        isRouteLoading = false,
                    )
                } else {
                    state
                }
            }
        }
    }

    fun onStopItemClicked(stop: BusStop) {
        val currentStopId = _uiState.value.selectedStopId
        if (currentStopId == stop.id) {
            openStopInfoCard(stopId = stop.id, fallbackNameZh = stop.nameZh)
        } else {
            selectStop(stop.id)
        }
    }

    fun onMapStopClicked(stopId: Int, clusterCode: String? = null) {
        val state = _uiState.value
        if (state.selection is MapSelectionState.StopSelected && !clusterCode.isNullOrBlank()) {
            selectStopCluster(clusterCode)
            return
        }
        if (state.selectedStopId == stopId) {
            val stopName = state.selectedRoute?.stops?.firstOrNull { it.id == stopId }?.nameZh
            openStopInfoCard(stopId = stopId, fallbackNameZh = stopName)
        } else {
            selectStop(stopId)
        }
    }

    fun openStopInfoCard(
        stopId: Int,
        fallbackNameZh: String? = null,
        moveCameraToLatLon: Pair<Double, Double>? = null,
    ) {
        val state = _uiState.value
        val resolvedName = fallbackNameZh
            ?: state.selectedRoute?.stops?.firstOrNull { it.id == stopId }?.nameZh
            ?: ""

        pushCurrentSelectionToBackStack()
        poseInterpolator.clearFollowedBusPose()

        _uiState.update {
            it.copy(
                selection = MapSelectionState.StopSelected(
                    stopNameZh = resolvedName,
                    targetStopId = stopId,
                    stopGroupOverlay = null,
                    passingStopFilter = null,
                ),
                hasSelectionBackStack = selectionBackStack.isNotEmpty(),
                cameraCommand = if (moveCameraToLatLon != null) {
                    MapCameraCommand.MoveToPoint(
                        requestId = nextCameraCommandId++,
                        latitude = moveCameraToLatLon.first,
                        longitude = moveCameraToLatLon.second,
                        minZoom = 16.0,
                    )
                } else {
                    it.cameraCommand
                },
                isFilteringSelectedLineOnly = false,
                sameLineBusCount = 0,
                selectedRouteEtas = emptyMap(),
                selectedStopId = stopId,
                followingBusId = null,
                isFollowingUser = false,
                isRouteLoading = true,
            )
        }
        requestBusesGeoJsonRebuild()

        selectionLoadJob?.cancel()
        selectionLoadJob = viewModelScope.launch {
            val overlay = runCatching {
                repository.getStopGroupOverlay(
                    targetStopId = stopId,
                    fallbackStopNameZh = resolvedName,
                )
            }.getOrNull()

            _uiState.update { current ->
                val sel = current.selection
                if (sel is MapSelectionState.StopSelected && sel.targetStopId == stopId) {
                    if (overlay != null) {
                        current.copy(
                            selection = sel.copy(
                                stopNameZh = overlay.stopNameZh,
                                stopGroupOverlay = overlay,
                            ),
                            isRouteLoading = false,
                        )
                    } else {
                        current.copy(isRouteLoading = false)
                    }
                } else {
                    current
                }
            }

            if (overlay != null && (_uiState.value.selection as? MapSelectionState.StopSelected)?.targetStopId == stopId) {
                if (_uiState.value.isSearchOpen && _uiState.value.isPickingPassingStopFilter) {
                    recomputeSearchResults()
                }
            }
            requestBusesGeoJsonRebuild()
        }
    }

    fun updateStopPassingFilter(filterStopName: String?) {
        val normalizedFilter = filterStopName?.trim()?.takeIf { it.isNotEmpty() }
        _uiState.update { state ->
            val sel = state.selection as? MapSelectionState.StopSelected ?: return@update state
            val group = sel.stopGroupOverlay
            val updatedGroup =
                if (group != null && normalizedFilter != null && group.clusters.size > 1) {
                    val active = group.activeCluster
                    val activeHasMatch =
                        active?.filteredRoutes(normalizedFilter)?.isNotEmpty() == true
                    val activeHasForward = active?.routes?.any {
                        it.resolveMatchedPassingStop(normalizedFilter)?.second != null
                    } == true
                    if (!activeHasMatch || !activeHasForward) {
                        val bestCluster = group.clusters.maxByOrNull { cluster ->
                            val forwardCount = cluster.routes.count {
                                it.resolveMatchedPassingStop(normalizedFilter)?.second != null
                            }
                            val totalCount = cluster.filteredRoutes(normalizedFilter).size
                            forwardCount * 1000 + totalCount
                        }
                        if (bestCluster != null &&
                            bestCluster.filteredRoutes(normalizedFilter).isNotEmpty() &&
                            (!activeHasMatch || bestCluster.routes.any {
                                it.resolveMatchedPassingStop(normalizedFilter)?.second != null
                            })
                        ) {
                            group.copy(selectedClusterCode = bestCluster.code)
                        } else {
                            group
                        }
                    } else {
                        group
                    }
                } else {
                    group
                }
            state.copy(
                selection = sel.copy(
                    stopGroupOverlay = updatedGroup,
                    passingStopFilter = normalizedFilter,
                ),
            )
        }
        requestBusesGeoJsonRebuild()
    }

    fun selectStopCluster(clusterCode: String) {
        _uiState.update { state ->
            val sel = state.selection as? MapSelectionState.StopSelected ?: return@update state
            val group = sel.stopGroupOverlay ?: return@update state
            if (group.selectedClusterCode == clusterCode ||
                group.clusters.none { it.code == clusterCode }
            ) {
                return@update state
            }
            state.copy(
                selection = sel.copy(
                    stopGroupOverlay = group.copy(selectedClusterCode = clusterCode),
                ),
            )
        }
        requestBusesGeoJsonRebuild()
    }

    fun selectRouteFromStop(entry: StopRouteEntry) {
        val state = _uiState.value
        val activeCluster = state.activeStopCluster
        val refLat = activeCluster?.latitude ?: cameraCenterCoordinates().first
        val refLon = activeCluster?.longitude ?: cameraCenterCoordinates().second
        selectBusLineByKey(
            lineKey = entry.lineKey,
            mainRouteIdHint = entry.mainRouteId,
            preferredGoBack = entry.goBack,
            scrollRefLat = refLat,
            scrollRefLon = refLon,
            shouldFitCamera = false,
            initialSelectedStopId = entry.stopId,
        )
    }

    fun selectYouBikeStation(stationNo: String) {
        val station = _youBikeStationsByNo.value[stationNo] ?: return
        val currentSelection = _uiState.value.selection
        if (currentSelection !is MapSelectionState.YouBikeSelected ||
            currentSelection.station.stationNo != stationNo
        ) {
            pushCurrentSelectionToBackStack()
        }
        selectionLoadJob?.cancel()
        poseInterpolator.clearFollowedBusPose()
        _uiState.update {
            it.copy(
                selection = MapSelectionState.YouBikeSelected(station),
                hasSelectionBackStack = selectionBackStack.isNotEmpty(),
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
        selectionBackStack.clear()
        _uiState.update { state ->
            if (state.selection is MapSelectionState.YouBikeSelected) {
                state.copy(
                    selection = MapSelectionState.None,
                    hasSelectionBackStack = false,
                )
            } else {
                state
            }
        }
    }

    fun selectStop(stopId: Int) {
        poseInterpolator.clearFollowedBusPose()
        _uiState.update { state ->
            state.copy(
                selectedStopId = stopId,
                followingBusId = null,
                isFollowingUser = false,
            )
        }
        requestBusesGeoJsonRebuild()
    }

    fun clearSelectedBus(recordHistory: Boolean = false) {
        if (!recordHistory) {
            selectionBackStack.clear()
        } else {
            pushCurrentSelectionToBackStack()
        }
        selectionLoadJob?.cancel()
        poseInterpolator.clearFollowedBusPose()
        _uiState.update {
            it.copy(
                selection = MapSelectionState.None,
                hasSelectionBackStack = selectionBackStack.isNotEmpty(),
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
        if (currentState.activeLineKey == null && currentState.activeStopLineKeys.isEmpty()) return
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
        var persistedIds: Set<String>? = null
        _uiState.update { state ->
            val updated = state.pinnedBusIds.toMutableSet()
            if (!updated.add(busId)) {
                updated.remove(busId)
            }
            val immutableUpdated = updated.toSet()
            persistedIds = immutableUpdated
            state.copy(pinnedBusIds = immutableUpdated)
        }
        persistedIds?.let { settingsRepository.setPinnedBusIds(it) }
        requestBusesGeoJsonRebuild()
        if (_uiState.value.isSearchOpen) {
            recomputeSearchResults()
        }
    }

    fun togglePinActiveLine() {
        val lineKey = _uiState.value.activeLineKey ?: return
        togglePinLine(lineKey)
    }

    fun togglePinLine(lineKey: String) {
        var wasAdded = false
        var persistedKeys: Set<String>? = null
        _uiState.update { state ->
            val updatedKeys = state.pinnedLineKeys.toMutableSet()
            wasAdded = updatedKeys.add(lineKey)
            val updatedOverlays = if (!wasAdded) {
                updatedKeys.remove(lineKey)
                state.pinnedRoutesOverlays - lineKey
            } else {
                val activeOverlay = state.selectedRoute?.takeIf { it.bus.lineKey == lineKey }
                if (activeOverlay != null) {
                    state.pinnedRoutesOverlays + (lineKey to activeOverlay)
                } else {
                    state.pinnedRoutesOverlays
                }
            }
            val immutableKeys = updatedKeys.toSet()
            persistedKeys = immutableKeys
            state.copy(
                pinnedLineKeys = immutableKeys,
                pinnedRoutesOverlays = updatedOverlays,
            )
        }
        persistedKeys?.let { settingsRepository.setPinnedLineKeys(it) }
        requestBusesGeoJsonRebuild()
        if (_uiState.value.isSearchOpen) {
            recomputeSearchResults()
        }

        if (wasAdded && !_uiState.value.pinnedRoutesOverlays.containsKey(lineKey)) {
            viewModelScope.launch {
                val state = _uiState.value
                val sampleBus = state.buses.firstOrNull { it.lineKey == lineKey }
                val mainRouteId = sampleBus?.mainRouteId ?: lineKey.toIntOrNull()
                ?: state.allRoutes.firstOrNull { it.nameZh == lineKey }?.id
                val overlay = resolveRouteOverlayForLineKey(
                    lineKey = lineKey,
                    mainRouteId = mainRouteId,
                    goBack = "0",
                    sampleBus = sampleBus,
                )
                if (overlay != null) {
                    _uiState.update { current ->
                        if (current.pinnedLineKeys.contains(lineKey)) {
                            current.copy(
                                pinnedRoutesOverlays = current.pinnedRoutesOverlays + (lineKey to overlay),
                            )
                        } else {
                            current
                        }
                    }
                }
            }
        }
    }

    fun clearAllPinnedBuses() {
        settingsRepository.setPinnedBusIds(emptySet())
        settingsRepository.setPinnedLineKeys(emptySet())
        _uiState.update {
            it.copy(
                pinnedBusIds = emptySet(),
                pinnedLineKeys = emptySet(),
                pinnedRoutesOverlays = emptyMap(),
            )
        }
        requestBusesGeoJsonRebuild()
        if (_uiState.value.isSearchOpen) {
            recomputeSearchResults()
        }
    }

    fun toggleFollowSelectedBus() {
        var busToFollow: BusInfo? = null
        var didChange = false
        _uiState.update { state ->
            val selectedBus = state.selectedBus
            if (selectedBus == null || selectedBus.isInactiveRoutePlaceholder) return@update state
            val selectedId = selectedBus.busId
            val newFollowId = if (state.followingBusId == selectedId) null else selectedId
            busToFollow = if (newFollowId != null) selectedBus else null
            didChange = true
            state.copy(
                followingBusId = newFollowId,
                isFollowingUser = newFollowId == null && state.isFollowingUser,
            )
        }
        if (didChange) {
            val target = busToFollow
            if (target != null) {
                poseInterpolator.updateFollowedBusPoseImmediate(target)
            } else {
                poseInterpolator.clearFollowedBusPose()
            }
            requestBusesGeoJsonRebuild()
        }
    }

    fun stopFollowingBus() {
        if (_uiState.value.followingBusId != null) {
            poseInterpolator.clearFollowedBusPose()
            _uiState.update { it.copy(followingBusId = null) }
        }
    }

    fun setFollowUserLocation(follow: Boolean) {
        if (follow) {
            poseInterpolator.clearFollowedBusPose()
        }
        _uiState.update { state ->
            state.copy(
                isFollowingUser = follow,
                followingBusId = if (follow) null else state.followingBusId,
            )
        }
    }

    fun toggleFollowUserLocation() {
        setFollowUserLocation(!_uiState.value.isFollowingUser)
    }

    fun onUserGesturePanOrFling() {
        poseInterpolator.clearFollowedBusPose()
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
        _uiState.update { it.copy(userLocation = location) }
    }

    fun toggle3dMode() {
        _uiState.update { it.copy(is3dMode = !it.is3dMode) }
    }

    fun toggleBusEnabled() {
        setBusEnabled(!_uiState.value.isBusEnabled)
    }

    fun setBusEnabled(enabled: Boolean) {
        settingsRepository.setBusEnabled(enabled)
        _uiState.update { it.copy(isBusEnabled = enabled) }
        requestBusesGeoJsonRebuild()
    }

    fun toggleMetroEnabled() {
        setMetroEnabled(!_uiState.value.isMetroEnabled)
    }

    fun setMetroEnabled(enabled: Boolean) {
        settingsRepository.setMetroEnabled(enabled)
        _uiState.update { it.copy(isMetroEnabled = enabled) }
    }

    fun toggleYouBikeEnabled() {
        setYouBikeEnabled(!_uiState.value.isYouBikeEnabled)
    }

    fun setYouBikeEnabled(enabled: Boolean) {
        settingsRepository.setYouBikeEnabled(enabled)
        if (!enabled) {
            _uiState.update { state ->
                state.copy(
                    isYouBikeEnabled = false,
                    selection = if (state.selection is MapSelectionState.YouBikeSelected) {
                        MapSelectionState.None
                    } else {
                        state.selection
                    },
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
                context = appContext,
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
                        statusMessage = appContext.getString(R.string.tiles_update_connecting_openfreemap),
                        isError = false,
                    ),
                )
            }

            runCatching {
                OfflineTileHelper.downloadLatestTaipeiTiles(
                    context = appContext,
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
                    context = appContext,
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
                            statusMessage = appContext.getString(R.string.tiles_update_completed),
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
                                statusMessage = appContext.getString(R.string.tiles_update_cancelled),
                                isError = false,
                            ),
                        )
                    }
                } else {
                    _uiState.update { state ->
                        state.copy(
                            tileUpdateProgress = TileUpdateProgressState(
                                isUpdating = false,
                                statusMessage = appContext.getString(
                                    R.string.tiles_update_failed,
                                    err.localizedMessage
                                        ?: appContext.getString(R.string.error_network_generic),
                                ),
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
            OfflineTileHelper.deleteCustomUpdatedTiles(appContext)
            settingsRepository.clearCustomTilesToBundled()
            val (styleJson, status) = OfflineTileHelper.prepare3dStyleJson(
                context = appContext,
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
                        statusMessage = appContext.getString(R.string.tiles_restored_bundled),
                        isError = false,
                    ),
                )
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        poseInterpolator.cancelAnimation()
        liveStreamClient.close()
        repository.close()
    }
}
