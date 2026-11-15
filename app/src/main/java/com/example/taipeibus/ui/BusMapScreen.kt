package com.example.taipeibus.ui

import android.Manifest
import android.graphics.PointF
import android.graphics.RectF
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.taipeibus.map.BusMarkerBitmaps
import com.example.taipeibus.map.GeoJsonSerializer
import com.example.taipeibus.map.MapControllerHelper
import com.example.taipeibus.map.MapRenderLoopController
import com.example.taipeibus.map.MapStyleLayerManager
import com.example.taipeibus.ui.bus.BusLineDrawer
import com.example.taipeibus.ui.bus.BusStopInfoSheet
import com.example.taipeibus.ui.bus.SelectedBusInfoCard
import com.example.taipeibus.ui.map.MapErrorBanner
import com.example.taipeibus.ui.map.MapLoadingOverlayCard
import com.example.taipeibus.ui.map.MapTopBannersColumn
import com.example.taipeibus.ui.map.TopRightIconButtonsRow
import com.example.taipeibus.ui.youbike.SelectedYouBikeStationCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.location.engine.LocationEngineCallback
import org.maplibre.android.location.engine.LocationEngineRequest
import org.maplibre.android.location.engine.LocationEngineResult
import org.maplibre.android.location.modes.RenderMode
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.sources.GeoJsonSource

@Composable
fun BusMapScreen(
    modifier: Modifier = Modifier,
    viewModel: BusMapViewModel = viewModel(),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    BackHandler(enabled = uiState.canNavigateBack) {
        viewModel.navigateBack()
    }

    remember(context) {
        MapLibre.getInstance(context.applicationContext)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        viewModel.updateLocationPermission(granted)
        if (granted) {
            viewModel.setFollowUserLocation(true)
        }
    }

    LaunchedEffect(context) {
        val granted = MapControllerHelper.hasAnyLocationPermission(context)
        viewModel.updateLocationPermission(granted)
    }

    val renderLoopController = remember(context) { MapRenderLoopController() }
    val mapView = remember(context, renderLoopController) {
        MapControllerHelper.createConfiguredMapView(context, renderLoopController)
    }

    LaunchedEffect(renderLoopController) {
        viewModel.isBusAnimatingFlow.collect { animating ->
            renderLoopController.onBusAnimatingChanged(animating)
        }
    }

    var mapLibreMap by remember { mutableStateOf<MapLibreMap?>(null) }
    var styleReadyVersion by remember { mutableIntStateOf(0) }
    val styleReady = styleReadyVersion > 0
    var appliedStyleVersion by remember { mutableIntStateOf(-1) }

    val currentIsBusEnabled by rememberUpdatedState(uiState.isBusEnabled)
    val currentHasClickableRouteLines by rememberUpdatedState(
        uiState.selectedRoute != null ||
                uiState.activeStopCluster != null ||
                uiState.pinnedLineKeys.isNotEmpty(),
    )
    val currentOnSelectBusFromMap by rememberUpdatedState { busId: String ->
        viewModel.selectBusById(busId = busId, moveCamera = false)
    }
    val currentOnMapStopClicked by rememberUpdatedState(viewModel::onMapStopClicked)
    val currentOnMapRouteLineClicked by rememberUpdatedState(viewModel::onMapRouteLineClicked)
    val currentOnSelectPinnedLineFromMap by rememberUpdatedState(viewModel::selectPinnedLine)
    val currentOnSelectYouBike by rememberUpdatedState(viewModel::selectYouBikeStation)
    val currentOnUserPan by rememberUpdatedState(viewModel::onUserGesturePanOrFling)
    val registeredYouBikeSprites = remember { HashSet<String>(512) }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    viewModel.setAppInForeground(true)
                    mapView.onStart()
                }
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> {
                    viewModel.setAppInForeground(false)
                    mapView.onStop()
                }
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(mapLibreMap, uiState.styleJson, uiState.styleVersion) {
        val map = mapLibreMap ?: return@LaunchedEffect
        val json = uiState.styleJson ?: return@LaunchedEffect
        if (appliedStyleVersion == uiState.styleVersion && styleReady) return@LaunchedEffect

        appliedStyleVersion = uiState.styleVersion
        synchronized(registeredYouBikeSprites) { registeredYouBikeSprites.clear() }

        map.setStyle(Style.Builder().fromJson(json)) { loadedStyle ->
            MapStyleLayerManager.setupTransitSourcesAndLayers(
                context = context,
                style = loadedStyle,
                isDarkTheme = uiState.isDarkTheme,
                isBusEnabled = uiState.isBusEnabled,
                isYouBikeEnabled = uiState.isYouBikeEnabled,
                isMetroEnabled = uiState.isMetroEnabled,
                is3dBuildingsEnabled = uiState.is3dBuildingsEnabled,
                building3dOpacityPercent = uiState.building3dOpacityPercent,
                building3dHeightScalePercent = uiState.building3dHeightScalePercent,
            )

            viewModel.metroBundleFlow.value?.let { metro ->
                loadedStyle.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_METRO_STRUCTURES)
                    ?.setGeoJson(metro.structuresGeoJson)
                loadedStyle.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_METRO_LINES)
                    ?.setGeoJson(metro.linesGeoJson)
                loadedStyle.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_METRO_STATIONS)
                    ?.setGeoJson(metro.stationsGeoJson)
                loadedStyle.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_METRO_EXITS)
                    ?.setGeoJson(metro.exitsGeoJson)
            }

            loadedStyle.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_BUSES)
                ?.setGeoJson(viewModel.busesGeoJsonFlow.value)
            loadedStyle.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_BUSES_HIGHLIGHTED)
                ?.setGeoJson(viewModel.highlightedBusesGeoJsonFlow.value)
            loadedStyle.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_PINNED_ROUTES_LINE)
                ?.setGeoJson(viewModel.pinnedRoutesLineGeoJsonFlow.value)
            loadedStyle.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_OPPOSITE_ROUTE_LINE)
                ?.setGeoJson(viewModel.oppositeRouteLineGeoJsonFlow.value)
            loadedStyle.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_OPPOSITE_ROUTE_STOPS)
                ?.setGeoJson(viewModel.oppositeStopsGeoJsonFlow.value)
            loadedStyle.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_ROUTE_LINE)
                ?.setGeoJson(viewModel.routeLineGeoJsonFlow.value)
            loadedStyle.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_ROUTE_STOPS)
                ?.setGeoJson(viewModel.stopsGeoJsonFlow.value)

            MapControllerHelper.syncCameraViewportToViewModel(map, viewModel)
            styleReadyVersion++
        }
    }

    DisposableEffect(
        mapLibreMap,
        styleReadyVersion,
        uiState.hasLocationPermission,
        uiState.userLocationUpdateIntervalSeconds,
    ) {
        val map = mapLibreMap
        val style = map?.style
        if (map == null || style == null || !styleReady || !uiState.hasLocationPermission) {
            onDispose { }
        } else {
            MapControllerHelper.enableMapLocationComponent(
                context = context,
                map = map,
                style = style,
                intervalSeconds = uiState.userLocationUpdateIntervalSeconds,
                isFollowingUser = uiState.isFollowingUser,
            )

            val locationComponent = map.locationComponent
            val engine = if (locationComponent.isLocationComponentActivated) {
                locationComponent.locationEngine
            } else {
                null
            }
            val callback = object : LocationEngineCallback<LocationEngineResult> {
                override fun onSuccess(result: LocationEngineResult?) {
                    val loc = result?.lastLocation ?: return
                    viewModel.updateUserLocation(
                        UserLocationState(
                            latitude = loc.latitude,
                            longitude = loc.longitude,
                            bearing = if (loc.hasBearing()) loc.bearing else 0f,
                            accuracyMeters = if (loc.hasAccuracy()) loc.accuracy else 0f,
                        ),
                    )
                }

                override fun onFailure(exception: Exception) = Unit
            }

            val intervalMs = (uiState.userLocationUpdateIntervalSeconds * 1000L).coerceAtLeast(1_000L)
            val request = LocationEngineRequest.Builder(intervalMs)
                .setFastestInterval(1000L)
                .setPriority(LocationEngineRequest.PRIORITY_HIGH_ACCURACY)
                .build()

            MapControllerHelper.startMapLocationEngineForwarding(
                locationComponent = locationComponent,
                engine = engine,
                request = request,
                callback = callback,
                onLastKnownLocation = { loc ->
                    viewModel.updateUserLocation(
                        UserLocationState(
                            latitude = loc.latitude,
                            longitude = loc.longitude,
                            bearing = if (loc.hasBearing()) loc.bearing else 0f,
                            accuracyMeters = if (loc.hasAccuracy()) loc.accuracy else 0f,
                        ),
                    )
                },
            )

            onDispose { runCatching { engine?.removeLocationUpdates(callback) } }
        }
    }

    LaunchedEffect(styleReadyVersion, uiState.isFollowingUser) {
        if (!styleReady) return@LaunchedEffect
        val map = mapLibreMap ?: return@LaunchedEffect
        runCatching {
            val locationComponent = map.locationComponent
            if (locationComponent.isLocationComponentActivated) {
                locationComponent.renderMode = if (uiState.isFollowingUser) {
                    RenderMode.COMPASS
                } else {
                    RenderMode.NORMAL
                }
            }
        }
    }

    LaunchedEffect(styleReadyVersion, uiState.isBusEnabled) {
        if (!styleReady) return@LaunchedEffect
        mapLibreMap?.style?.let {
            MapStyleLayerManager.updateBusLayersVisibility(
                it,
                uiState.isBusEnabled,
            )
        }
    }

    LaunchedEffect(styleReadyVersion, uiState.isYouBikeEnabled) {
        if (!styleReady) return@LaunchedEffect
        mapLibreMap?.style?.let {
            MapStyleLayerManager.updateYouBikeLayersVisibility(
                it,
                uiState.isYouBikeEnabled,
            )
        }
    }

    LaunchedEffect(styleReadyVersion, uiState.isMetroEnabled) {
        if (!styleReady) return@LaunchedEffect
        mapLibreMap?.style?.let {
            MapStyleLayerManager.updateMetroLayersVisibility(
                it,
                uiState.isMetroEnabled,
            )
        }
    }

    LaunchedEffect(styleReadyVersion) {
        if (!styleReady) return@LaunchedEffect
        viewModel.metroBundleFlow.collect { metro ->
            if (metro == null) return@collect
            val style = mapLibreMap?.style ?: return@collect
            style.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_METRO_STRUCTURES)
                ?.setGeoJson(metro.structuresGeoJson)
            style.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_METRO_LINES)
                ?.setGeoJson(metro.linesGeoJson)
            style.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_METRO_STATIONS)
                ?.setGeoJson(metro.stationsGeoJson)
            style.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_METRO_EXITS)
                ?.setGeoJson(metro.exitsGeoJson)
        }
    }

    LaunchedEffect(
        styleReadyVersion,
        uiState.is3dBuildingsEnabled,
        uiState.building3dOpacityPercent,
        uiState.building3dHeightScalePercent,
    ) {
        if (!styleReady) return@LaunchedEffect
        val style = mapLibreMap?.style ?: return@LaunchedEffect
        MapStyleLayerManager.apply3dBuildingSettingsToStyle(
            style = style,
            enabled = uiState.is3dBuildingsEnabled,
            opacityPercent = uiState.building3dOpacityPercent,
            heightScalePercent = uiState.building3dHeightScalePercent,
        )
    }

    LaunchedEffect(styleReadyVersion) {
        if (!styleReady) return@LaunchedEffect
        viewModel.busesGeoJsonFlow.collect { json ->
            mapLibreMap?.style?.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_BUSES)
                ?.setGeoJson(json)
        }
    }

    LaunchedEffect(styleReadyVersion) {
        if (!styleReady) return@LaunchedEffect
        viewModel.highlightedBusesGeoJsonFlow.collect { json ->
            mapLibreMap?.style?.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_BUSES_HIGHLIGHTED)
                ?.setGeoJson(json)
        }
    }

    LaunchedEffect(styleReadyVersion) {
        if (!styleReady) return@LaunchedEffect
        viewModel.pinnedRoutesLineGeoJsonFlow.collect { json ->
            mapLibreMap?.style?.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_PINNED_ROUTES_LINE)
                ?.setGeoJson(json)
        }
    }

    LaunchedEffect(styleReadyVersion) {
        if (!styleReady) return@LaunchedEffect
        viewModel.oppositeRouteLineGeoJsonFlow.collect { json ->
            mapLibreMap?.style?.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_OPPOSITE_ROUTE_LINE)
                ?.setGeoJson(json)
        }
    }

    LaunchedEffect(styleReadyVersion) {
        if (!styleReady) return@LaunchedEffect
        viewModel.oppositeStopsGeoJsonFlow.collect { json ->
            mapLibreMap?.style?.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_OPPOSITE_ROUTE_STOPS)
                ?.setGeoJson(json)
        }
    }

    LaunchedEffect(styleReadyVersion) {
        if (!styleReady) return@LaunchedEffect
        viewModel.routeLineGeoJsonFlow.collect { json ->
            mapLibreMap?.style?.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_ROUTE_LINE)
                ?.setGeoJson(json)
        }
    }

    LaunchedEffect(styleReadyVersion) {
        if (!styleReady) return@LaunchedEffect
        viewModel.stopsGeoJsonFlow.collect { json ->
            mapLibreMap?.style?.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_ROUTE_STOPS)
                ?.setGeoJson(json)
        }
    }

    LaunchedEffect(styleReadyVersion) {
        if (!styleReady) return@LaunchedEffect
        viewModel.youBikeGeoJsonFlow.collectLatest { json ->
            val style = mapLibreMap?.style ?: return@collectLatest
            val stateSnapshot = viewModel.uiState.value
            val missing = if (stateSnapshot.isYouBikeEnabled && stateSnapshot.youBikeStations.isNotEmpty()) {
                withContext(Dispatchers.Default) {
                    BusMarkerBitmaps.collectMissingYouBikeBitmaps(
                        context = context,
                        stations = stateSnapshot.youBikeStations,
                        selectedStationNo = stateSnapshot.selectedYouBikeStation?.stationNo,
                        isDarkTheme = stateSnapshot.isDarkTheme,
                        registeredIds = registeredYouBikeSprites,
                    )
                }
            } else {
                null
            }
            if (!missing.isNullOrEmpty()) {
                style.addImages(missing)
            }
            style.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_YOUBIKE)?.setGeoJson(json)
        }
    }

    LaunchedEffect(styleReadyVersion, uiState.followingBusId) {
        if (!styleReady) return@LaunchedEffect
        val map = mapLibreMap ?: return@LaunchedEffect
        if (uiState.followingBusId == null) return@LaunchedEffect
        viewModel.followedBusPoseFlow.collect { pose ->
            if (pose == null) return@collect
            val currentPos = map.cameraPosition
            map.moveCamera(
                CameraUpdateFactory.newCameraPosition(
                    CameraPosition.Builder(currentPos)
                        .target(LatLng(pose.latitude, pose.longitude))
                        .zoom(currentPos.zoom.coerceAtLeast(15.6))
                        .build(),
                ),
            )
        }
    }

    // Only move/fit camera when explicitly requested (e.g., search result selection or top-bar pinned chip click),
    // never when selecting items directly on the map or switching route direction tabs.
    LaunchedEffect(styleReadyVersion, uiState.cameraCommand?.requestId) {
        if (!styleReady) return@LaunchedEffect
        val cmd = uiState.cameraCommand ?: return@LaunchedEffect
        val map = mapLibreMap ?: return@LaunchedEffect
        when (cmd) {
            is MapCameraCommand.FitRoute -> {
                MapControllerHelper.fitRouteBounds(map, cmd.route)
            }

            is MapCameraCommand.MoveToPoint -> {
                val currentPos = map.cameraPosition
                map.animateCamera(
                    CameraUpdateFactory.newCameraPosition(
                        CameraPosition.Builder(currentPos)
                            .target(LatLng(cmd.latitude, cmd.longitude))
                            .zoom(currentPos.zoom.coerceAtLeast(cmd.minZoom))
                            .build(),
                    ),
                    420,
                )
            }
        }
        viewModel.consumeCameraCommand(cmd.requestId)
    }

    LaunchedEffect(styleReadyVersion, uiState.isFollowingUser) {
        if (!styleReady || !uiState.isFollowingUser) return@LaunchedEffect
        val map = mapLibreMap ?: return@LaunchedEffect
        viewModel.userLocationFlow.collect { userLoc ->
            if (userLoc == null) return@collect
            val currentPos = map.cameraPosition
            map.animateCamera(
                CameraUpdateFactory.newCameraPosition(
                    CameraPosition.Builder(currentPos)
                        .target(LatLng(userLoc.latitude, userLoc.longitude))
                        .zoom(currentPos.zoom.coerceAtLeast(15.6))
                        .build(),
                ),
                450,
            )
        }
    }

    LaunchedEffect(styleReadyVersion, uiState.is3dMode) {
        if (!styleReady) return@LaunchedEffect
        val map = mapLibreMap ?: return@LaunchedEffect
        val current = map.cameraPosition
        map.animateCamera(
            CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder(current)
                    .tilt(if (uiState.is3dMode) 52.0 else 0.0)
                    .build(),
            ),
            450,
        )
    }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            factory = { mapView },
            modifier = Modifier.fillMaxSize(),
            update = { view ->
                if (mapLibreMap == null) {
                    view.getMapAsync { map ->
                        mapLibreMap = map
                        MapControllerHelper.syncCameraViewportToViewModel(map, viewModel)
                        var lastMoveSyncElapsedMs = 0L

                        map.addOnCameraMoveStartedListener { reason ->
                            renderLoopController.onCameraMoveStarted()
                            if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
                                currentOnUserPan()
                            }
                        }

                        map.addOnCameraMoveListener {
                            val now = SystemClock.elapsedRealtime()
                            if (now - lastMoveSyncElapsedMs >= 250L) {
                                lastMoveSyncElapsedMs = now
                                MapControllerHelper.syncCameraViewportToViewModel(map, viewModel)
                            }
                        }

                        map.addOnCameraIdleListener {
                            MapControllerHelper.syncCameraViewportToViewModel(map, viewModel)
                            renderLoopController.onCameraIdle()
                        }

                        map.addOnMapClickListener { latLng ->
                            val screenPoint: PointF = map.projection.toScreenLocation(latLng)
                            val dp = view.resources.displayMetrics.density
                            val hitBox = RectF(
                                screenPoint.x - 16f * dp,
                                screenPoint.y - 16f * dp,
                                screenPoint.x + 16f * dp,
                                screenPoint.y + 16f * dp,
                            )

                            // 1. Highest priority: Selected, Pinned, and Same-Line buses (sorted by tier descending)
                            val highlightedBusFeatures = map.queryRenderedFeatures(
                                hitBox,
                                *MapStyleLayerManager.HIGHLIGHTED_BUS_CLICK_LAYERS,
                            )
                            val bestHighlightedBusId = highlightedBusFeatures
                                .maxByOrNull {
                                    it.getNumberProperty(GeoJsonSerializer.PROP_TIER)?.toInt() ?: 0
                                }
                                ?.getStringProperty(GeoJsonSerializer.PROP_BUS_ID)
                            if (!bestHighlightedBusId.isNullOrBlank()) {
                                currentOnSelectBusFromMap(bestHighlightedBusId)
                                return@addOnMapClickListener true
                            }

                            // 2. Second priority: Active route stops or same-name stop clusters
                            val stopFeatures = map.queryRenderedFeatures(
                                hitBox,
                                MapStyleLayerManager.LAYER_ROUTE_STOP_SELECTED,
                                MapStyleLayerManager.LAYER_ROUTE_STOPS,
                            )
                            val topStopFeature = stopFeatures.firstOrNull()
                            val clickedStopId = topStopFeature
                                ?.getNumberProperty(GeoJsonSerializer.PROP_STOP_ID)?.toInt()
                            val clickedClusterCode = topStopFeature
                                ?.getStringProperty(GeoJsonSerializer.PROP_STOP_CLUSTER_CODE)
                            if (clickedStopId != null) {
                                currentOnMapStopClicked(clickedStopId, clickedClusterCode)
                                return@addOnMapClickListener true
                            }

                            // 3. Third priority: Active, Stop-Serving, or Pinned route lines (higher priority than unrelated buses)
                            if (currentHasClickableRouteLines) {
                                val tightRouteHitBox = RectF(
                                    screenPoint.x - 6f * dp,
                                    screenPoint.y - 6f * dp,
                                    screenPoint.x + 6f * dp,
                                    screenPoint.y + 6f * dp,
                                )
                                val wideRouteHitBox = RectF(
                                    screenPoint.x - 18f * dp,
                                    screenPoint.y - 18f * dp,
                                    screenPoint.x + 18f * dp,
                                    screenPoint.y + 18f * dp,
                                )
                                val topPrimaryFeature = map.queryRenderedFeatures(
                                    tightRouteHitBox,
                                    MapStyleLayerManager.LAYER_ROUTE_LINE,
                                    MapStyleLayerManager.LAYER_ROUTE_CASING,
                                ).firstOrNull() ?: map.queryRenderedFeatures(
                                    wideRouteHitBox,
                                    MapStyleLayerManager.LAYER_ROUTE_LINE,
                                    MapStyleLayerManager.LAYER_ROUTE_CASING,
                                ).firstOrNull()
                                if (topPrimaryFeature != null) {
                                    val clickedLineKey =
                                        topPrimaryFeature.getStringProperty(GeoJsonSerializer.PROP_LINE_KEY)
                                    val clickedGoBack =
                                        topPrimaryFeature.getStringProperty(GeoJsonSerializer.PROP_GO_BACK)
                                    val clickedLineStopId =
                                        topPrimaryFeature.getNumberProperty(GeoJsonSerializer.PROP_STOP_ID)
                                            ?.toInt()
                                    currentOnMapRouteLineClicked(
                                        clickedLineKey,
                                        clickedGoBack,
                                        clickedLineStopId,
                                        false,
                                    )
                                    return@addOnMapClickListener true
                                }

                                val topOppositeFeature = map.queryRenderedFeatures(
                                    tightRouteHitBox,
                                    MapStyleLayerManager.LAYER_OPPOSITE_ROUTE_STOPS,
                                    MapStyleLayerManager.LAYER_OPPOSITE_ROUTE_LINE,
                                    MapStyleLayerManager.LAYER_OPPOSITE_ROUTE_CASING,
                                ).firstOrNull() ?: map.queryRenderedFeatures(
                                    wideRouteHitBox,
                                    MapStyleLayerManager.LAYER_OPPOSITE_ROUTE_STOPS,
                                    MapStyleLayerManager.LAYER_OPPOSITE_ROUTE_LINE,
                                    MapStyleLayerManager.LAYER_OPPOSITE_ROUTE_CASING,
                                ).firstOrNull()
                                if (topOppositeFeature != null) {
                                    val clickedLineKey =
                                        topOppositeFeature.getStringProperty(GeoJsonSerializer.PROP_LINE_KEY)
                                    val clickedGoBack =
                                        topOppositeFeature.getStringProperty(GeoJsonSerializer.PROP_GO_BACK)
                                    val clickedLineStopId =
                                        topOppositeFeature.getNumberProperty(GeoJsonSerializer.PROP_STOP_ID)
                                            ?.toInt()
                                    currentOnMapRouteLineClicked(
                                        clickedLineKey,
                                        clickedGoBack,
                                        clickedLineStopId,
                                        true,
                                    )
                                    return@addOnMapClickListener true
                                }

                                val clickedPinnedFeature = map.queryRenderedFeatures(
                                    tightRouteHitBox,
                                    MapStyleLayerManager.LAYER_PINNED_ROUTE_LINE,
                                    MapStyleLayerManager.LAYER_PINNED_ROUTE_CASING,
                                ).firstOrNull() ?: map.queryRenderedFeatures(
                                    wideRouteHitBox,
                                    MapStyleLayerManager.LAYER_PINNED_ROUTE_LINE,
                                    MapStyleLayerManager.LAYER_PINNED_ROUTE_CASING,
                                ).firstOrNull()
                                val clickedPinnedLineKey = clickedPinnedFeature
                                    ?.getStringProperty(GeoJsonSerializer.PROP_LINE_KEY)
                                if (!clickedPinnedLineKey.isNullOrBlank()) {
                                    currentOnSelectPinnedLineFromMap(clickedPinnedLineKey)
                                    return@addOnMapClickListener true
                                }
                            }

                            // 4. Fourth priority: Other (unrelated) buses when the all-buses toggle is enabled
                            if (currentIsBusEnabled) {
                                val otherBusFeatures = map.queryRenderedFeatures(
                                    hitBox,
                                    *MapStyleLayerManager.OTHER_BUS_CLICK_LAYERS,
                                )
                                val clickedOtherBusId = otherBusFeatures.firstOrNull()
                                    ?.getStringProperty(GeoJsonSerializer.PROP_BUS_ID)
                                if (!clickedOtherBusId.isNullOrBlank()) {
                                    currentOnSelectBusFromMap(clickedOtherBusId)
                                    return@addOnMapClickListener true
                                }
                            }

                            // 5. Fifth priority: YouBike stations
                            val youBikeFeatures = map.queryRenderedFeatures(
                                hitBox,
                                MapStyleLayerManager.LAYER_YOUBIKE_SELECTED,
                                MapStyleLayerManager.LAYER_YOUBIKE_STATIONS,
                            )
                            val clickedYouBikeNo = youBikeFeatures.firstOrNull()
                                ?.getStringProperty(GeoJsonSerializer.PROP_YB_NO)
                            if (!clickedYouBikeNo.isNullOrBlank()) {
                                currentOnSelectYouBike(clickedYouBikeNo)
                                return@addOnMapClickListener true
                            }

                            // Clicking empty map space intentionally preserves the current selection.
                            false
                        }
                    }
                }
            },
        )

        TopRightIconButtonsRow(
            isBusEnabled = uiState.isBusEnabled,
            isMetroEnabled = uiState.isMetroEnabled,
            isFollowingUser = uiState.isFollowingUser,
            isYouBikeEnabled = uiState.isYouBikeEnabled,
            is3dMode = uiState.is3dMode,
            isRefreshing = uiState.isRefreshing,
            onOpenSearch = viewModel::openSearch,
            onToggleBus = viewModel::toggleBusEnabled,
            onToggleMetro = viewModel::toggleMetroEnabled,
            onLocationClick = {
                if (uiState.hasLocationPermission) {
                    viewModel.toggleFollowUserLocation()
                } else {
                    permissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                        ),
                    )
                }
            },
            onToggleYouBike = viewModel::toggleYouBikeEnabled,
            onToggle3d = viewModel::toggle3dMode,
            onRefresh = viewModel::refreshNow,
            onOpenSettings = viewModel::openSettings,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = statusBarTop + 10.dp, end = 12.dp, start = 12.dp),
        )

        MapTopBannersColumn(
            isFilteringSelectedLineOnly = uiState.isFilteringSelectedLineOnly,
            activeRouteName = uiState.activeRouteName,
            sameLineBusCount = uiState.sameLineBusCount,
            pinnedLineKeys = uiState.pinnedLineKeys,
            pinnedLineNames = uiState.pinnedLineNames,
            activeLineKey = uiState.activeLineKey,
            pinnedBusIds = uiState.pinnedBusIds,
            busesById = uiState.busesById,
            selectedBusId = uiState.selectedBus?.busId,
            onDisableFilterSelectedLineOnly = viewModel::disableFilterSelectedLineOnly,
            onSelectPinnedLine = viewModel::selectPinnedLineFromTopBar,
            onUnpinLine = viewModel::togglePinLine,
            onSelectPinnedBus = viewModel::selectPinnedBusFromTopBar,
            onUnpinBus = viewModel::togglePinBus,
            onClearAllPinned = viewModel::clearAllPinnedBuses,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = statusBarTop + 62.dp, start = 12.dp, end = 12.dp),
        )

        if (uiState.isLoading && uiState.isBusEnabled) {
            MapLoadingOverlayCard(modifier = Modifier.align(Alignment.Center))
        }

        uiState.errorMessage?.let { errorMsg ->
            MapErrorBanner(
                errorMessage = errorMsg,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = statusBarTop + 68.dp, start = 16.dp, end = 16.dp),
            )
        }

        // Unified Bottom Drawer driven by MapSelectionState
        AnimatedContent(
            targetState = uiState.selection,
            contentKey = { sel ->
                when (sel) {
                    MapSelectionState.None -> "none"
                    is MapSelectionState.BusSelected -> "bus"
                    is MapSelectionState.RouteStopsOpen -> "route_stops"
                    is MapSelectionState.StopSelected -> "stop_info"
                    is MapSelectionState.YouBikeSelected -> "youbike"
                }
            },
            contentAlignment = Alignment.BottomCenter,
            transitionSpec = {
                val enter = slideInVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                    initialOffsetY = { it },
                )

                val exit = slideOutVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                    targetOffsetY = { it },
                )

                (enter togetherWith exit).using(sizeTransform = null)
            },
            label = "bottomDrawerTransition",
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
        ) { sel ->
            when (sel) {
                is MapSelectionState.RouteStopsOpen -> {
                    val selectedRoute = sel.routeOverlay
                    if (selectedRoute != null) {
                        val isLinePinned =
                            uiState.pinnedLineKeys.contains(selectedRoute.bus.lineKey)
                        BusLineDrawer(
                            routeSelection = selectedRoute,
                            allRoutes = uiState.allRoutes,
                            sameLineBusCount = uiState.sameLineBusCount,
                            isFilteringSelectedLineOnly = uiState.isFilteringSelectedLineOnly,
                            isLinePinned = isLinePinned,
                            stopEtas = uiState.selectedRouteEtas,
                            selectedStopId = uiState.selectedStopId,
                            isRouteLoading = uiState.isRouteLoading,
                            onToggleFilterSelectedLineOnly = viewModel::toggleFilterSelectedLineOnly,
                            onTogglePinLine = viewModel::togglePinActiveLine,
                            onSelectDirection = viewModel::selectRouteDirection,
                            onSelectStop = viewModel::onStopItemClicked,
                            onViewedStopChanged = viewModel::onViewedRouteStopChanged,
                            onFitRoute = {
                                val map = mapLibreMap ?: return@BusLineDrawer
                                viewModel.stopFollowingBus()
                                MapControllerHelper.fitRouteBounds(map, selectedRoute)
                            },
                            onDismiss = { viewModel.clearSelectedBus() },
                        )
                    }
                }

                is MapSelectionState.BusSelected -> {
                    val selectedBus = sel.bus
                    val isPinned = !selectedBus.isInactiveRoutePlaceholder &&
                        uiState.pinnedBusIds.contains(selectedBus.busId)
                    SelectedBusInfoCard(
                        bus = selectedBus,
                        routeOverlay = sel.routeOverlay,
                        sameLineBusCount = uiState.sameLineBusCount,
                        isFilteringSelectedLineOnly = uiState.isFilteringSelectedLineOnly,
                        isPinned = isPinned,
                        isFollowingBus = uiState.followingBusId == selectedBus.busId,
                        stopEtas = uiState.selectedRouteEtas,
                        selectedStopId = uiState.selectedStopId,
                        isRouteLoading = uiState.isRouteLoading,
                        onToggleFilterSelectedLineOnly = viewModel::toggleFilterSelectedLineOnly,
                        onTogglePin = {
                            if (!selectedBus.isInactiveRoutePlaceholder) {
                                viewModel.togglePinBus(selectedBus.busId)
                            }
                        },
                        onToggleFollowBus = viewModel::toggleFollowSelectedBus,
                        onSelectStop = viewModel::onStopItemClicked,
                        onViewedStopChanged = viewModel::onViewedRouteStopChanged,
                        onOpenRouteDrawer = { viewModel.selectActiveRouteLine(fromBusCard = true) },
                        onDismiss = { viewModel.clearSelectedBus() },
                    )
                }

                is MapSelectionState.StopSelected -> {
                    val stopGroup =
                        sel.stopGroupOverlay ?: com.example.taipeibus.data.SelectedStopGroupOverlay(
                            stopNameZh = sel.stopNameZh,
                            clusters = emptyList(),
                            selectedClusterCode = "A",
                        )
                    BusStopInfoSheet(
                        stopGroupOverlay = stopGroup,
                        stopEtas = uiState.selectedRouteEtas,
                        activeBusCountsByLineDirection = uiState.activeStopBusCountsByLineDirection,
                        totalServingActiveBusCount = uiState.totalServingActiveBusCount,
                        pinnedLineKeys = uiState.pinnedLineKeys,
                        isFilteringSelectedLineOnly = uiState.isFilteringSelectedLineOnly,
                        isLoading = uiState.isRouteLoading,
                        onSelectCluster = viewModel::selectStopCluster,
                        onSelectRouteFromStop = viewModel::selectRouteFromStop,
                        onToggleFilterSelectedLineOnly = viewModel::toggleFilterSelectedLineOnly,
                        onDismiss = { viewModel.clearSelectedBus() },
                        passingStopFilter = uiState.stopPassingFilter,
                        onOpenPassingStopFilterSearch = viewModel::openPassingStopFilterSearch,
                        onClearPassingStopFilter = { viewModel.updateStopPassingFilter(null) },
                    )
                }

                is MapSelectionState.YouBikeSelected -> {
                    SelectedYouBikeStationCard(
                        station = sel.station,
                        onDismiss = viewModel::clearSelectedYouBikeStation,
                    )
                }

                MapSelectionState.None -> Unit
            }
        }

        AnimatedVisibility(
            visible = uiState.isSearchOpen,
            enter = slideInVertically(initialOffsetY = { -it }),
            exit = slideOutVertically(targetOffsetY = { -it }),
            modifier = Modifier.fillMaxSize(),
        ) {
            BusSearchOverlay(
                query = uiState.searchQuery,
                selectedTab = uiState.searchFilterTab,
                results = uiState.searchResults,
                pinnedBusIds = uiState.pinnedBusIds,
                totalLiveBusesCount = uiState.buses.size,
                onQueryChange = viewModel::updateSearchQuery,
                onSelectTab = viewModel::selectSearchFilterTab,
                onSelectBusLine = viewModel::selectBusLineFromSearch,
                onSelectStop = viewModel::selectStopFromSearch,
                onSelectLicensePlate = viewModel::selectLicensePlateFromSearch,
                onTogglePinLine = viewModel::togglePinLine,
                onTogglePinBus = viewModel::togglePinBus,
                onClose = viewModel::closeSearch,
                passingFilterOriginStopName = uiState.passingFilterOriginStopName,
            )
        }

        AnimatedVisibility(
            visible = uiState.isSettingsOpen,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it }),
            modifier = Modifier.fillMaxSize(),
        ) {
            SettingsScreen(
                currentThemeMode = uiState.themeMode,
                isBusEnabled = uiState.isBusEnabled,
                isMetroEnabled = uiState.isMetroEnabled,
                isYouBikeEnabled = uiState.isYouBikeEnabled,
                is3dBuildingsEnabled = uiState.is3dBuildingsEnabled,
                building3dOpacityPercent = uiState.building3dOpacityPercent,
                building3dHeightScalePercent = uiState.building3dHeightScalePercent,
                busUpdateIntervalSeconds = uiState.busUpdateIntervalSeconds,
                etaUpdateIntervalSeconds = uiState.etaUpdateIntervalSeconds,
                youBikeUpdateIntervalSeconds = uiState.youBikeUpdateIntervalSeconds,
                userLocationUpdateIntervalSeconds = uiState.userLocationUpdateIntervalSeconds,
                tileStatus = uiState.tileBundleStatus,
                tileUpdateProgress = uiState.tileUpdateProgress,
                onSelectThemeMode = viewModel::setThemeMode,
                onToggleBus = viewModel::setBusEnabled,
                onToggleMetro = viewModel::setMetroEnabled,
                onToggleYouBike = viewModel::setYouBikeEnabled,
                onToggle3dBuildings = viewModel::set3dBuildingsEnabled,
                onSelectBuildingOpacityPercent = viewModel::setBuilding3dOpacityPercent,
                onSelectBuildingHeightScalePercent = viewModel::setBuilding3dHeightScalePercent,
                onSelectBusIntervalSeconds = viewModel::setBusUpdateIntervalSeconds,
                onSelectEtaIntervalSeconds = viewModel::setEtaUpdateIntervalSeconds,
                onSelectYouBikeIntervalSeconds = viewModel::setYouBikeUpdateIntervalSeconds,
                onSelectUserLocationIntervalSeconds = viewModel::setUserLocationUpdateIntervalSeconds,
                onStartManualTileUpdate = viewModel::startManualTileUpdate,
                onCancelTileUpdate = viewModel::cancelManualTileUpdate,
                onRestoreBundledTiles = viewModel::restoreBundledTiles,
                onNavigateBack = viewModel::closeSettings,
            )
        }
    }
}
