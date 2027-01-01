package com.example.taipeibus.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.taipeibus.data.AppliedLiveState
import com.example.taipeibus.data.ArrivalHistoryMode
import com.example.taipeibus.data.ArrivalHistoryRouteOption
import com.example.taipeibus.data.ArrivalHistoryUiState
import com.example.taipeibus.data.BusInfo
import com.example.taipeibus.data.BusLineSearchResult
import com.example.taipeibus.data.BusStop
import com.example.taipeibus.data.BusStopSearchResult
import com.example.taipeibus.data.FavoriteGroup
import com.example.taipeibus.data.FavoriteGroupsCodec
import com.example.taipeibus.data.FavoriteItem
import com.example.taipeibus.data.FavoriteItemType
import com.example.taipeibus.data.LiveStreamAccumulator
import com.example.taipeibus.data.MapBusStopCluster
import com.example.taipeibus.data.MetroGeoJsonBundle
import com.example.taipeibus.data.PendingLivePersistBuffer
import com.example.taipeibus.data.RouteActiveCountInfo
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
import com.example.taipeibus.data.buildArrivalHistoryDayOptions
import com.example.taipeibus.domain.BusSearchEngine
import com.example.taipeibus.map.BusPoseInterpolator
import com.example.taipeibus.map.CameraViewport
import com.example.taipeibus.map.GeoJsonSerializer
import com.example.taipeibus.map.GeoJsonSerializer.EMPTY_FEATURE_COLLECTION_JSON
import com.example.taipeibus.map.GeoPoint
import com.example.taipeibus.map.MapDefaults
import com.example.taipeibus.map.OfflineMapTier
import com.example.taipeibus.map.RenderedBusPose
import com.example.taipeibus.platform.LiveStreamEvent
import com.example.taipeibus.platform.PlatformAppDeps
import com.example.taipeibus.platform.PlatformLock
import com.example.taipeibus.platform.currentTimeMillis
import com.example.taipeibus.platform.elapsedRealtimeMillis
import com.example.taipeibus.platform.ioDispatcher
import com.example.taipeibus.platform.withPlatformLock
import com.example.taipeibus.proto.v1.BBox
import com.example.taipeibus.proto.v1.SubscribeFilter
import com.example.taipeibus.ui.util.AppStrings
import com.example.taipeibus.ui.util.shortMapLabel
import com.example.taipeibus.update.AppUpdateCheckResult
import com.example.taipeibus.update.AppUpdateStatus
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
import kotlinx.coroutines.launch
import kotlin.concurrent.Volatile
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

data class YouBikeRenderPayload(
    val geoJson: String = EMPTY_FEATURE_COLLECTION_JSON,
    val renderedStations: List<YouBikeStation> = emptyList(),
    val selectedStationNo: String? = null,
    val isDarkTheme: Boolean = false,
)

class BusMapViewModel(
    private val deps: PlatformAppDeps,
) : ViewModel() {

    private val repository = TaipeiBusRepository(deps.httpClient, deps.localCacheStore)
    private val liveStreamClient = deps.liveStreamClient
    private val liveAccumulator = LiveStreamAccumulator()
    private val settingsRepository = deps.settingsStore

    val appVersionName: String
        get() = deps.appVersionName

    val supportsOfflineTileManagement: Boolean
        get() = deps.mapStyleProvider.supportsOfflineTileManagement

    val supportsInAppUpdate: Boolean
        get() = deps.appUpdater.supportsInAppUpdate

    private val geoJsonRebuildRequests = MutableSharedFlow<Unit>(
        replay = 1,
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    private val youBikeGeoJsonRebuildRequests = MutableSharedFlow<Unit>(
        replay = 1,
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    private val allBusStopsGeoJsonRebuildRequests = MutableSharedFlow<Unit>(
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
            lastUpdatedText = AppStrings.LOADING_SHORT,
            userLocationUpdateIntervalSeconds = settingsRepository.settings.value.userLocationUpdateIntervalSeconds,
            themeMode = settingsRepository.settings.value.themeMode,
            isBusEnabled = settingsRepository.settings.value.isBusEnabled,
            isAllBusStopsEnabled = settingsRepository.settings.value.isAllBusStopsEnabled,
            isMetroEnabled = settingsRepository.settings.value.isMetroEnabled,
            isYouBikeEnabled = settingsRepository.settings.value.isYouBikeEnabled,
            is3dBuildingsEnabled = settingsRepository.settings.value.is3dBuildingsEnabled,
            building3dOpacityPercent = settingsRepository.settings.value.building3dOpacityPercent,
            building3dHeightScalePercent = settingsRepository.settings.value.building3dHeightScalePercent,
            pinnedBusIds = settingsRepository.getPinnedBusIds(),
            pinnedLineKeys = settingsRepository.getPinnedLineKeys(),
            favoriteGroups = FavoriteGroupsCodec.decode(settingsRepository.getFavoriteGroupsJson())
                .ifEmpty { FavoriteGroupsCodec.defaultGroups() },
        ),
    )
    val uiState: StateFlow<BusMapUiState> = _uiState.asStateFlow()
    private val _themeModeFlow = MutableStateFlow(settingsRepository.settings.value.themeMode)
    val themeModeFlow: StateFlow<ThemeMode> = _themeModeFlow.asStateFlow()

    private val _metroBundleFlow = MutableStateFlow<MetroGeoJsonBundle?>(null)
    val metroBundleFlow: StateFlow<MetroGeoJsonBundle?> = _metroBundleFlow.asStateFlow()

    val followedBusPoseFlow: StateFlow<RenderedBusPose?> = poseInterpolator.followedBusPoseFlow
    val isBusAnimatingFlow: StateFlow<Boolean> = poseInterpolator.isBusAnimatingFlow

    private val _userLocationFlow = MutableStateFlow<UserLocationState?>(null)
    val userLocationFlow: StateFlow<UserLocationState?> = _userLocationFlow.asStateFlow()

    private val isAppInForeground = MutableStateFlow(true)
    private val youBikeCatalogReadyFlow = MutableStateFlow(false)

    @Volatile
    private var cameraViewport = CameraViewport()

    @Volatile
    private var lastBuiltViewport: CameraViewport? = null

    @Volatile
    private var lastBuiltYouBikeViewport: CameraViewport? = null

    @Volatile
    private var lastBuiltAllBusStopsViewport: CameraViewport? = null

    @Volatile
    private var allMapStopClusters: List<MapBusStopCluster> = emptyList()

    @Volatile
    private var isCameraMoving: Boolean = false

    @Volatile
    private var pendingBusGeoJsonFlush: Boolean = false

    @Volatile
    private var pendingYouBikeGeoJsonFlush: Boolean = false

    @Volatile
    private var pendingAllBusStopsGeoJsonFlush: Boolean = false

    @Volatile
    private var lastGestureBusRebuildMs: Long = 0L

    @Volatile
    private var lastGestureYouBikeRebuildMs: Long = 0L

    @Volatile
    private var lastGestureAllBusStopsRebuildMs: Long = 0L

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

    private val _allBusStopsGeoJsonFlow = MutableStateFlow(EMPTY_FEATURE_COLLECTION_JSON)
    val allBusStopsGeoJsonFlow: StateFlow<String> = _allBusStopsGeoJsonFlow.asStateFlow()

    private val _oppositeStopsGeoJsonFlow = MutableStateFlow(EMPTY_FEATURE_COLLECTION_JSON)
    val oppositeStopsGeoJsonFlow: StateFlow<String> = _oppositeStopsGeoJsonFlow.asStateFlow()

    private val _youBikeRenderFlow = MutableStateFlow(YouBikeRenderPayload())
    val youBikeRenderFlow: StateFlow<YouBikeRenderPayload> = _youBikeRenderFlow.asStateFlow()

    private val _youBikeStationsByNo = MutableStateFlow<Map<String, YouBikeStation>>(emptyMap())

    private val viewportFilterSignals = MutableStateFlow(0L)

    @Volatile
    private var lastViewportFilterSignalMs: Long = 0L

    @Volatile
    private var lastSentPaddedBBox: BBox? = null

    @Volatile
    private var lastSentFilterZoom: Double? = null

    @Volatile
    private var lastUnknownYouBikeResyncMs: Long = 0L

    @Volatile
    private var lastUnknownBusRouteResyncMs: Long = 0L

    private val persistLock = PlatformLock()
    private val pendingPersistBuffer = PendingLivePersistBuffer()
    private var lastPersistElapsedMs: Long = 0L
    private var lastPersistedUpdateTime: String = ""
    private var lastPersistedTotalActiveBuses: Int = -1

    @Volatile
    private var cachedRemoteSearchKey: Pair<String, SearchFilterTab>? = null

    @Volatile
    private var cachedRemoteBuses: List<BusInfo> = emptyList()

    private var systemDarkMode: Boolean? = null
    private var selectionLoadJob: Job? = null
    private var tileUpdateJob: Job? = null
    private var appUpdateCheckJob: Job? = null
    private var appUpdateDownloadJob: Job? = null
    private var arrivalHistoryLoadJob: Job? = null
    private var arrivalHistorySuggestJob: Job? = null
    private var searchComputeJob: Job? = null
    private var remoteSearchJob: Job? = null
    private var pendingViewportFilterJob: Job? = null
    private var pendingGestureBusRebuildJob: Job? = null
    private var pendingGestureYouBikeRebuildJob: Job? = null
    private var pendingGestureAllBusStopsRebuildJob: Job? = null
    private var pendingIdleFlushJob: Job? = null
    private var persistJob: Job? = null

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
        observeAllBusStopsGeoJson()
        observeYouBikeGeoJson()
        hydrateOfflineCachesAndSync()
        restorePersistedPinnedLineOverlays()
        scheduleStartupUpdateCheck()
    }

    private fun scheduleStartupUpdateCheck() {
        if (!supportsInAppUpdate) return
        viewModelScope.launch(ioDispatcher) {
            runCatching { deps.appUpdater.cleanupDownloadedApks() }
            delay(2_500L)
            checkForAppUpdate(isUserInitiated = false)
        }
    }

    private fun loadMetroDataset() {
        viewModelScope.launch(ioDispatcher) {
            runCatching {
                deps.metroDataSource.loadMetroBundle()
            }.onSuccess { bundle ->
                _metroBundleFlow.value = bundle
            }
        }
    }

    private fun restorePersistedPinnedLineOverlays() {
        val persistedKeys = settingsRepository.getPinnedLineKeys()
        if (persistedKeys.isEmpty()) return
        viewModelScope.launch(ioDispatcher) {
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

    fun fitRouteOnMap(route: SelectedBusRouteOverlay) {
        stopFollowingBus()
        _uiState.update { state ->
            state.copy(
                cameraCommand = MapCameraCommand.FitRoute(
                    requestId = nextCameraCommandId++,
                    route = route,
                ),
            )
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
        if (current.favoritePickerItem != null) {
            closeFavoritePicker()
            return true
        }
        if (current.isSearchOpen) {
            closeSearch()
            return true
        }
        if (current.isArrivalHistoryOpen) {
            closeArrivalHistory()
            return true
        }
        if (current.isCollectionsOpen) {
            closeCollections()
            return true
        }
        if (current.isSettingsOpen) {
            closeSettings()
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
            val sameLineCount = resolveSameLineBusCount(
                lineKey = activeLineKey,
                buses = state.buses,
                routeActiveCounts = state.routeActiveCounts,
            )
            state.copy(
                selection = entry.selection,
                hasSelectionBackStack = selectionBackStack.isNotEmpty(),
                selectedStopId = entry.selectedStopId,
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
            persistDirtyLiveSnapshotAsync(force = true)
        } else {
            val status = _uiState.value.appUpdateState.status
            if (status is AppUpdateStatus.NeedsInstallPermission &&
                deps.appUpdater.canRequestPackageInstalls()
            ) {
                _uiState.update { state ->
                    state.copy(
                        appUpdateState = state.appUpdateState.copy(
                            status = AppUpdateStatus.ReadyToInstall(
                                status.info,
                                status.localFilePath
                            ),
                            showDialog = true,
                        ),
                    )
                }
                deps.appUpdater.launchApkInstaller(status.localFilePath)
            }
        }
    }

    fun setCameraMoving(moving: Boolean) {
        if (isCameraMoving == moving) return
        isCameraMoving = moving
        if (moving) {
            pendingIdleFlushJob?.cancel()
            if (_uiState.value.followingBusId == null &&
                poseInterpolator.snapAnimationToTargetsWithoutRebuild()
            ) {
                pendingBusGeoJsonFlush = true
            }
            return
        }

        // Camera became idle: cancel any mid-gesture throttle delays and flush after a short
        // 90ms settle window so back-to-back quick-zoom / multi-fling gestures don't trigger
        // redundant GeoJSON + YouBike GPU atlas uploads in the brief gap between touches.
        pendingGestureBusRebuildJob?.cancel()
        pendingGestureYouBikeRebuildJob?.cancel()
        pendingIdleFlushJob?.cancel()
        pendingIdleFlushJob = viewModelScope.launch {
            delay(IDLE_SETTLE_FLUSH_DEBOUNCE_MS)
            if (isCameraMoving) return@launch
            flushPendingViewportUpdatesOnIdle()
        }
    }

    private fun flushPendingViewportUpdatesOnIdle() {
        val vp = cameraViewport
        val built = lastBuiltViewport
        val needsBusFlush = pendingBusGeoJsonFlush || built == null || !vp.isCoveredBy(built)
        if (needsBusFlush) {
            pendingBusGeoJsonFlush = false
            requestBusesGeoJsonRebuild()
        }

        if (_uiState.value.isYouBikeEnabled) {
            val ybBuilt = lastBuiltYouBikeViewport
            val needsYbFlush =
                pendingYouBikeGeoJsonFlush || ybBuilt == null || !vp.isYouBikeCoveredBy(ybBuilt)
            if (needsYbFlush) {
                pendingYouBikeGeoJsonFlush = false
                requestYouBikeGeoJsonRebuild()
            }
        }

        if (_uiState.value.isAllBusStopsEnabled) {
            val stopsBuilt = lastBuiltAllBusStopsViewport
            val needsStopsFlush =
                pendingAllBusStopsGeoJsonFlush || stopsBuilt == null || !vp.isBusStopsCoveredBy(
                    stopsBuilt
                )
            if (needsStopsFlush) {
                pendingAllBusStopsGeoJsonFlush = false
                requestAllBusStopsGeoJsonRebuild()
            }
        }

        if (ViewportFilterHelper.needsFilterUpdateForViewport(
                viewport = vp,
                lastSentPaddedBBox = lastSentPaddedBBox,
                lastSentZoom = lastSentFilterZoom,
                deferShrinkUpdates = false,
            )
        ) {
            scheduleViewportFilterUpdate(immediate = true)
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
        val gestureActive = isCameraMoving && _uiState.value.followingBusId == null
        val built = lastBuiltViewport
        if (gestureActive) {
            // While zooming/panning rapidly, only rebuild if we actually uncovered unrendered
            // spatial bounds (never on zoom-in area shrinkage), and rate-limit to avoid
            // saturating MapLibre's single-threaded GeoJSON worker & render thread.
            if (built == null || !nextViewport.isSpatiallyCoveredBy(built)) {
                scheduleGestureBusGeoJsonRebuild()
            }
        } else if (built == null || !nextViewport.isCoveredBy(built)) {
            requestBusesGeoJsonRebuild()
        }

        if (_uiState.value.isYouBikeEnabled) {
            val ybBuilt = lastBuiltYouBikeViewport
            if (gestureActive) {
                if (ybBuilt == null || !nextViewport.isYouBikeSpatiallyCoveredBy(ybBuilt)) {
                    pendingYouBikeGeoJsonFlush = true
                    scheduleGestureYouBikeGeoJsonRebuild()
                }
            } else if (ybBuilt == null || !nextViewport.isYouBikeCoveredBy(ybBuilt)) {
                requestYouBikeGeoJsonRebuild()
            }
        }

        if (_uiState.value.isAllBusStopsEnabled) {
            val stopsBuilt = lastBuiltAllBusStopsViewport
            if (gestureActive) {
                if (stopsBuilt == null || !nextViewport.isBusStopsSpatiallyCoveredBy(stopsBuilt)) {
                    pendingAllBusStopsGeoJsonFlush = true
                    scheduleGestureAllBusStopsGeoJsonRebuild()
                }
            } else if (stopsBuilt == null || !nextViewport.isBusStopsCoveredBy(stopsBuilt)) {
                requestAllBusStopsGeoJsonRebuild()
            }
        }

        if (ViewportFilterHelper.needsFilterUpdateForViewport(
                viewport = nextViewport,
                lastSentPaddedBBox = lastSentPaddedBBox,
                lastSentZoom = lastSentFilterZoom,
                deferShrinkUpdates = gestureActive,
            )
        ) {
            scheduleViewportFilterUpdate(immediate = false)
        }
    }

    private fun scheduleGestureBusGeoJsonRebuild() {
        val now = elapsedRealtimeMillis()
        val elapsed = now - lastGestureBusRebuildMs
        if (elapsed >= GESTURE_BUS_GEOJSON_THROTTLE_MS) {
            pendingGestureBusRebuildJob?.cancel()
            lastGestureBusRebuildMs = now
            requestBusesGeoJsonRebuild()
        } else if (pendingGestureBusRebuildJob?.isActive != true) {
            val waitMs = (GESTURE_BUS_GEOJSON_THROTTLE_MS - elapsed).coerceAtLeast(32L)
            pendingGestureBusRebuildJob = viewModelScope.launch {
                delay(waitMs)
                lastGestureBusRebuildMs = elapsedRealtimeMillis()
                requestBusesGeoJsonRebuild()
            }
        }
    }

    private fun scheduleGestureYouBikeGeoJsonRebuild() {
        // Use a trailing debounce during active zoom/pan so rapid pinch-zooms never stall
        // the GPU with mid-gesture YouBike sprite atlas uploads (style.addImages), while
        // sustained slow drags still refresh smoothly.
        if (pendingGestureYouBikeRebuildJob?.isActive == true) return
        val now = elapsedRealtimeMillis()
        val elapsed = now - lastGestureYouBikeRebuildMs
        val waitMs = (GESTURE_YOUBIKE_GEOJSON_THROTTLE_MS - elapsed)
            .coerceIn(180L, GESTURE_YOUBIKE_GEOJSON_THROTTLE_MS)
        pendingGestureYouBikeRebuildJob = viewModelScope.launch {
            delay(waitMs)
            if (pendingYouBikeGeoJsonFlush) {
                pendingYouBikeGeoJsonFlush = false
                lastGestureYouBikeRebuildMs = elapsedRealtimeMillis()
                requestYouBikeGeoJsonRebuild()
            }
        }
    }

    private fun scheduleGestureAllBusStopsGeoJsonRebuild() {
        if (pendingGestureAllBusStopsRebuildJob?.isActive == true) return
        val now = elapsedRealtimeMillis()
        val elapsed = now - lastGestureAllBusStopsRebuildMs
        val waitMs = (GESTURE_YOUBIKE_GEOJSON_THROTTLE_MS - elapsed)
            .coerceIn(140L, GESTURE_YOUBIKE_GEOJSON_THROTTLE_MS)
        pendingGestureAllBusStopsRebuildJob = viewModelScope.launch {
            delay(waitMs)
            if (pendingAllBusStopsGeoJsonFlush) {
                pendingAllBusStopsGeoJsonFlush = false
                lastGestureAllBusStopsRebuildMs = elapsedRealtimeMillis()
                requestAllBusStopsGeoJsonRebuild()
            }
        }
    }

    /**
     * Leading + trailing throttle for WebSocket viewport filter updates (80ms when idle,
     * 220ms during active pan/zoom gestures, immediate flush on camera idle).
     */
    private fun scheduleViewportFilterUpdate(immediate: Boolean = false) {
        val now = elapsedRealtimeMillis()
        val throttleMs = if (isCameraMoving && _uiState.value.followingBusId == null) {
            GESTURE_VIEWPORT_FILTER_THROTTLE_MS
        } else {
            VIEWPORT_FILTER_THROTTLE_MS
        }
        val elapsed = now - lastViewportFilterSignalMs
        if (immediate || elapsed >= throttleMs) {
            pendingViewportFilterJob?.cancel()
            lastViewportFilterSignalMs = now
            viewportFilterSignals.update { it + 1L }
        } else if (pendingViewportFilterJob?.isActive != true) {
            val waitMs = (throttleMs - elapsed).coerceAtLeast(16L)
            pendingViewportFilterJob = viewModelScope.launch {
                delay(waitMs)
                lastViewportFilterSignalMs = elapsedRealtimeMillis()
                viewportFilterSignals.update { it + 1L }
            }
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
        val cosLat = cos(targetLat * PI / 180.0)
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

    private fun resolveSameLineBusCount(
        lineKey: String?,
        buses: List<BusInfo>,
        routeActiveCounts: Map<Int, RouteActiveCountInfo>,
    ): Int {
        if (lineKey == null) return 0
        var localCount = 0
        for (i in buses.indices) {
            if (buses[i].lineKey == lineKey) localCount++
        }
        val cityCount = lineKey.toIntOrNull()?.let { routeActiveCounts[it]?.totalCount } ?: 0
        return maxOf(localCount, cityCount)
    }

    /**
     * Cold-start instant offline hydration from local SQLite followed by parallel
     * stale-while-revalidate background syncs for StaticBundle and YouBikeStaticCatalog.
     */
    private fun hydrateOfflineCachesAndSync() {
        viewModelScope.launch(ioDispatcher) {
            // 1. Instant local disk hydration (zero network wait)
            repository.hydrateStaticBundleFromDisk()
            val cachedRoutes = repository.getCachedRoutes()
            val cachedStops = repository.getCachedStops()
            val cachedClusters = repository.getCachedMapStopClusters()
            val cachedYouBike = repository.loadCachedYouBikeStations()
            val cachedLive = repository.loadCachedLiveSnapshot()

            if (cachedClusters.isNotEmpty()) {
                allMapStopClusters = cachedClusters
                requestAllBusStopsGeoJsonRebuild()
            }

            if (cachedRoutes.isNotEmpty() || cachedStops.isNotEmpty()) {
                _uiState.update { state ->
                    state.copy(
                        allRoutes = if (cachedRoutes.isNotEmpty()) cachedRoutes else state.allRoutes,
                        allStops = if (cachedStops.isNotEmpty()) cachedStops else state.allStops,
                    )
                }
            }

            if (cachedYouBike.isNotEmpty()) {
                youBikeCatalogReadyFlow.value = true
            }

            if (cachedLive.buses.isNotEmpty() ||
                cachedYouBike.isNotEmpty() ||
                cachedLive.routeActiveCounts.isNotEmpty()
            ) {
                val hydrated = liveAccumulator.hydrateFromCache(
                    buses = cachedLive.buses,
                    youBikeStations = cachedYouBike,
                    routeActiveCounts = cachedLive.routeActiveCounts,
                    busUpdateTime = cachedLive.busUpdateTime,
                    totalActiveBuses = cachedLive.totalActiveBuses,
                )
                applyLiveStateToUi(hydrated, fromDiskCache = true)
            }

            val routesById = repository.getCachedRoutesById()
            val routesByPathAttr = repository.getCachedRoutesByPathAttr()
            val hasCachedUnknownRoute = routesById.isNotEmpty() && (cachedLive.buses.any { bus ->
                val mainId = bus.mainRouteId
                val pathAttrId = bus.pathAttributeId
                val knownByMain = mainId != null && mainId > 0 && routesById.containsKey(mainId)
                val knownByPath = pathAttrId != null && pathAttrId > 0 &&
                        (routesByPathAttr.containsKey(pathAttrId) || routesById.containsKey(pathAttrId))
                ((mainId != null && mainId > 0) || (pathAttrId != null && pathAttrId > 0)) &&
                        !knownByMain && !knownByPath
            } || cachedLive.routeActiveCounts.keys.any { routeId ->
                routeId > 0 && !routesById.containsKey(routeId)
            })
            if (hasCachedUnknownRoute) {
                lastUnknownBusRouteResyncMs = elapsedRealtimeMillis()
            }

            // 2. Single manifest-driven sync covering StaticBundle, ALL route shapes, and YouBike catalog
            launch {
                repository.syncAllStaticDatasetsIfChanged(
                    forceCheck = false,
                    forceBundleRefresh = hasCachedUnknownRoute,
                )
                applySyncedStaticBundleToUi()
                applySyncedYouBikeCatalogToUi()
            }
        }
    }

    private fun applySyncedStaticBundleToUi() {
        val routes = repository.getCachedRoutes()
        val stops = repository.getCachedStops()
        val clusters = repository.getCachedMapStopClusters()
        if (clusters.isNotEmpty()) {
            allMapStopClusters = clusters
            requestAllBusStopsGeoJsonRebuild()
        }
        val enriched = liveAccumulator.enrichBusesWithStaticRoutes(
            routesById = repository.getCachedRoutesById(),
            routesByPathAttr = repository.getCachedRoutesByPathAttr(),
        )
        _uiState.update { state ->
            if (enriched != null) {
                val refreshedSelection = when (val sel = state.selection) {
                    is MapSelectionState.BusSelected -> {
                        val updatedBus = enriched.busesById[sel.bus.busId] ?: sel.bus
                        val updatedOverlay = sel.routeOverlay?.let { overlay ->
                            val overlayBus = enriched.busesById[overlay.bus.busId] ?: overlay.bus
                            if (overlayBus != overlay.bus) overlay.copy(bus = overlayBus) else overlay
                        }
                        sel.copy(bus = updatedBus, routeOverlay = updatedOverlay)
                    }

                    is MapSelectionState.RouteStopsOpen -> {
                        val updatedOverlay = sel.routeOverlay?.let { overlay ->
                            val overlayBus = enriched.busesById[overlay.bus.busId] ?: overlay.bus
                            if (overlayBus != overlay.bus) overlay.copy(bus = overlayBus) else overlay
                        }
                        val updatedPending = sel.pendingBus?.let { pending ->
                            enriched.busesById[pending.busId] ?: pending
                        }
                        sel.copy(routeOverlay = updatedOverlay, pendingBus = updatedPending)
                    }

                    else -> sel
                }
                state.copy(
                    allRoutes = if (routes.isNotEmpty()) routes else state.allRoutes,
                    allStops = if (stops.isNotEmpty()) stops else state.allStops,
                    buses = enriched.buses,
                    busesById = enriched.busesById,
                    selection = refreshedSelection,
                )
            } else {
                state.copy(
                    allRoutes = if (routes.isNotEmpty()) routes else state.allRoutes,
                    allStops = if (stops.isNotEmpty()) stops else state.allStops,
                )
            }
        }
        if (enriched != null) {
            if (enriched.dirtyDelta.hasAnyChanges) {
                withPlatformLock(persistLock) {
                    pendingPersistBuffer.record(enriched.dirtyDelta)
                }
                persistDirtyLiveSnapshotAsync(force = false)
            }
            requestBusesGeoJsonRebuild()
        }
        if (_uiState.value.isSearchOpen) {
            recomputeSearchResults(triggerRemoteFetch = false)
        }
    }

    private suspend fun applySyncedYouBikeCatalogToUi() {
        if (!repository.hasCachedYouBikeCatalog()) return
        val syncedStations = repository.loadCachedYouBikeStations()
        if (syncedStations.isNotEmpty()) {
            youBikeCatalogReadyFlow.value = true
            val merged = liveAccumulator.mergeYouBikeCatalog(syncedStations)
            if (merged.youBikeChanged) {
                _youBikeStationsByNo.value = merged.youBikeByNo
                _uiState.update { state ->
                    val updatedSel = when (val sel = state.selection) {
                        is MapSelectionState.YouBikeSelected -> {
                            val refreshed = merged.youBikeByNo[sel.station.stationNo]
                            if (refreshed != null) MapSelectionState.YouBikeSelected(refreshed) else sel
                        }

                        else -> sel
                    }
                    state.copy(
                        youBikeStations = merged.youBikeStations,
                        youBikeStationCount = merged.youBikeStations.size,
                        selection = updatedSel,
                    )
                }
                requestYouBikeGeoJsonRebuild()
            }
        }
    }

    private suspend fun syncStaticBundle(forceRefresh: Boolean) {
        runCatching {
            repository.ensureStaticBundleLoaded(forceRefresh = forceRefresh)
        }.onSuccess {
            val routes = repository.getCachedRoutes()
            val stops = repository.getCachedStops()
            val clusters = repository.getCachedMapStopClusters()
            if (clusters.isNotEmpty()) {
                allMapStopClusters = clusters
                requestAllBusStopsGeoJsonRebuild()
            }
            val enriched = liveAccumulator.enrichBusesWithStaticRoutes(
                routesById = repository.getCachedRoutesById(),
                routesByPathAttr = repository.getCachedRoutesByPathAttr(),
            )
            _uiState.update { state ->
                if (enriched != null) {
                    val refreshedSelection = when (val sel = state.selection) {
                        is MapSelectionState.BusSelected -> {
                            val updatedBus = enriched.busesById[sel.bus.busId] ?: sel.bus
                            val updatedOverlay = sel.routeOverlay?.let { overlay ->
                                val overlayBus = enriched.busesById[overlay.bus.busId] ?: overlay.bus
                                if (overlayBus != overlay.bus) overlay.copy(bus = overlayBus) else overlay
                            }
                            sel.copy(bus = updatedBus, routeOverlay = updatedOverlay)
                        }
                        is MapSelectionState.RouteStopsOpen -> {
                            val updatedOverlay = sel.routeOverlay?.let { overlay ->
                                val overlayBus = enriched.busesById[overlay.bus.busId] ?: overlay.bus
                                if (overlayBus != overlay.bus) overlay.copy(bus = overlayBus) else overlay
                            }
                            val updatedPending = sel.pendingBus?.let { pending ->
                                enriched.busesById[pending.busId] ?: pending
                            }
                            sel.copy(routeOverlay = updatedOverlay, pendingBus = updatedPending)
                        }
                        else -> sel
                    }
                    state.copy(
                        allRoutes = routes,
                        allStops = stops,
                        buses = enriched.buses,
                        busesById = enriched.busesById,
                        selection = refreshedSelection,
                    )
                } else {
                    state.copy(allRoutes = routes, allStops = stops)
                }
            }
            if (enriched != null) {
                if (enriched.dirtyDelta.hasAnyChanges) {
                    withPlatformLock(persistLock) {
                        pendingPersistBuffer.record(enriched.dirtyDelta)
                    }
                    persistDirtyLiveSnapshotAsync(force = false)
                }
                requestBusesGeoJsonRebuild()
            }
            if (_uiState.value.isSearchOpen) {
                recomputeSearchResults(triggerRemoteFetch = false)
            }
        }
    }

    private suspend fun syncYouBikeStaticCatalog(forceRefresh: Boolean) {
        val syncedStations = runCatching {
            repository.ensureYouBikeStaticCatalogLoaded(forceRefresh = forceRefresh)
        }.getOrDefault(emptyList())
        if (syncedStations.isNotEmpty()) {
            youBikeCatalogReadyFlow.value = true
            val merged = liveAccumulator.mergeYouBikeCatalog(syncedStations)
            if (merged.youBikeChanged) {
                _youBikeStationsByNo.value = merged.youBikeByNo
                _uiState.update { state ->
                    val updatedSel = when (val sel = state.selection) {
                        is MapSelectionState.YouBikeSelected -> {
                            val refreshed = merged.youBikeByNo[sel.station.stationNo]
                            if (refreshed != null) MapSelectionState.YouBikeSelected(refreshed) else sel
                        }
                        else -> sel
                    }
                    state.copy(
                        youBikeStations = merged.youBikeStations,
                        youBikeStationCount = merged.youBikeStations.size,
                        selection = updatedSel,
                    )
                }
                requestYouBikeGeoJsonRebuild()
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
                    onlySelectedLine = false,
                    includeOtherBuses = state.isBusEnabled,
                    viewport = activeViewport,
                )
                lastBuiltViewport = activeViewport
                pendingBusGeoJsonFlush = false
                lastGestureBusRebuildMs = elapsedRealtimeMillis()
                _busesGeoJsonFlow.value = otherJson
                _highlightedBusesGeoJsonFlow.value = highlightedJson
            }
        }
    }

    private data class PrimaryRouteRenderKey(
        val routeLines: List<List<GeoPoint>>,
        val lineKey: String?,
        val goBack: String?,
        val stopServingLines: List<TaggedRoutePolyline>,
    )

    private data class OppositeRouteRenderKey(
        val oppositeRouteLines: List<List<GeoPoint>>,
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

    private data class PinnedRoutesRenderKey(
        val activeLineKey: String?,
        val activeStopLineKeys: Set<String>,
        val pinnedRoutesOverlays: Map<String, SelectedBusRouteOverlay>,
    )

    private fun observePinnedRoutesLineGeoJson() {
        viewModelScope.launch(Dispatchers.Default) {
            _uiState
                .map { state ->
                    PinnedRoutesRenderKey(
                        activeLineKey = state.activeLineKey,
                        activeStopLineKeys = state.activeStopLineKeys,
                        pinnedRoutesOverlays = state.pinnedRoutesOverlays,
                    )
                }
                .distinctUntilChanged()
                .collectLatest { key ->
                    val map = HashMap<String, List<List<GeoPoint>>>()
                    for ((lineKey, overlay) in key.pinnedRoutesOverlays) {
                        if (lineKey == key.activeLineKey || key.activeStopLineKeys.contains(lineKey)) {
                            continue
                        }
                        val combined = overlay.routeLines + overlay.oppositeRouteLines
                        if (combined.isNotEmpty()) {
                            map[lineKey] = combined
                        }
                    }
                    _pinnedRoutesLineGeoJsonFlow.value =
                        GeoJsonSerializer.buildMultiRoutesLineGeoJsonString(map)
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
                            shortEtaLabelProvider = { eta -> eta.shortMapLabel() },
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
                .collect {
                    if (isCameraMoving && _uiState.value.followingBusId == null && lastBuiltYouBikeViewport != null) {
                        pendingYouBikeGeoJsonFlush = true
                    } else {
                        requestYouBikeGeoJsonRebuild()
                    }
                }
        }

        viewModelScope.launch(Dispatchers.Default) {
            youBikeGeoJsonRebuildRequests.collect {
                val state = _uiState.value
                if (!state.isYouBikeEnabled || state.youBikeStations.isEmpty()) {
                    lastBuiltYouBikeViewport = null
                    pendingYouBikeGeoJsonFlush = false
                    _youBikeRenderFlow.value = YouBikeRenderPayload(
                        geoJson = EMPTY_FEATURE_COLLECTION_JSON,
                        renderedStations = emptyList(),
                        selectedStationNo = null,
                        isDarkTheme = state.isDarkTheme,
                    )
                    return@collect
                }
                val activeViewport = cameraViewport
                val selectedNo = state.selectedYouBikeStation?.stationNo
                val (json, renderedStations) = GeoJsonSerializer.buildYouBikeGeoJsonForViewport(
                    stations = state.youBikeStations,
                    selectedStationNo = selectedNo,
                    isDarkTheme = state.isDarkTheme,
                    viewport = activeViewport,
                )
                lastBuiltYouBikeViewport = activeViewport
                pendingYouBikeGeoJsonFlush = false
                lastGestureYouBikeRebuildMs = elapsedRealtimeMillis()
                _youBikeRenderFlow.value = YouBikeRenderPayload(
                    geoJson = json,
                    renderedStations = renderedStations,
                    selectedStationNo = selectedNo,
                    isDarkTheme = state.isDarkTheme,
                )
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

    private fun requestYouBikeGeoJsonRebuild() {
        youBikeGeoJsonRebuildRequests.tryEmit(Unit)
    }

    private fun observeAllBusStopsGeoJson() {
        viewModelScope.launch(Dispatchers.Default) {
            _uiState
                .map { state ->
                    state.isAllBusStopsEnabled to state.selectedStopGroup?.stopNameZh
                }
                .distinctUntilChanged()
                .collect {
                    requestAllBusStopsGeoJsonRebuild()
                }
        }

        viewModelScope.launch(Dispatchers.Default) {
            allBusStopsGeoJsonRebuildRequests.collect {
                val state = _uiState.value
                if (!state.isAllBusStopsEnabled) {
                    lastBuiltAllBusStopsViewport = null
                    pendingAllBusStopsGeoJsonFlush = false
                    _allBusStopsGeoJsonFlow.value = EMPTY_FEATURE_COLLECTION_JSON
                    return@collect
                }
                if (allMapStopClusters.isEmpty()) {
                    allMapStopClusters = runCatching { repository.getAllMapStopClusters() }
                        .getOrDefault(emptyList())
                }
                val activeViewport = cameraViewport
                val excludeName = state.selectedStopGroup?.stopNameZh
                val json = GeoJsonSerializer.buildAllBusStopsGeoJsonForViewport(
                    clusters = allMapStopClusters,
                    excludeStopNameZh = excludeName,
                    viewport = activeViewport,
                )
                lastBuiltAllBusStopsViewport = activeViewport
                pendingAllBusStopsGeoJsonFlush = false
                lastGestureAllBusStopsRebuildMs = elapsedRealtimeMillis()
                _allBusStopsGeoJsonFlow.value = json
            }
        }
    }

    private fun requestAllBusStopsGeoJsonRebuild() {
        allBusStopsGeoJsonRebuildRequests.tryEmit(Unit)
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
                val (styleJson, bundleStatus) = deps.mapStyleProvider.prepare3dStyleJson(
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
                        errorMessage = AppStrings.errorOfflineMapLoadFailed(err.message),
                    )
                }
            }
        }
    }

    private data class RawStructuralInputs(
        val isBusEnabled: Boolean,
        val isYouBikeEnabled: Boolean,
        val pinnedLineKeys: Set<String>,
        val pinnedBusIds: Set<String>,
        val followingBusId: String?,
        val activeLineKey: String?,
        val selectedBusId: String?,
        val selectedBusMainRouteId: Int?,
        val selectedRoute: SelectedBusRouteOverlay?,
        val selectedStopGroup: SelectedStopGroupOverlay?,
        val activeStopLineKeys: Set<String>,
    )

    private data class StructuralSubscribeKey(
        val enableBuses: Boolean,
        val enableYouBike: Boolean,
        val includeAllBuses: Boolean,
        val pinnedRouteIds: List<Int>,
        val pinnedBusIds: List<String>,
        val watchStopIds: List<Int>,
        val watchEtaRouteId: Int,
        val slimYouBike: Boolean,
    )

    private fun observeSettingsAndLiveStream() {
        viewModelScope.launch {
            settingsRepository.settings.collect { settings ->
                _themeModeFlow.value = settings.themeMode
                val effectiveDark =
                    resolveEffectiveDarkTheme(settings.themeMode, systemDarkMode ?: false)
                val themeChanged = effectiveDark != _uiState.value.isDarkTheme
                val prevBusEnabled = _uiState.value.isBusEnabled
                val prevAllStopsEnabled = _uiState.value.isAllBusStopsEnabled
                _uiState.update {
                    it.copy(
                        userLocationUpdateIntervalSeconds = settings.userLocationUpdateIntervalSeconds,
                        themeMode = settings.themeMode,
                        isDarkTheme = effectiveDark,
                        isBusEnabled = settings.isBusEnabled,
                        isAllBusStopsEnabled = settings.isAllBusStopsEnabled,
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
                if (prevAllStopsEnabled != settings.isAllBusStopsEnabled) {
                    requestAllBusStopsGeoJsonRebuild()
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

        // Build & push SubscribeFilter on structural changes (immediate) or viewport pans/zooms
        // (leading+trailing 80ms throttle via viewportFilterSignals)
        val structuralFlow = combine(
            _uiState.map { state ->
                val selBus = state.selectedBus
                RawStructuralInputs(
                    isBusEnabled = state.isBusEnabled,
                    isYouBikeEnabled = state.isYouBikeEnabled,
                    pinnedLineKeys = state.pinnedLineKeys,
                    pinnedBusIds = state.pinnedBusIds,
                    followingBusId = state.followingBusId,
                    activeLineKey = state.activeLineKey,
                    selectedBusId = selBus?.takeIf { !it.isInactiveRoutePlaceholder }?.busId,
                    selectedBusMainRouteId = selBus?.mainRouteId,
                    selectedRoute = state.selectedRoute,
                    selectedStopGroup = state.selectedStopGroup,
                    activeStopLineKeys = state.activeStopLineKeys,
                )
            }.distinctUntilChanged().map { raw ->
                val pinnedRouteIds = LinkedHashSet<Int>()
                for (lineKey in raw.pinnedLineKeys) {
                    lineKey.toIntOrNull()?.let { pinnedRouteIds.add(it) }
                }
                raw.activeLineKey?.toIntOrNull()?.let { pinnedRouteIds.add(it) }
                raw.selectedRoute?.bus?.mainRouteId?.let { pinnedRouteIds.add(it) }
                raw.selectedBusMainRouteId?.let { pinnedRouteIds.add(it) }
                for (lineKey in raw.activeStopLineKeys) {
                    lineKey.toIntOrNull()?.let { pinnedRouteIds.add(it) }
                }

                val pinnedBusIds = LinkedHashSet<String>()
                pinnedBusIds.addAll(raw.pinnedBusIds)
                raw.selectedBusId?.let { pinnedBusIds.add(it) }
                raw.followingBusId?.let { pinnedBusIds.add(it) }

                val watchStopIds = ArrayList<Int>()
                var watchEtaRouteId = 0
                val route = raw.selectedRoute
                val stopGroup = raw.selectedStopGroup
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

                StructuralSubscribeKey(
                    enableBuses = raw.isBusEnabled || pinnedRouteIds.isNotEmpty() || pinnedBusIds.isNotEmpty(),
                    enableYouBike = raw.isYouBikeEnabled,
                    includeAllBuses = raw.isBusEnabled,
                    pinnedRouteIds = pinnedRouteIds.sorted(),
                    pinnedBusIds = pinnedBusIds.sorted(),
                    watchStopIds = watchStopIds.distinct().sorted(),
                    watchEtaRouteId = watchEtaRouteId,
                    slimYouBike = false,
                )
            }.distinctUntilChanged(),
            youBikeCatalogReadyFlow,
        ) { baseKey, catalogReady ->
            baseKey.copy(slimYouBike = catalogReady && repository.hasCachedYouBikeCatalog())
        }.distinctUntilChanged()

        viewModelScope.launch(Dispatchers.Default) {
            combine(
                structuralFlow,
                viewportFilterSignals,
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
                    slim_youbike = structural.slimYouBike,
                    retain_viewport_cache = true,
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
                                    errorMessage = AppStrings.errorBusUpdateFailed(event.message),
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
                            retainCache = true,
                        ) ?: return@collect
                        applyLiveStateToUi(applied, fromDiskCache = false)
                    }
                }
            }
        }
    }

    private fun applyLiveStateToUi(
        applied: AppliedLiveState,
        fromDiskCache: Boolean = false,
    ) {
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
            val effectiveRouteCounts =
                if (applied.routeActiveCountsChanged || state.routeActiveCounts.isEmpty()) {
                    applied.routeActiveCounts
                } else {
                    state.routeActiveCounts
                }
            val sameLineCount = resolveSameLineBusCount(
                lineKey = activeLineKey,
                buses = applied.buses,
                routeActiveCounts = effectiveRouteCounts,
            )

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
                AppStrings.statusLastUpdatedBuses(
                    timeText = applied.busUpdateTime,
                    totalActiveBuses = displayCount,
                )
            } else {
                state.lastUpdatedText
            }

            state.copy(
                isLoading = false,
                isRefreshing = fromDiskCache && state.isRefreshing,
                buses = applied.buses,
                busesById = applied.busesById,
                totalActiveBuses = if (applied.totalActiveBuses > 0) {
                    applied.totalActiveBuses
                } else {
                    state.totalActiveBuses
                },
                routeActiveCounts = effectiveRouteCounts,
                allRoutes = if (allRoutes.isNotEmpty()) allRoutes else state.allRoutes,
                selection = updatedSelection,
                sameLineBusCount = sameLineCount,
                selectedRouteEtas = updatedEtas,
                youBikeStations = if (applied.youBikeChanged) applied.youBikeStations else state.youBikeStations,
                youBikeStationCount = if (applied.youBikeChanged) applied.youBikeStations.size else state.youBikeStationCount,
                lastUpdatedText = updatedTimeText,
                errorMessage = if (fromDiskCache) state.errorMessage else null,
            )
        }

        if (_uiState.value.isSearchOpen && (applied.busesChanged || applied.routeActiveCountsChanged)) {
            recomputeSearchResults(triggerRemoteFetch = false)
        }

        if (applied.busesChanged) {
            val currentSnap = _uiState.value
            if (fromDiskCache) {
                requestBusesGeoJsonRebuild()
            } else {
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
                    isCameraMovingProvider = { isCameraMoving },
                    onDeferredDuringCameraMove = {
                        pendingBusGeoJsonFlush = true
                    },
                )
            }
        }

        if (!fromDiskCache) {
            if (applied.dirtyDelta.hasAnyChanges) {
                withPlatformLock(persistLock) {
                    pendingPersistBuffer.record(applied.dirtyDelta)
                }
                persistDirtyLiveSnapshotAsync(force = false)
            }

            if (applied.hasUnknownYouBikeStation) {
                val now = elapsedRealtimeMillis()
                if (now - lastUnknownYouBikeResyncMs >= UNKNOWN_YOUBIKE_RESYNC_COOLDOWN_MS) {
                    lastUnknownYouBikeResyncMs = now
                    viewModelScope.launch(ioDispatcher) {
                        syncYouBikeStaticCatalog(forceRefresh = true)
                    }
                }
            }

            if (applied.hasUnknownBusRoute) {
                val now = elapsedRealtimeMillis()
                if (now - lastUnknownBusRouteResyncMs >= UNKNOWN_BUS_ROUTE_RESYNC_COOLDOWN_MS) {
                    lastUnknownBusRouteResyncMs = now
                    val shouldForceRefresh = repository.getCachedRoutesById().isNotEmpty()
                    viewModelScope.launch(ioDispatcher) {
                        syncStaticBundle(forceRefresh = shouldForceRefresh)
                    }
                }
            }
        }
    }

    private fun persistDirtyLiveSnapshotAsync(force: Boolean) {
        val batch = withPlatformLock(persistLock) {
            if (!pendingPersistBuffer.hasPendingChanges()) return@withPlatformLock null
            val now = elapsedRealtimeMillis()
            if (!force && (now - lastPersistElapsedMs) < PERSIST_THROTTLE_MS) return@withPlatformLock null
            if (persistJob?.isActive == true && !force) return@withPlatformLock null
            lastPersistElapsedMs = now
            pendingPersistBuffer.drain()
        } ?: return

        val state = _uiState.value
        val busesById = state.busesById
        val youBikeByNo = _youBikeStationsByNo.value
        val countsById = state.routeActiveCounts

        val fullBuses = if (batch.fullBusReplace) state.buses else emptyList()
        val busUpserts = if (!batch.fullBusReplace && batch.busUpsertIds.isNotEmpty()) {
            ArrayList<BusInfo>(batch.busUpsertIds.size).apply {
                for (id in batch.busUpsertIds) {
                    val bus = busesById[id]
                    if (bus != null && !bus.isInactiveRoutePlaceholder) {
                        add(bus)
                    }
                }
            }
        } else {
            emptyList()
        }

        val fullYouBike = if (batch.fullYouBikeReplace) state.youBikeStations else emptyList()
        val youBikeFullUpserts = if (!batch.fullYouBikeReplace && batch.youBikeFullUpsertNos.isNotEmpty()) {
            ArrayList<YouBikeStation>(batch.youBikeFullUpsertNos.size).apply {
                for (no in batch.youBikeFullUpsertNos) {
                    youBikeByNo[no]?.let { add(it) }
                }
            }
        } else {
            emptyList()
        }
        val youBikeAvailUpserts = if (!batch.fullYouBikeReplace && batch.youBikeAvailabilityUpsertNos.isNotEmpty()) {
            ArrayList<YouBikeStation>(batch.youBikeAvailabilityUpsertNos.size).apply {
                for (no in batch.youBikeAvailabilityUpsertNos) {
                    youBikeByNo[no]?.let { add(it) }
                }
            }
        } else {
            emptyList()
        }

        val fullCounts = if (batch.fullRouteCountsReplace) countsById else emptyMap()
        val routeCountUpserts = if (!batch.fullRouteCountsReplace && batch.routeCountUpsertIds.isNotEmpty()) {
            ArrayList<RouteActiveCountInfo>(batch.routeCountUpsertIds.size).apply {
                for (id in batch.routeCountUpsertIds) {
                    countsById[id]?.let { add(it) }
                }
            }
        } else {
            emptyList()
        }

        val totalActive = state.totalActiveBuses
        val updateTime = state.lastUpdatedText.substringBefore(" ·").takeIf {
            it.isNotBlank() && it != AppStrings.LOADING_SHORT
        }.orEmpty()
        val persistMetadata = withPlatformLock(persistLock) {
            val changed = updateTime != lastPersistedUpdateTime || totalActive != lastPersistedTotalActiveBuses
            if (changed) {
                lastPersistedUpdateTime = updateTime
                lastPersistedTotalActiveBuses = totalActive
            }
            changed
        }

        persistJob = viewModelScope.launch(ioDispatcher) {
            repository.persistIncrementalLiveState(
                fullBusReplace = batch.fullBusReplace,
                fullBuses = fullBuses,
                busUpserts = busUpserts,
                busRemovedIds = batch.busRemovedIds,
                fullYouBikeReplace = batch.fullYouBikeReplace,
                fullYouBikeStations = fullYouBike,
                youBikeFullUpserts = youBikeFullUpserts,
                youBikeAvailabilityUpserts = youBikeAvailUpserts,
                youBikeRemovedNos = batch.youBikeRemovedNos,
                fullRouteCountsReplace = batch.fullRouteCountsReplace,
                fullRouteActiveCounts = fullCounts,
                routeCountUpserts = routeCountUpserts,
                routeCountRemovedIds = batch.routeCountRemovedIds,
                busUpdateTime = updateTime,
                totalActiveBuses = totalActive,
                persistMetadata = persistMetadata,
            )
        }
    }

    fun refreshNow() {
        _uiState.update { it.copy(isRefreshing = true) }
        liveStreamClient.requestForceRefresh()
        viewModelScope.launch(ioDispatcher) {
            syncStaticBundle(forceRefresh = true)
            runCatching { syncYouBikeStaticCatalog(forceRefresh = false) }
            delay(1_200L)
            _uiState.update { it.copy(isRefreshing = false) }
        }
    }

    // ---- Search Overlay Actions ----

    fun openSearch() {
        cachedRemoteSearchKey = null
        _uiState.update {
            it.copy(
                isSearchOpen = true,
                isPickingPassingStopFilter = false,
                addingToFavoriteGroupId = null,
            )
        }
        recomputeSearchResults(triggerRemoteFetch = true)
    }

    fun openSearchToAddToFavoriteGroup(groupId: String) {
        if (_uiState.value.favoriteGroups.none { it.id == groupId }) return
        cachedRemoteSearchKey = null
        _uiState.update {
            it.copy(
                isSearchOpen = true,
                isPickingPassingStopFilter = false,
                addingToFavoriteGroupId = groupId,
                searchFilterTab = SearchFilterTab.ALL,
                searchQuery = "",
            )
        }
        recomputeSearchResults(triggerRemoteFetch = true)
    }

    fun openPassingStopFilterSearch() {
        val currentStopSel = _uiState.value.selection as? MapSelectionState.StopSelected ?: return
        _uiState.update {
            it.copy(
                isSearchOpen = true,
                isPickingPassingStopFilter = true,
                addingToFavoriteGroupId = null,
                searchFilterTab = SearchFilterTab.STOPS,
                searchQuery = currentStopSel.passingStopFilter.orEmpty(),
            )
        }
        recomputeSearchResults()
    }

    fun closeSearch() {
        remoteSearchJob?.cancel()
        _uiState.update {
            it.copy(
                isSearchOpen = false,
                isPickingPassingStopFilter = false,
                addingToFavoriteGroupId = null,
                isSearchLoadingRemote = false,
            )
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        recomputeSearchResults(triggerRemoteFetch = true)
    }

    fun selectSearchFilterTab(tab: SearchFilterTab) {
        if (_uiState.value.isPickingPassingStopFilter) return
        if (_uiState.value.searchFilterTab == tab) return
        _uiState.update { it.copy(searchFilterTab = tab) }
        recomputeSearchResults(triggerRemoteFetch = true)
    }

    private fun recomputeSearchResults(triggerRemoteFetch: Boolean = true) {
        searchComputeJob?.cancel()
        val snapshotState = _uiState.value
        val query = snapshotState.searchQuery
        val trimmedQuery = query.trim()
        val isPickingPassingStop = snapshotState.isPickingPassingStopFilter
        val stopGroup = snapshotState.selectedStopGroup
        val tab = if (isPickingPassingStop) SearchFilterTab.STOPS else snapshotState.searchFilterTab
        val buses = snapshotState.buses
        val allRoutes = snapshotState.allRoutes
        val allStops = snapshotState.allStops
        val routeActiveCounts = snapshotState.routeActiveCounts
        val pinnedIds = snapshotState.pinnedBusIds
        val pinnedLines = snapshotState.pinnedLineKeys
        val cacheKey = trimmedQuery to tab
        val existingRemote = if (!isPickingPassingStop && cachedRemoteSearchKey == cacheKey) {
            cachedRemoteBuses
        } else {
            emptyList()
        }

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

            val mergedLocalBuses = if (isPickingPassingStop) {
                emptyList()
            } else if (existingRemote.isEmpty()) {
                buses
            } else {
                val byId = LinkedHashMap<String, BusInfo>(buses.size + existingRemote.size)
                for (b in buses) byId[b.busId] = b
                for (b in existingRemote) {
                    if (!byId.containsKey(b.busId)) {
                        byId[b.busId] = b
                    }
                }
                ArrayList(byId.values)
            }

            val computed = BusSearchEngine.search(
                query = query,
                tab = tab,
                liveBuses = mergedLocalBuses,
                allRoutes = if (isPickingPassingStop) emptyList() else allRoutes,
                allStops = effectiveStops,
                pinnedBusIds = pinnedIds,
                pinnedLineKeys = pinnedLines,
                routeActiveCounts = if (isPickingPassingStop) emptyMap() else routeActiveCounts,
                maxStops = if (isPickingPassingStop) 120 else 40,
            )
            _uiState.update { it.copy(searchResults = computed) }

            if (!triggerRemoteFetch) return@launch

            val wantsRemotePlates = !isPickingPassingStop && (
                tab == SearchFilterTab.PLATES ||
                    (trimmedQuery.isNotEmpty() && (
                        tab == SearchFilterTab.ALL ||
                            (computed.lines.isEmpty() && computed.stops.isEmpty())
                        ))
                )

            if (!wantsRemotePlates) {
                remoteSearchJob?.cancel()
                if (_uiState.value.isSearchLoadingRemote) {
                    _uiState.update { it.copy(isSearchLoadingRemote = false) }
                }
                return@launch
            }

            if (cachedRemoteSearchKey == cacheKey && cachedRemoteBuses.isNotEmpty()) {
                if (_uiState.value.isSearchLoadingRemote) {
                    _uiState.update { it.copy(isSearchLoadingRemote = false) }
                }
                return@launch
            }

            remoteSearchJob?.cancel()
            _uiState.update { it.copy(isSearchLoadingRemote = true) }
            val allowRouteMatch = (tab == SearchFilterTab.PLATES)
            val debounceMs = if (trimmedQuery.isEmpty()) 0L else 150L

            remoteSearchJob = viewModelScope.launch(Dispatchers.Default) {
                try {
                    if (debounceMs > 0L) delay(debounceMs)
                    val remoteBuses = runCatching {
                        repository.searchRemoteBusesByPlate(
                            query = trimmedQuery,
                            allowRouteMatch = allowRouteMatch,
                        )
                    }.getOrDefault(emptyList())

                    val latestState = _uiState.value
                    if (!latestState.isSearchOpen ||
                        latestState.isPickingPassingStopFilter ||
                        latestState.searchQuery.trim() != trimmedQuery ||
                        latestState.searchFilterTab != tab
                    ) {
                        return@launch
                    }

                    cachedRemoteSearchKey = cacheKey
                    cachedRemoteBuses = remoteBuses

                    val mergedById = LinkedHashMap<String, BusInfo>(latestState.buses.size + remoteBuses.size)
                    for (b in latestState.buses) mergedById[b.busId] = b
                    for (b in remoteBuses) {
                        if (!mergedById.containsKey(b.busId)) {
                            mergedById[b.busId] = b
                        }
                    }

                    val mergedComputed = BusSearchEngine.search(
                        query = latestState.searchQuery,
                        tab = tab,
                        liveBuses = ArrayList(mergedById.values),
                        allRoutes = latestState.allRoutes,
                        allStops = effectiveStops,
                        pinnedBusIds = latestState.pinnedBusIds,
                        pinnedLineKeys = latestState.pinnedLineKeys,
                        routeActiveCounts = latestState.routeActiveCounts,
                        maxStops = 40,
                    )
                    _uiState.update {
                        it.copy(
                            searchResults = mergedComputed,
                            isSearchLoadingRemote = false,
                        )
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } finally {
                    val cur = _uiState.value
                    if (cur.searchQuery.trim() == trimmedQuery && cur.searchFilterTab == tab) {
                        _uiState.update { it.copy(isSearchLoadingRemote = false) }
                    }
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
        val matchingRoute = state.allRoutes.firstOrNull {
            it.id == mainRouteIdHint || it.id.toString() == lineKey || it.nameZh == lineKey
        }
        val sampleBusAny = state.buses.firstOrNull { it.lineKey == lineKey }
        val mainRouteId =
            mainRouteIdHint ?: matchingRoute?.id ?: sampleBusAny?.mainRouteId ?: lineKey.toIntOrNull()
        val cityCounts = mainRouteId?.let { state.routeActiveCounts[it] }
        val goCount = maxOf(
            state.buses.count { it.lineKey == lineKey && it.goBack == "0" },
            cityCounts?.goCount ?: 0,
        )
        val backCount = maxOf(
            state.buses.count { it.lineKey == lineKey && it.goBack == "1" },
            cityCounts?.backCount ?: 0,
        )
        val goBack = preferredGoBack ?: if (goCount == 0 && backCount > 0) "1" else "0"
        val sameLineCount = resolveSameLineBusCount(
            lineKey = lineKey,
            buses = state.buses,
            routeActiveCounts = state.routeActiveCounts,
        )
        val sampleBus = state.buses.firstOrNull {
            it.lineKey == lineKey && it.goBack == goBack
        } ?: sampleBusAny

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
                latitude = MapDefaults.TAIPEI_MAIN_STATION_LAT,
                longitude = MapDefaults.TAIPEI_MAIN_STATION_LON,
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
        val currentState = _uiState.value
        val wasInLiveMap = currentState.busesById.containsKey(busId)
        val bus = currentState.busesById[busId]
            ?: currentState.searchResults.buses.firstOrNull { it.busId == busId }
            ?: cachedRemoteBuses.firstOrNull { it.busId == busId }
            ?: return

        // If this bus came from citywide remote search outside the current viewport,
        // seed it into the live accumulator immediately so it renders at 0ms while WS subscribes.
        val seededState = if (!wasInLiveMap && !bus.isInactiveRoutePlaceholder) {
            liveAccumulator.seedBus(bus)
        } else {
            null
        }

        val currentSelection = currentState.selection
        if (currentSelection !is MapSelectionState.BusSelected || currentSelection.bus.busId != busId) {
            pushCurrentSelectionToBackStack()
        }
        val effectiveBuses = seededState?.buses ?: currentState.buses
        val sameLineCount = resolveSameLineBusCount(
            lineKey = bus.lineKey,
            buses = effectiveBuses,
            routeActiveCounts = currentState.routeActiveCounts,
        )
        val keepFollowing = if (currentState.followingBusId != null) bus.busId else null
        if (keepFollowing != null) {
            poseInterpolator.updateFollowedBusPoseImmediate(bus)
        } else {
            poseInterpolator.clearFollowedBusPose()
        }

        _uiState.update {
            it.copy(
                buses = seededState?.buses ?: it.buses,
                busesById = seededState?.busesById ?: it.busesById,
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

    fun onMapAllBusStopClicked(stopId: Int, stopNameZh: String? = null) {
        if (stopId <= 0) return
        openStopInfoCard(
            stopId = stopId,
            fallbackNameZh = stopNameZh,
        )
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
                sameLineBusCount = 0,
                selectedRouteEtas = emptyMap(),
                selectedStopId = null,
                isRouteLoading = false,
                followingBusId = null,
            )
        }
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

    fun toggleBusEnabled() {
        setBusEnabled(!_uiState.value.isBusEnabled)
    }

    fun setBusEnabled(enabled: Boolean) {
        settingsRepository.setBusEnabled(enabled)
        _uiState.update { it.copy(isBusEnabled = enabled) }
        requestBusesGeoJsonRebuild()
    }

    fun toggleAllBusStopsEnabled() {
        setAllBusStopsEnabled(!_uiState.value.isAllBusStopsEnabled)
    }

    fun setAllBusStopsEnabled(enabled: Boolean) {
        settingsRepository.setAllBusStopsEnabled(enabled)
        _uiState.update { it.copy(isAllBusStopsEnabled = enabled) }
        requestAllBusStopsGeoJsonRebuild()
    }

    // ---- Collections: Pinned & Favorite Groups ----

    fun openCollections(initialTab: Int? = null) {
        val state = _uiState.value
        val hasPinned = state.pinnedLineKeys.isNotEmpty() || state.pinnedBusIds.isNotEmpty()
        val tab = initialTab ?: if (hasPinned) 0 else 1
        _uiState.update {
            it.copy(
                isCollectionsOpen = true,
                collectionsInitialTab = tab,
                isSearchOpen = false,
                isSettingsOpen = false,
            )
        }
    }

    fun closeCollections() {
        _uiState.update {
            it.copy(
                isCollectionsOpen = false,
                favoritePickerItem = null,
            )
        }
    }

    fun openFavoritePicker(item: FavoriteItem) {
        _uiState.update { it.copy(favoritePickerItem = item) }
    }

    fun closeFavoritePicker() {
        _uiState.update { it.copy(favoritePickerItem = null) }
    }

    private fun persistFavoriteGroups(groups: List<FavoriteGroup>) {
        _uiState.update { it.copy(favoriteGroups = groups) }
        settingsRepository.setFavoriteGroupsJson(FavoriteGroupsCodec.encode(groups))
    }

    fun createFavoriteGroup(name: String): String? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return null
        val newId = "grp_${currentTimeMillis()}_${_uiState.value.favoriteGroups.size + 1}"
        val updated = _uiState.value.favoriteGroups + FavoriteGroup(
            id = newId,
            name = trimmed,
            items = emptyList(),
        )
        persistFavoriteGroups(updated)
        return newId
    }

    fun renameFavoriteGroup(groupId: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        val updated = _uiState.value.favoriteGroups.map { group ->
            if (group.id == groupId) group.copy(name = trimmed) else group
        }
        persistFavoriteGroups(updated)
    }

    fun deleteFavoriteGroup(groupId: String) {
        val updated = _uiState.value.favoriteGroups.filterNot { it.id == groupId }
        persistFavoriteGroups(updated)
    }

    fun toggleItemInFavoriteGroup(groupId: String, item: FavoriteItem) {
        val targetUniqueId = item.uniqueId
        val updated = _uiState.value.favoriteGroups.map { group ->
            if (group.id != groupId) {
                group
            } else {
                val exists = group.items.any { it.uniqueId == targetUniqueId }
                val nextItems = if (exists) {
                    group.items.filterNot { it.uniqueId == targetUniqueId }
                } else {
                    group.items + item
                }
                group.copy(items = nextItems)
            }
        }
        persistFavoriteGroups(updated)
    }

    fun removeItemFromFavoriteGroup(groupId: String, uniqueId: String) {
        val updated = _uiState.value.favoriteGroups.map { group ->
            if (group.id == groupId) {
                group.copy(items = group.items.filterNot { it.uniqueId == uniqueId })
            } else {
                group
            }
        }
        persistFavoriteGroups(updated)
    }

    fun togglePinFavoriteGroup(groupId: String) {
        val state = _uiState.value
        val group = state.favoriteGroups.firstOrNull { it.id == groupId } ?: return
        val lineKeys = group.items.filter { it.type == FavoriteItemType.LINE }.map { it.key }
        val busIds = group.items.filter { it.type == FavoriteItemType.BUS }.map { it.key }
        if (lineKeys.isEmpty() && busIds.isEmpty()) return

        val shouldUnpin = group.isFullyPinned(state.pinnedLineKeys, state.pinnedBusIds)
        val missingOverlaysToLoad = ArrayList<String>()

        var nextPinnedLines: Set<String> = emptySet()
        var nextPinnedBuses: Set<String> = emptySet()
        _uiState.update { current ->
            val lines = LinkedHashSet(current.pinnedLineKeys)
            val buses = LinkedHashSet(current.pinnedBusIds)
            var overlays = current.pinnedRoutesOverlays
            if (shouldUnpin) {
                lines.removeAll(lineKeys.toSet())
                buses.removeAll(busIds.toSet())
                overlays = overlays - lineKeys.toSet()
            } else {
                for (lk in lineKeys) {
                    lines.add(lk)
                    if (!overlays.containsKey(lk)) {
                        val activeOverlay = current.selectedRoute?.takeIf { it.bus.lineKey == lk }
                        if (activeOverlay != null) {
                            overlays = overlays + (lk to activeOverlay)
                        } else {
                            missingOverlaysToLoad.add(lk)
                        }
                    }
                }
                buses.addAll(busIds)
            }
            nextPinnedLines = lines.toSet()
            nextPinnedBuses = buses.toSet()
            current.copy(
                pinnedLineKeys = nextPinnedLines,
                pinnedBusIds = nextPinnedBuses,
                pinnedRoutesOverlays = overlays,
            )
        }
        settingsRepository.setPinnedLineKeys(nextPinnedLines)
        settingsRepository.setPinnedBusIds(nextPinnedBuses)
        requestBusesGeoJsonRebuild()
        if (_uiState.value.isSearchOpen) {
            recomputeSearchResults()
        }

        if (missingOverlaysToLoad.isNotEmpty()) {
            viewModelScope.launch {
                val snapshot = _uiState.value
                for (lk in missingOverlaysToLoad) {
                    val sampleBus = snapshot.buses.firstOrNull { it.lineKey == lk }
                    val mainRouteId = sampleBus?.mainRouteId ?: lk.toIntOrNull()
                    ?: snapshot.allRoutes.firstOrNull { it.nameZh == lk }?.id
                    val overlay = resolveRouteOverlayForLineKey(
                        lineKey = lk,
                        mainRouteId = mainRouteId,
                        goBack = "0",
                        sampleBus = sampleBus,
                    )
                    if (overlay != null) {
                        _uiState.update { curr ->
                            if (curr.pinnedLineKeys.contains(lk)) {
                                curr.copy(pinnedRoutesOverlays = curr.pinnedRoutesOverlays + (lk to overlay))
                            } else {
                                curr
                            }
                        }
                    }
                }
            }
        }
    }

    fun openFavoriteItemOnMap(item: FavoriteItem) {
        closeCollections()
        when (item.type) {
            FavoriteItemType.LINE -> {
                selectPinnedLineFromTopBar(item.key)
            }

            FavoriteItemType.BUS -> {
                selectBusById(busId = item.key, moveCamera = true)
            }

            FavoriteItemType.STOP -> {
                val fallbackStop = _uiState.value.allStops.firstOrNull { it.stopNameZh == item.key }
                val stopId = item.stopId ?: fallbackStop?.representativeStopId ?: return
                val latLon = if (item.latitude != null && item.longitude != null) {
                    item.latitude to item.longitude
                } else if (fallbackStop != null) {
                    fallbackStop.latitude to fallbackStop.longitude
                } else {
                    null
                }
                openStopInfoCard(
                    stopId = stopId,
                    fallbackNameZh = item.label.ifBlank { item.key },
                    moveCameraToLatLon = latLon,
                )
            }
        }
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
            val (_, status) = deps.mapStyleProvider.prepare3dStyleJson(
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

    fun setUserLocationUpdateIntervalSeconds(seconds: Int) {
        settingsRepository.setUserLocationUpdateIntervalSeconds(seconds)
    }

    fun startManualTileUpdate(tier: OfflineMapTier = OfflineMapTier.TAIWAN_STANDARD) {
        if (!supportsOfflineTileManagement) return
        if (_uiState.value.tileUpdateProgress.isUpdating) return
        tileUpdateJob?.cancel()
        tileUpdateJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    tileUpdateProgress = TileUpdateProgressState(
                        isUpdating = true,
                        completedTiles = 0,
                        totalTiles = 0,
                        statusMessage = AppStrings.TILES_UPDATE_CONNECTING,
                        isError = false,
                    ),
                )
            }

            runCatching {
                deps.mapStyleProvider.downloadOfflineTaiwanTiles(
                    tier = tier,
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
                val now = currentTimeMillis()
                settingsRepository.recordCustomTilesUpdated(updatedFileName, now)
                val (styleJson, status) = deps.mapStyleProvider.prepare3dStyleJson(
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
                            statusMessage = AppStrings.TILES_UPDATE_COMPLETED,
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
                                statusMessage = AppStrings.TILES_UPDATE_CANCELLED,
                                isError = false,
                            ),
                        )
                    }
                } else {
                    _uiState.update { state ->
                        state.copy(
                            tileUpdateProgress = TileUpdateProgressState(
                                isUpdating = false,
                                statusMessage = AppStrings.tilesUpdateFailed(err.message),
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

    fun deleteOfflineMap() {
        if (!supportsOfflineTileManagement) return
        if (_uiState.value.tileUpdateProgress.isUpdating) return
        viewModelScope.launch {
            deps.mapStyleProvider.deleteCustomUpdatedTiles()
            settingsRepository.clearCustomTilesToBundled()
            val (styleJson, status) = deps.mapStyleProvider.prepare3dStyleJson(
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
                        statusMessage = AppStrings.TILES_DELETED_TO_STREAMING,
                        isError = false,
                    ),
                )
            }
        }
    }

    fun clearStreamedTileCache() {
        if (!supportsOfflineTileManagement) return
        if (_uiState.value.tileUpdateProgress.isUpdating) return
        viewModelScope.launch {
            deps.mapStyleProvider.clearStreamedTileCache()
            val (_, status) = deps.mapStyleProvider.prepare3dStyleJson(
                settings = settingsRepository.settings.value,
                isDarkTheme = _uiState.value.isDarkTheme,
            )
            _uiState.update { state ->
                state.copy(
                    tileBundleStatus = status,
                    tileUpdateProgress = TileUpdateProgressState(
                        isUpdating = false,
                        statusMessage = AppStrings.TILES_CACHE_CLEARED,
                        isError = false,
                    ),
                )
            }
        }
    }

    // ---- In-App Update (Android GitHub Releases) ----

    fun checkForAppUpdate(isUserInitiated: Boolean) {
        if (!supportsInAppUpdate) return
        if (appUpdateCheckJob?.isActive == true || appUpdateDownloadJob?.isActive == true) return
        appUpdateCheckJob = viewModelScope.launch {
            val currentStatus = _uiState.value.appUpdateState.status
            if (isUserInitiated || currentStatus is AppUpdateStatus.Idle) {
                _uiState.update { state ->
                    state.copy(
                        appUpdateState = state.appUpdateState.copy(
                            status = AppUpdateStatus.Checking,
                        ),
                    )
                }
            }

            when (val result = deps.appUpdater.checkForUpdate(deps.appVersionName)) {
                is AppUpdateCheckResult.UpdateAvailable -> {
                    val info = result.info
                    _uiState.update { state ->
                        val shouldShow = isUserInitiated ||
                                info.tagName != state.appUpdateState.dismissedVersionTag
                        state.copy(
                            appUpdateState = state.appUpdateState.copy(
                                status = AppUpdateStatus.UpdateAvailable(info),
                                showDialog = shouldShow || state.appUpdateState.showDialog,
                            ),
                        )
                    }
                }

                AppUpdateCheckResult.UpToDate -> {
                    _uiState.update { state ->
                        state.copy(
                            appUpdateState = state.appUpdateState.copy(
                                status = if (isUserInitiated) {
                                    AppUpdateStatus.UpToDate(currentTimeMillis())
                                } else {
                                    AppUpdateStatus.Idle
                                },
                                showDialog = false,
                            ),
                        )
                    }
                }

                is AppUpdateCheckResult.Failed -> {
                    _uiState.update { state ->
                        state.copy(
                            appUpdateState = state.appUpdateState.copy(
                                status = if (isUserInitiated) {
                                    AppUpdateStatus.Error(result.message)
                                } else {
                                    AppUpdateStatus.Idle
                                },
                            ),
                        )
                    }
                }
            }
        }
    }

    fun openAppUpdateDialog() {
        if (!supportsInAppUpdate) return
        _uiState.update { state ->
            state.copy(
                appUpdateState = state.appUpdateState.copy(showDialog = true),
            )
        }
    }

    fun dismissAppUpdateDialog() {
        _uiState.update { state ->
            val current = state.appUpdateState
            val dismissedTag = when (val s = current.status) {
                is AppUpdateStatus.UpdateAvailable -> s.info.tagName
                else -> current.dismissedVersionTag
            }
            state.copy(
                appUpdateState = current.copy(
                    showDialog = false,
                    dismissedVersionTag = dismissedTag,
                ),
            )
        }
    }

    fun startAppUpdateDownload() {
        if (!supportsInAppUpdate) return
        val info = when (val s = _uiState.value.appUpdateState.status) {
            is AppUpdateStatus.UpdateAvailable -> s.info
            is AppUpdateStatus.Error -> s.info
            else -> null
        } ?: return
        if (appUpdateDownloadJob?.isActive == true) return

        appUpdateDownloadJob = viewModelScope.launch {
            _uiState.update { state ->
                state.copy(
                    appUpdateState = state.appUpdateState.copy(
                        status = AppUpdateStatus.Downloading(
                            info = info,
                            bytesDownloaded = 0L,
                            totalBytes = info.apkSizeBytes,
                        ),
                        showDialog = true,
                    ),
                )
            }

            runCatching {
                deps.appUpdater.downloadUpdateApk(
                    info = info,
                    onProgress = { downloaded, total ->
                        _uiState.update { state ->
                            state.copy(
                                appUpdateState = state.appUpdateState.copy(
                                    status = AppUpdateStatus.Downloading(
                                        info = info,
                                        bytesDownloaded = downloaded,
                                        totalBytes = total,
                                    ),
                                ),
                            )
                        }
                    },
                )
            }.onSuccess { localPath ->
                if (deps.appUpdater.canRequestPackageInstalls()) {
                    _uiState.update { state ->
                        state.copy(
                            appUpdateState = state.appUpdateState.copy(
                                status = AppUpdateStatus.ReadyToInstall(info, localPath),
                                showDialog = true,
                            ),
                        )
                    }
                    deps.appUpdater.launchApkInstaller(localPath)
                } else {
                    _uiState.update { state ->
                        state.copy(
                            appUpdateState = state.appUpdateState.copy(
                                status = AppUpdateStatus.NeedsInstallPermission(info, localPath),
                                showDialog = true,
                            ),
                        )
                    }
                }
            }.onFailure { err ->
                if (err is CancellationException) {
                    _uiState.update { state ->
                        state.copy(
                            appUpdateState = state.appUpdateState.copy(
                                status = AppUpdateStatus.UpdateAvailable(info),
                                showDialog = true,
                            ),
                        )
                    }
                } else {
                    _uiState.update { state ->
                        state.copy(
                            appUpdateState = state.appUpdateState.copy(
                                status = AppUpdateStatus.Error(
                                    message = err.message ?: AppStrings.ERROR_NETWORK_GENERIC,
                                    info = info,
                                ),
                                showDialog = true,
                            ),
                        )
                    }
                }
            }
        }
    }

    fun cancelAppUpdateDownload() {
        appUpdateDownloadJob?.cancel()
    }

    fun openInstallPermissionSettings() {
        if (!supportsInAppUpdate) return
        deps.appUpdater.openInstallPermissionSettings()
    }

    fun retryInstallDownloadedApk() {
        if (!supportsInAppUpdate) return
        val path = when (val status = _uiState.value.appUpdateState.status) {
            is AppUpdateStatus.ReadyToInstall -> status.localFilePath
            is AppUpdateStatus.NeedsInstallPermission -> status.localFilePath
            else -> return
        }
        if (deps.appUpdater.canRequestPackageInstalls()) {
            deps.appUpdater.launchApkInstaller(path)
        } else {
            deps.appUpdater.openInstallPermissionSettings()
        }
    }

    fun openAppUpdateReleasePage(url: String) {
        if (!supportsInAppUpdate) return
        deps.appUpdater.openReleasePage(url)
    }

    // ---- 7-Day Arrival History Screen Actions ----

    fun openArrivalHistory(
        mode: ArrivalHistoryMode = ArrivalHistoryMode.BUS,
        preselectedBusId: String? = null,
        preselectedStopName: String? = null,
        preselectedClusterCode: String? = null,
    ) {
        _uiState.update { state ->
            state.copy(
                isArrivalHistoryOpen = true,
                isSettingsOpen = false,
                isCollectionsOpen = false,
                isSearchOpen = false,
                arrivalHistory = state.arrivalHistory.copy(
                    mode = mode,
                    query = "",
                    selectedBusId = null,
                    selectedStopName = null,
                    selectedClusterCode = null,
                    stationClusters = emptyList(),
                    selectedRouteId = null,
                    availableRoutes = emptyList(),
                    selectedDayIndex = 0,
                    events = emptyList(),
                    hasMore = false,
                    nextBeforeMs = null,
                    errorMessage = null,
                    suggestErrorMessage = null,
                ),
            )
        }
        when {
            !preselectedBusId.isNullOrBlank() -> selectArrivalHistoryBus(preselectedBusId)
            !preselectedStopName.isNullOrBlank() -> selectArrivalHistoryStation(
                stopNameZh = preselectedStopName,
                preferredClusterCode = preselectedClusterCode,
            )

            mode == ArrivalHistoryMode.BUS -> loadArrivalHistoryBusSuggestions("")
        }
    }

    fun closeArrivalHistory() {
        arrivalHistoryLoadJob?.cancel()
        arrivalHistorySuggestJob?.cancel()
        _uiState.update { it.copy(isArrivalHistoryOpen = false) }
    }

    fun selectArrivalHistoryMode(mode: ArrivalHistoryMode) {
        val current = _uiState.value.arrivalHistory
        if (current.mode == mode) return
        arrivalHistoryLoadJob?.cancel()
        arrivalHistorySuggestJob?.cancel()
        _uiState.update { state ->
            state.copy(
                arrivalHistory = ArrivalHistoryUiState(
                    mode = mode,
                    retentionDays = current.retentionDays,
                ),
            )
        }
        if (mode == ArrivalHistoryMode.BUS) {
            loadArrivalHistoryBusSuggestions("")
        }
    }

    fun updateArrivalHistoryQuery(query: String) {
        _uiState.update { state ->
            state.copy(arrivalHistory = state.arrivalHistory.copy(query = query))
        }
        if (_uiState.value.arrivalHistory.mode == ArrivalHistoryMode.BUS) {
            loadArrivalHistoryBusSuggestions(query)
        }
    }

    fun clearArrivalHistoryTarget() {
        arrivalHistoryLoadJob?.cancel()
        val mode = _uiState.value.arrivalHistory.mode
        _uiState.update { state ->
            state.copy(
                arrivalHistory = state.arrivalHistory.copy(
                    query = "",
                    selectedBusId = null,
                    selectedStopName = null,
                    selectedClusterCode = null,
                    stationClusters = emptyList(),
                    selectedRouteId = null,
                    availableRoutes = emptyList(),
                    selectedDayIndex = 0,
                    events = emptyList(),
                    hasMore = false,
                    nextBeforeMs = null,
                    errorMessage = null,
                    suggestErrorMessage = null,
                ),
            )
        }
        if (mode == ArrivalHistoryMode.BUS) {
            loadArrivalHistoryBusSuggestions("")
        }
    }

    fun retryArrivalHistoryBusSuggestions() {
        loadArrivalHistoryBusSuggestions(_uiState.value.arrivalHistory.query)
    }

    private fun loadArrivalHistoryBusSuggestions(query: String) {
        arrivalHistorySuggestJob?.cancel()
        arrivalHistorySuggestJob = viewModelScope.launch {
            if (query.isNotBlank()) delay(220L)
            _uiState.update { state ->
                state.copy(
                    arrivalHistory = state.arrivalHistory.copy(
                        isSuggestLoading = true,
                        suggestErrorMessage = null,
                    ),
                )
            }
            runCatching {
                repository.suggestHistoryBuses(query = query, limit = 25)
            }.onSuccess { suggestions ->
                _uiState.update { state ->
                    state.copy(
                        arrivalHistory = state.arrivalHistory.copy(
                            busSuggestions = suggestions,
                            isSuggestLoading = false,
                            suggestErrorMessage = null,
                        ),
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.update { state ->
                    state.copy(
                        arrivalHistory = state.arrivalHistory.copy(
                            busSuggestions = emptyList(),
                            isSuggestLoading = false,
                            suggestErrorMessage = err.message ?: AppStrings.ERROR_NETWORK_GENERIC,
                        ),
                    )
                }
            }
        }
    }

    fun selectArrivalHistoryBus(busId: String) {
        val trimmed = busId.trim()
        if (trimmed.isEmpty()) return
        arrivalHistorySuggestJob?.cancel()
        _uiState.update { state ->
            state.copy(
                arrivalHistory = state.arrivalHistory.copy(
                    mode = ArrivalHistoryMode.BUS,
                    selectedBusId = trimmed,
                    selectedStopName = null,
                    selectedClusterCode = null,
                    stationClusters = emptyList(),
                    selectedRouteId = null,
                    availableRoutes = emptyList(),
                    selectedDayIndex = 0,
                    events = emptyList(),
                    hasMore = false,
                    nextBeforeMs = null,
                    errorMessage = null,
                ),
            )
        }
        loadArrivalHistoryPage(append = false)
    }

    fun selectArrivalHistoryStation(
        stopNameZh: String,
        preferredClusterCode: String? = null,
    ) {
        val trimmed = stopNameZh.trim()
        if (trimmed.isEmpty()) return
        arrivalHistorySuggestJob?.cancel()
        arrivalHistoryLoadJob?.cancel()
        _uiState.update { state ->
            state.copy(
                arrivalHistory = state.arrivalHistory.copy(
                    mode = ArrivalHistoryMode.STATION,
                    selectedBusId = null,
                    selectedStopName = trimmed,
                    selectedClusterCode = preferredClusterCode,
                    stationClusters = emptyList(),
                    selectedRouteId = null,
                    availableRoutes = emptyList(),
                    selectedDayIndex = 0,
                    events = emptyList(),
                    hasMore = false,
                    nextBeforeMs = null,
                    errorMessage = null,
                    isLoading = true,
                ),
            )
        }
        arrivalHistoryLoadJob = viewModelScope.launch {
            val clusters = runCatching { repository.getStopClustersForName(trimmed) }
                .getOrDefault(emptyList())
            val resolvedClusterCode = preferredClusterCode?.takeIf { code ->
                clusters.any { it.code == code }
            }
            val routes = buildRouteOptionsForStationClusters(clusters, resolvedClusterCode)
            var shouldLoad = false
            _uiState.update { state ->
                if (state.arrivalHistory.mode != ArrivalHistoryMode.STATION ||
                    state.arrivalHistory.selectedStopName != trimmed
                ) {
                    return@update state
                }
                shouldLoad = true
                state.copy(
                    arrivalHistory = state.arrivalHistory.copy(
                        stationClusters = clusters,
                        selectedClusterCode = resolvedClusterCode,
                        availableRoutes = routes,
                    ),
                )
            }
            if (shouldLoad) {
                loadArrivalHistoryPage(append = false)
            }
        }
    }

    private fun buildRouteOptionsForStationClusters(
        clusters: List<com.example.taipeibus.data.StopLocationCluster>,
        clusterCode: String?,
    ): List<ArrivalHistoryRouteOption> {
        val targetClusters = if (clusterCode != null) {
            clusters.filter { it.code == clusterCode }
        } else {
            clusters
        }
        val map = LinkedHashMap<Int, String>()
        for (cluster in targetClusters) {
            for (route in cluster.routes) {
                if (route.mainRouteId > 0 && !map.containsKey(route.mainRouteId)) {
                    map[route.mainRouteId] = route.routeName
                }
            }
        }
        return map.entries
            .sortedWith(compareBy<Map.Entry<Int, String>> { it.value.length }.thenBy { it.value })
            .map { ArrivalHistoryRouteOption(routeId = it.key, routeName = it.value) }
    }

    fun selectArrivalHistoryDayIndex(dayIndex: Int) {
        val currentRetention = _uiState.value.arrivalHistory.retentionDays
        val maxIndex = buildArrivalHistoryDayOptions(
            nowEpochMs = currentTimeMillis(),
            retentionDays = currentRetention,
            allRangeLabel = "",
            last7DaysLabel = "",
            todayLabel = "",
            yesterdayLabel = "",
        ).lastIndex
        _uiState.update { state ->
            state.copy(
                arrivalHistory = state.arrivalHistory.copy(
                    selectedDayIndex = dayIndex.coerceIn(0, maxIndex),
                ),
            )
        }
        loadArrivalHistoryPage(append = false)
    }

    fun selectArrivalHistoryClusterCode(clusterCode: String?) {
        val current = _uiState.value.arrivalHistory
        val routes = buildRouteOptionsForStationClusters(current.stationClusters, clusterCode)
        val keepRoute = current.selectedRouteId?.takeIf { id -> routes.any { it.routeId == id } }
        _uiState.update { state ->
            state.copy(
                arrivalHistory = state.arrivalHistory.copy(
                    selectedClusterCode = clusterCode,
                    availableRoutes = routes,
                    selectedRouteId = keepRoute,
                ),
            )
        }
        loadArrivalHistoryPage(append = false)
    }

    fun selectArrivalHistoryRouteFilter(routeId: Int?) {
        _uiState.update { state ->
            state.copy(arrivalHistory = state.arrivalHistory.copy(selectedRouteId = routeId))
        }
        loadArrivalHistoryPage(append = false)
    }

    fun refreshArrivalHistory() {
        loadArrivalHistoryPage(append = false)
    }

    fun loadMoreArrivalHistory() {
        val h = _uiState.value.arrivalHistory
        if (!h.hasMore || h.isLoading || h.isLoadingMore || h.nextBeforeMs == null) return
        loadArrivalHistoryPage(append = true)
    }

    private fun loadArrivalHistoryPage(append: Boolean) {
        val snapshot = _uiState.value.arrivalHistory
        val dayOpts = buildArrivalHistoryDayOptions(
            nowEpochMs = currentTimeMillis(),
            retentionDays = snapshot.retentionDays,
            allRangeLabel = "",
            last7DaysLabel = "",
            todayLabel = "",
            yesterdayLabel = "",
        )
        val selectedDay = dayOpts.getOrElse(snapshot.selectedDayIndex) { dayOpts.first() }
        val beforeMs = if (append) snapshot.nextBeforeMs else null

        arrivalHistoryLoadJob?.cancel()
        arrivalHistoryLoadJob = viewModelScope.launch {
            _uiState.update { state ->
                state.copy(
                    arrivalHistory = state.arrivalHistory.copy(
                        isLoading = !append,
                        isLoadingMore = append,
                        errorMessage = null,
                    ),
                )
            }

            runCatching {
                when (snapshot.mode) {
                    ArrivalHistoryMode.BUS -> {
                        val busId =
                            snapshot.selectedBusId ?: throw IllegalStateException("Missing busId")
                        repository.fetchBusArrivalHistory(
                            busId = busId,
                            fromMs = selectedDay.fromMs,
                            toMs = selectedDay.toMs,
                            beforeMs = beforeMs,
                            routeId = snapshot.selectedRouteId,
                            limit = 100,
                        )
                    }

                    ArrivalHistoryMode.STATION -> {
                        val stopName = snapshot.selectedStopName
                            ?: throw IllegalStateException("Missing stopName")
                        val stopIds = snapshot.selectedClusterCode?.let { code ->
                            snapshot.stationClusters.firstOrNull { it.code == code }?.stopIds?.toList()
                        }.orEmpty()
                        repository.fetchStationArrivalHistory(
                            stopName = if (stopIds.isEmpty()) stopName else null,
                            stopIds = stopIds,
                            routeId = snapshot.selectedRouteId,
                            fromMs = selectedDay.fromMs,
                            toMs = selectedDay.toMs,
                            beforeMs = beforeMs,
                            limit = 100,
                        )
                    }
                }
            }.onSuccess { page ->
                _uiState.update { state ->
                    val mergedEvents = if (append) {
                        state.arrivalHistory.events + page.events
                    } else {
                        page.events
                    }
                    val routeOptions = if (state.arrivalHistory.mode == ArrivalHistoryMode.BUS) {
                        val map = LinkedHashMap<Int, String>()
                        for (opt in state.arrivalHistory.availableRoutes) {
                            map[opt.routeId] = opt.routeName
                        }
                        for (ev in mergedEvents) {
                            if (ev.routeId > 0 && !map.containsKey(ev.routeId)) {
                                map[ev.routeId] = ev.routeName
                            }
                        }
                        map.entries
                            .sortedWith(compareBy<Map.Entry<Int, String>> { it.value.length }.thenBy { it.value })
                            .map {
                                ArrivalHistoryRouteOption(
                                    routeId = it.key,
                                    routeName = it.value
                                )
                            }
                    } else {
                        state.arrivalHistory.availableRoutes
                    }
                    val updatedMaxDayIndex = buildArrivalHistoryDayOptions(
                        nowEpochMs = currentTimeMillis(),
                        retentionDays = page.retentionDays,
                        allRangeLabel = "",
                        last7DaysLabel = "",
                        todayLabel = "",
                        yesterdayLabel = "",
                    ).lastIndex
                    state.copy(
                        arrivalHistory = state.arrivalHistory.copy(
                            events = mergedEvents,
                            availableRoutes = routeOptions,
                            isLoading = false,
                            isLoadingMore = false,
                            hasMore = page.hasMore,
                            nextBeforeMs = page.nextBeforeMs,
                            retentionDays = page.retentionDays,
                            selectedDayIndex = state.arrivalHistory.selectedDayIndex.coerceIn(
                                0,
                                updatedMaxDayIndex,
                            ),
                            errorMessage = null,
                        ),
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.update { state ->
                    state.copy(
                        arrivalHistory = state.arrivalHistory.copy(
                            isLoading = false,
                            isLoadingMore = false,
                            errorMessage = err.message ?: AppStrings.ERROR_NETWORK_GENERIC,
                        ),
                    )
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        appUpdateCheckJob?.cancel()
        appUpdateDownloadJob?.cancel()
        arrivalHistoryLoadJob?.cancel()
        arrivalHistorySuggestJob?.cancel()
        pendingViewportFilterJob?.cancel()
        pendingGestureBusRebuildJob?.cancel()
        pendingGestureYouBikeRebuildJob?.cancel()
        pendingIdleFlushJob?.cancel()
        remoteSearchJob?.cancel()
        poseInterpolator.cancelAnimation()
        liveStreamClient.close()
        repository.close()
    }

    companion object {
        private const val VIEWPORT_FILTER_THROTTLE_MS = 80L
        private const val GESTURE_VIEWPORT_FILTER_THROTTLE_MS = 260L
        private const val GESTURE_BUS_GEOJSON_THROTTLE_MS = 380L
        private const val GESTURE_YOUBIKE_GEOJSON_THROTTLE_MS = 900L
        private const val IDLE_SETTLE_FLUSH_DEBOUNCE_MS = 90L
        private const val PERSIST_THROTTLE_MS = 15_000L
        private const val UNKNOWN_YOUBIKE_RESYNC_COOLDOWN_MS = 60_000L
        private const val UNKNOWN_BUS_ROUTE_RESYNC_COOLDOWN_MS = 60_000L
    }
}
