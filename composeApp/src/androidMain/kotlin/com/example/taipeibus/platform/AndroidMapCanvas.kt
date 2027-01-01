package com.example.taipeibus.platform

import android.graphics.PointF
import android.graphics.RectF
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.taipeibus.map.GeoJsonSerializer
import com.example.taipeibus.map.MapControllerHelper
import com.example.taipeibus.map.MapRenderLoopController
import com.example.taipeibus.map.MapStyleLayerManager
import com.example.taipeibus.map.MapTileNetworkConfig
import com.example.taipeibus.ui.BusMapUiState
import com.example.taipeibus.ui.BusMapViewModel
import com.example.taipeibus.ui.MapCameraCommand
import com.example.taipeibus.ui.UserLocationState
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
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
actual fun PlatformMapCanvas(
    uiState: BusMapUiState,
    viewModel: BusMapViewModel,
    onMapInteracted: () -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    remember(context) {
        val appContext = context.applicationContext
        MapLibre.getInstance(appContext)
        MapTileNetworkConfig.ensureInitialized(appContext)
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
    val currentIsAllBusStopsEnabled by rememberUpdatedState(uiState.isAllBusStopsEnabled)
    val currentHasClickableRouteLines by rememberUpdatedState(
        uiState.selectedRoute != null ||
            uiState.activeStopCluster != null ||
            uiState.pinnedLineKeys.isNotEmpty(),
    )
    val currentOnSelectBusFromMap by rememberUpdatedState { busId: String ->
        viewModel.selectBusById(busId = busId, moveCamera = false)
    }
    val currentOnMapStopClicked by rememberUpdatedState(viewModel::onMapStopClicked)
    val currentOnMapAllBusStopClicked by rememberUpdatedState(viewModel::onMapAllBusStopClicked)
    val currentOnMapRouteLineClicked by rememberUpdatedState(viewModel::onMapRouteLineClicked)
    val currentOnSelectPinnedLineFromMap by rememberUpdatedState(viewModel::selectPinnedLine)
    val currentOnSelectYouBike by rememberUpdatedState(viewModel::selectYouBikeStation)
    val currentOnUserPan by rememberUpdatedState {
        onMapInteracted()
        viewModel.onUserGesturePanOrFling()
    }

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
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            renderLoopController.mapView = null
        }
    }

    LaunchedEffect(mapLibreMap, uiState.styleJson, uiState.styleVersion) {
        val map = mapLibreMap ?: return@LaunchedEffect
        val json = uiState.styleJson ?: return@LaunchedEffect
        if (appliedStyleVersion == uiState.styleVersion && styleReady) return@LaunchedEffect

        appliedStyleVersion = uiState.styleVersion

        map.setStyle(Style.Builder().fromJson(json)) { loadedStyle ->
            MapStyleLayerManager.setupTransitSourcesAndLayers(
                context = context,
                style = loadedStyle,
                isDarkTheme = uiState.isDarkTheme,
                isBusEnabled = uiState.isBusEnabled,
                isAllBusStopsEnabled = uiState.isAllBusStopsEnabled,
                isYouBikeEnabled = uiState.isYouBikeEnabled,
                isMetroEnabled = uiState.isMetroEnabled,
                is3dBuildingsEnabled = uiState.is3dBuildingsEnabled,
                building3dOpacityPercent = uiState.building3dOpacityPercent,
                building3dHeightScalePercent = uiState.building3dHeightScalePercent,
            )

            viewModel.metroBundleFlow.value?.let { metro ->
                MapStyleLayerManager.ensureMetroExitBadgeImages(
                    context = context,
                    style = loadedStyle,
                    badges = metro.exitBadges,
                )
            }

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

    LaunchedEffect(styleReadyVersion, uiState.isAllBusStopsEnabled) {
        if (!styleReady) return@LaunchedEffect
        mapLibreMap?.style?.let {
            MapStyleLayerManager.updateAllBusStopsLayersVisibility(
                it,
                uiState.isAllBusStopsEnabled,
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

    val isStationSelected = uiState.selectedStopGroup != null
    val isLineSelected = uiState.selectedRoute != null
    LaunchedEffect(styleReadyVersion, isStationSelected, isLineSelected) {
        if (!styleReady) return@LaunchedEffect
        mapLibreMap?.style?.let {
            MapStyleLayerManager.updateSelectionLabelZoomThresholds(
                style = it,
                isStationSelected = isStationSelected,
                isLineSelected = isLineSelected,
            )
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

    var hydratedMetroStyleVersion by remember { mutableIntStateOf(-1) }
    LaunchedEffect(styleReadyVersion, uiState.isMetroEnabled) {
        if (!styleReady || !uiState.isMetroEnabled) return@LaunchedEffect
        if (hydratedMetroStyleVersion == styleReadyVersion) return@LaunchedEffect
        viewModel.metroBundleFlow.collect { metro ->
            if (metro == null) return@collect
            val style = mapLibreMap?.style ?: return@collect
            MapStyleLayerManager.ensureMetroExitBadgeImages(
                context = context,
                style = style,
                badges = metro.exitBadges,
            )
            style.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_METRO_STRUCTURES)
                ?.setGeoJson(metro.structuresGeoJson)
            style.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_METRO_LINES)
                ?.setGeoJson(metro.linesGeoJson)
            style.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_METRO_STATIONS)
                ?.setGeoJson(metro.stationsGeoJson)
            style.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_METRO_EXITS)
                ?.setGeoJson(metro.exitsGeoJson)
            hydratedMetroStyleVersion = styleReadyVersion
        }
    }

    LaunchedEffect(styleReadyVersion) {
        if (!styleReady) return@LaunchedEffect
        launch {
            viewModel.busesGeoJsonFlow.collect { json ->
                mapLibreMap?.style?.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_BUSES)
                    ?.setGeoJson(json)
            }
        }
        launch {
            viewModel.highlightedBusesGeoJsonFlow.collect { json ->
                mapLibreMap?.style?.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_BUSES_HIGHLIGHTED)
                    ?.setGeoJson(json)
            }
        }
        launch {
            viewModel.pinnedRoutesLineGeoJsonFlow.collect { json ->
                mapLibreMap?.style?.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_PINNED_ROUTES_LINE)
                    ?.setGeoJson(json)
            }
        }
        launch {
            viewModel.oppositeRouteLineGeoJsonFlow.collect { json ->
                mapLibreMap?.style?.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_OPPOSITE_ROUTE_LINE)
                    ?.setGeoJson(json)
            }
        }
        launch {
            viewModel.oppositeStopsGeoJsonFlow.collect { json ->
                mapLibreMap?.style?.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_OPPOSITE_ROUTE_STOPS)
                    ?.setGeoJson(json)
            }
        }
        launch {
            viewModel.routeLineGeoJsonFlow.collect { json ->
                mapLibreMap?.style?.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_ROUTE_LINE)
                    ?.setGeoJson(json)
            }
        }
        launch {
            viewModel.stopsGeoJsonFlow.collect { json ->
                mapLibreMap?.style?.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_ROUTE_STOPS)
                    ?.setGeoJson(json)
            }
        }
        launch {
            viewModel.allBusStopsGeoJsonFlow.collect { json ->
                mapLibreMap?.style?.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_ALL_BUS_STOPS)
                    ?.setGeoJson(json)
            }
        }
        launch {
            viewModel.youBikeRenderFlow.collectLatest { payload ->
                mapLibreMap?.style
                    ?.getSourceAs<GeoJsonSource>(MapStyleLayerManager.SOURCE_YOUBIKE)
                    ?.setGeoJson(payload.geoJson)
            }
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

    AndroidView(
        factory = { mapView },
        modifier = modifier,
        update = { view ->
            if (mapLibreMap == null) {
                view.getMapAsync { map ->
                    mapLibreMap = map
                    MapControllerHelper.applyTaiwanCameraConstraints(map)
                    MapControllerHelper.syncCameraViewportToViewModel(map, viewModel)
                    var lastMoveSyncElapsedMs = 0L

                    map.addOnCameraMoveStartedListener { reason ->
                        renderLoopController.onCameraMoveStarted()
                        viewModel.setCameraMoving(true)
                        if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
                            currentOnUserPan()
                        }
                    }

                    map.addOnCameraMoveListener {
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastMoveSyncElapsedMs >= 120L) {
                            lastMoveSyncElapsedMs = now
                            MapControllerHelper.syncCameraViewportToViewModel(map, viewModel)
                        }
                    }

                    map.addOnCameraIdleListener {
                        MapControllerHelper.syncCameraViewportToViewModel(map, viewModel)
                        viewModel.setCameraMoving(false)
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
                        val bestHighlightedBusId = nearestFeature(map, screenPoint, highlightedBusFeatures)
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
                        val topStopFeature = nearestFeature(map, screenPoint, stopFeatures)
                        val clickedStopId = topStopFeature
                            ?.getNumberProperty(GeoJsonSerializer.PROP_STOP_ID)?.toInt()
                        val clickedClusterCode = topStopFeature
                            ?.getStringProperty(GeoJsonSerializer.PROP_STOP_CLUSTER_CODE)
                        if (clickedStopId != null) {
                            currentOnMapStopClicked(clickedStopId, clickedClusterCode)
                            return@addOnMapClickListener true
                        }

                        // 3. Third priority: Active, Stop-Serving, or Pinned route lines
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

                        // 4. Fourth priority: Other (unrelated) buses
                        if (currentIsBusEnabled) {
                            val otherBusFeatures = map.queryRenderedFeatures(
                                hitBox,
                                *MapStyleLayerManager.OTHER_BUS_CLICK_LAYERS,
                            )
                            val clickedOtherBusId = nearestFeature(map, screenPoint, otherBusFeatures)
                                ?.getStringProperty(GeoJsonSerializer.PROP_BUS_ID)
                            if (!clickedOtherBusId.isNullOrBlank()) {
                                currentOnSelectBusFromMap(clickedOtherBusId)
                                return@addOnMapClickListener true
                            }
                        }

                        // 4b. All bus stops layer (when toggled on)
                        if (currentIsAllBusStopsEnabled) {
                            val allStopFeatures = map.queryRenderedFeatures(
                                hitBox,
                                MapStyleLayerManager.LAYER_ALL_BUS_STOPS_ICON,
                            )
                            val topAllStop = nearestFeature(map, screenPoint, allStopFeatures)
                            val allStopId = topAllStop
                                ?.getNumberProperty(GeoJsonSerializer.PROP_STOP_ID)?.toInt()
                            val allStopName = topAllStop
                                ?.getStringProperty(GeoJsonSerializer.PROP_STOP_NAME)
                            if (allStopId != null && allStopId > 0) {
                                currentOnMapAllBusStopClicked(allStopId, allStopName)
                                return@addOnMapClickListener true
                            }
                        }

                        // 5. Fifth priority: YouBike stations
                        val youBikeFeatures = map.queryRenderedFeatures(
                            hitBox,
                            MapStyleLayerManager.LAYER_YOUBIKE_SELECTED,
                            MapStyleLayerManager.LAYER_YOUBIKE_STATIONS,
                        )
                        val clickedYouBikeNo = nearestFeature(map, screenPoint, youBikeFeatures)
                            ?.getStringProperty(GeoJsonSerializer.PROP_YB_NO)
                        if (!clickedYouBikeNo.isNullOrBlank()) {
                            currentOnSelectYouBike(clickedYouBikeNo)
                            return@addOnMapClickListener true
                        }

                        false
                    }
                }
            }
        },
    )
}

/**
 * Returns the point feature whose anchor is closest (in screen px) to [tap]. Ties within 0.5px
 * go to the higher `tier`. MapLibre Native does not guarantee result order across layers, so
 * we never rely on `firstOrNull()` of a query.
 */
private fun nearestFeature(
    map: MapLibreMap,
    tap: PointF,
    features: List<org.maplibre.geojson.Feature>,
): org.maplibre.geojson.Feature? {
    var best: org.maplibre.geojson.Feature? = null
    var bestDist = Float.MAX_VALUE
    var bestTier = Int.MIN_VALUE
    for (f in features) {
        val point = f.geometry() as? org.maplibre.geojson.Point ?: continue
        val p = map.projection.toScreenLocation(LatLng(point.latitude(), point.longitude()))
        val d = kotlin.math.hypot(p.x - tap.x, p.y - tap.y)
        val tier = f.getNumberProperty(GeoJsonSerializer.PROP_TIER)?.toInt() ?: 0
        if (d < bestDist - 0.5f || (kotlin.math.abs(d - bestDist) <= 0.5f && tier > bestTier)) {
            best = f; bestDist = d; bestTier = tier
        }
    }
    return best ?: features.firstOrNull()
}
