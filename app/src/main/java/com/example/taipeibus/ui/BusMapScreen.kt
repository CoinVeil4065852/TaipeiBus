package com.example.taipeibus.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.PointF
import android.graphics.RectF
import android.location.Location
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.taipeibus.data.BusInfo
import com.example.taipeibus.data.BusRouteMeta
import com.example.taipeibus.data.BusStop
import com.example.taipeibus.data.EtaStatusCategory
import com.example.taipeibus.data.SelectedBusRouteOverlay
import com.example.taipeibus.data.StopEtaInfo
import com.example.taipeibus.data.YouBikeStation
import com.example.taipeibus.map.BusMarkerBitmaps
import com.example.taipeibus.map.BusMarkerBitmaps.BusVisualVariant
import com.example.taipeibus.map.OfflineTileHelper
import com.example.taipeibus.ui.theme.isAppInDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.location.LocationComponent
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.LocationComponentOptions
import org.maplibre.android.location.engine.LocationEngine
import org.maplibre.android.location.engine.LocationEngineCallback
import org.maplibre.android.location.engine.LocationEngineRequest
import org.maplibre.android.location.engine.LocationEngineResult
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.location.modes.RenderMode
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.FillExtrusionLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource
import kotlin.math.pow
import kotlin.time.Duration.Companion.seconds

// Note: MapLibre's MapRenderer.setMaximumFps(fps) ignores values <= 0 (`if (maximumFps <= 0) return;`).
// Passing Int.MAX_VALUE sets expectedRenderTime to ~0.46ns, completely disabling Thread.sleep in onDrawFrame
// so the GL render thread runs uncapped at the display's native refresh rate (e.g., 120Hz).
private const val MAP_FPS_UNCAPPED = Int.MAX_VALUE

private const val SOURCE_BUSES = "taipei-buses-source"
private const val SOURCE_BUSES_HIGHLIGHTED = "taipei-buses-highlighted-source"
private const val SOURCE_ROUTE_LINE = "taipei-selected-route-line-source"
private const val SOURCE_ROUTE_STOPS = "taipei-selected-route-stops-source"
private const val SOURCE_YOUBIKE = "taipei-youbike-source"

private const val LAYER_BUILDING_3D = "building-3d"

// Background layer: other buses
private const val LAYER_OTHER_BUSES_ICON = "taipei-other-buses-icon-layer"
private const val LAYER_OTHER_BUSES_LABEL = "taipei-other-buses-label-layer"

// YouBike layers (visible when zoomed in >= 14.0, overlap allowed)
private const val LAYER_YOUBIKE_STATIONS = "taipei-youbike-stations-layer"
private const val LAYER_YOUBIKE_SELECTED = "taipei-youbike-selected-layer"

// Foreground layers: selected route line & stations (appear IN FRONT of other buses)
private const val LAYER_ROUTE_CASING = "taipei-route-line-casing-layer"
private const val LAYER_ROUTE_LINE = "taipei-route-line-layer"
private const val LAYER_ROUTE_STOPS = "taipei-route-stops-layer"
private const val LAYER_ROUTE_STOP_SELECTED = "taipei-route-stop-selected-layer"

// Topmost layers: same-line buses, pinned buses, and selected bus
private const val LAYER_SAMELINE_BUSES_ICON = "taipei-sameline-buses-icon-layer"
private const val LAYER_SAMELINE_BUSES_LABEL = "taipei-sameline-buses-label-layer"
private const val LAYER_PINNED_BUSES_ICON = "taipei-pinned-buses-icon-layer"
private const val LAYER_PINNED_BUSES_LABEL = "taipei-pinned-buses-label-layer"
private const val LAYER_SELECTED_BUS_ICON = "taipei-selected-bus-icon-layer"
private const val LAYER_SELECTED_BUS_LABEL = "taipei-selected-bus-label-layer"

private val ALL_BUS_ICON_AND_LABEL_LAYERS = arrayOf(
    LAYER_OTHER_BUSES_ICON,
    LAYER_OTHER_BUSES_LABEL,
    LAYER_SAMELINE_BUSES_ICON,
    LAYER_SAMELINE_BUSES_LABEL,
    LAYER_PINNED_BUSES_ICON,
    LAYER_PINNED_BUSES_LABEL,
    LAYER_SELECTED_BUS_ICON,
    LAYER_SELECTED_BUS_LABEL,
)

private val ALL_BUS_CLICK_LAYERS = arrayOf(
    LAYER_SELECTED_BUS_ICON,
    LAYER_SELECTED_BUS_LABEL,
    LAYER_PINNED_BUSES_ICON,
    LAYER_PINNED_BUSES_LABEL,
    LAYER_SAMELINE_BUSES_ICON,
    LAYER_SAMELINE_BUSES_LABEL,
    LAYER_OTHER_BUSES_ICON,
    LAYER_OTHER_BUSES_LABEL,
)

private class MapRenderLoopController {
    var mapView: MapView? = null
    var isTouchActive: Boolean = false
    var isCameraMoving: Boolean = false
    var isBusAnimating: Boolean = false
    private var lastAppliedFps: Int = -1

    fun attach(view: MapView) {
        mapView = view
        lastAppliedFps = -1
        syncFps()
    }

    fun onTouchChanged(active: Boolean) {
        if (isTouchActive != active) {
            isTouchActive = active
            syncFps()
        }
    }

    fun onCameraMoveStarted() {
        if (!isCameraMoving) {
            isCameraMoving = true
            syncFps()
        }
    }

    fun onCameraIdle() {
        if (isCameraMoving) {
            isCameraMoving = false
            syncFps()
        }
    }

    fun onBusAnimatingChanged(animating: Boolean) {
        if (isBusAnimating != animating) {
            isBusAnimating = animating
            syncFps()
        }
    }

    fun syncFps() {
        val view = mapView ?: return
        if (lastAppliedFps != MAP_FPS_UNCAPPED) {
            lastAppliedFps = MAP_FPS_UNCAPPED
            view.setMaximumFps(MAP_FPS_UNCAPPED)
        }
    }
}

@Composable
fun BusMapScreen(
    modifier: Modifier = Modifier,
    viewModel: BusMapViewModel = viewModel(),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    remember(context) {
        MapLibre.getInstance(context.applicationContext)
    }

    // Location permission check & request launcher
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
        val granted = hasAnyLocationPermission(context)
        viewModel.updateLocationPermission(granted)
    }

    val renderLoopController = remember(context) { MapRenderLoopController() }

    val mapView = remember(context, renderLoopController) {
        val options = MapLibreMapOptions.createFromAttributes(context)
            .compassEnabled(false)
            .logoEnabled(false)
            .attributionEnabled(false)
            .rotateGesturesEnabled(true)
            .tiltGesturesEnabled(true)
            .camera(
                CameraPosition.Builder()
                    .target(LatLng(OfflineTileHelper.TAIPEI_MAIN_STATION_LAT, OfflineTileHelper.TAIPEI_MAIN_STATION_LON))
                    .zoom(14.5)
                    .tilt(52.0)
                    .bearing(0.0)
                    .build(),
            )
        object : MapView(context, options) {
            override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN,
                    MotionEvent.ACTION_POINTER_DOWN,
                    MotionEvent.ACTION_MOVE,
                    -> renderLoopController.onTouchChanged(true)
                    MotionEvent.ACTION_UP,
                    MotionEvent.ACTION_CANCEL,
                    -> renderLoopController.onTouchChanged(false)
                }
                return super.dispatchTouchEvent(ev)
            }
        }.apply {
            onCreate(null)
            renderLoopController.attach(this)
        }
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
    var isZoomBelowYouBikeThreshold by remember { mutableStateOf(false) }
    val currentIsBusEnabled by rememberUpdatedState(uiState.isBusEnabled)
    val currentOnSelectBus by rememberUpdatedState(viewModel::selectBusById)
    val currentOnSelectStop by rememberUpdatedState(viewModel::selectStop)
    val currentOnSelectRouteLine by rememberUpdatedState(viewModel::selectActiveRouteLine)
    val currentOnSelectYouBike by rememberUpdatedState(viewModel::selectYouBikeStation)
    val currentOnClearSelection by rememberUpdatedState {
        if (uiState.selectedYouBikeStation != null) {
            viewModel.clearSelectedYouBikeStation()
        } else {
            viewModel.clearSelectedBus()
        }
    }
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
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Load or reload map style when styleJson / styleVersion updates
    LaunchedEffect(mapLibreMap, uiState.styleJson, uiState.styleVersion) {
        val map = mapLibreMap ?: return@LaunchedEffect
        val json = uiState.styleJson ?: return@LaunchedEffect
        if (appliedStyleVersion == uiState.styleVersion && styleReady) return@LaunchedEffect

        appliedStyleVersion = uiState.styleVersion
        synchronized(registeredYouBikeSprites) {
            registeredYouBikeSprites.clear()
        }

        map.setStyle(Style.Builder().fromJson(json)) { loadedStyle ->
            setupTransitSourcesAndLayers(
                context = context,
                style = loadedStyle,
                isDarkTheme = uiState.isDarkTheme,
                isBusEnabled = uiState.isBusEnabled,
                isYouBikeEnabled = uiState.isYouBikeEnabled,
                is3dBuildingsEnabled = uiState.is3dBuildingsEnabled,
                building3dOpacityPercent = uiState.building3dOpacityPercent,
                building3dHeightScalePercent = uiState.building3dHeightScalePercent,
            )

            // Re-populate current GeoJSON data immediately after a style reload
            loadedStyle.getSourceAs<GeoJsonSource>(SOURCE_BUSES)
                ?.setGeoJson(viewModel.busesGeoJsonFlow.value)
            loadedStyle.getSourceAs<GeoJsonSource>(SOURCE_BUSES_HIGHLIGHTED)
                ?.setGeoJson(viewModel.highlightedBusesGeoJsonFlow.value)
            loadedStyle.getSourceAs<GeoJsonSource>(SOURCE_ROUTE_LINE)
                ?.setGeoJson(viewModel.routeLineGeoJsonFlow.value)
            loadedStyle.getSourceAs<GeoJsonSource>(SOURCE_ROUTE_STOPS)
                ?.setGeoJson(viewModel.stopsGeoJsonFlow.value)

            syncCameraViewportToViewModel(map, viewModel)
            styleReadyVersion++
        }
    }

    // Activate native MapLibre LocationComponent and forward LocationEngine updates directly to ViewModel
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
            enableMapLocationComponent(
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

            startMapLocationEngineForwarding(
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

            onDispose {
                runCatching { engine?.removeLocationUpdates(callback) }
            }
        }
    }

    // Only set RenderMode.COMPASS when isFollowingUser is true (use RenderMode.NORMAL otherwise)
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

    // Toggle Bus layer visibility when isBusEnabled changes
    LaunchedEffect(styleReadyVersion, uiState.isBusEnabled) {
        if (!styleReady) return@LaunchedEffect
        val style = mapLibreMap?.style ?: return@LaunchedEffect
        val vis = if (uiState.isBusEnabled) Property.VISIBLE else Property.NONE
        ALL_BUS_ICON_AND_LABEL_LAYERS.forEach { layerId ->
            style.getLayer(layerId)?.setProperties(PropertyFactory.visibility(vis))
        }
        if (!uiState.isBusEnabled) {
            style.getLayer(LAYER_ROUTE_CASING)?.setProperties(PropertyFactory.visibility(Property.NONE))
            style.getLayer(LAYER_ROUTE_LINE)?.setProperties(PropertyFactory.visibility(Property.NONE))
            style.getLayer(LAYER_ROUTE_STOPS)?.setProperties(PropertyFactory.visibility(Property.NONE))
            style.getLayer(LAYER_ROUTE_STOP_SELECTED)?.setProperties(PropertyFactory.visibility(Property.NONE))
        } else {
            style.getLayer(LAYER_ROUTE_CASING)?.setProperties(PropertyFactory.visibility(Property.VISIBLE))
            style.getLayer(LAYER_ROUTE_LINE)?.setProperties(PropertyFactory.visibility(Property.VISIBLE))
            style.getLayer(LAYER_ROUTE_STOPS)?.setProperties(PropertyFactory.visibility(Property.VISIBLE))
            style.getLayer(LAYER_ROUTE_STOP_SELECTED)?.setProperties(PropertyFactory.visibility(Property.VISIBLE))
        }
    }

    // Toggle YouBike layer visibility when isYouBikeEnabled changes
    LaunchedEffect(styleReadyVersion, uiState.isYouBikeEnabled) {
        if (!styleReady) return@LaunchedEffect
        val style = mapLibreMap?.style ?: return@LaunchedEffect
        val vis = if (uiState.isYouBikeEnabled) Property.VISIBLE else Property.NONE
        style.getLayer(LAYER_YOUBIKE_STATIONS)?.setProperties(PropertyFactory.visibility(vis))
        style.getLayer(LAYER_YOUBIKE_SELECTED)?.setProperties(PropertyFactory.visibility(vis))
    }

    // Apply 3D Building settings dynamically to the "building-3d" FillExtrusionLayer
    LaunchedEffect(
        styleReadyVersion,
        uiState.is3dBuildingsEnabled,
        uiState.building3dOpacityPercent,
        uiState.building3dHeightScalePercent,
    ) {
        if (!styleReady) return@LaunchedEffect
        val style = mapLibreMap?.style ?: return@LaunchedEffect
        apply3dBuildingSettingsToStyle(
            style = style,
            enabled = uiState.is3dBuildingsEnabled,
            opacityPercent = uiState.building3dOpacityPercent,
            heightScalePercent = uiState.building3dHeightScalePercent,
        )
    }

    // Collect pre-built GeoJSON strings from ViewModel background flows and push directly to MapLibre
    LaunchedEffect(styleReadyVersion) {
        if (!styleReady) return@LaunchedEffect
        viewModel.busesGeoJsonFlow.collect { json ->
            val style = mapLibreMap?.style ?: return@collect
            style.getSourceAs<GeoJsonSource>(SOURCE_BUSES)?.setGeoJson(json)
        }
    }

    LaunchedEffect(styleReadyVersion) {
        if (!styleReady) return@LaunchedEffect
        viewModel.highlightedBusesGeoJsonFlow.collect { json ->
            val style = mapLibreMap?.style ?: return@collect
            style.getSourceAs<GeoJsonSource>(SOURCE_BUSES_HIGHLIGHTED)?.setGeoJson(json)
        }
    }

    LaunchedEffect(styleReadyVersion) {
        if (!styleReady) return@LaunchedEffect
        viewModel.routeLineGeoJsonFlow.collect { json ->
            val style = mapLibreMap?.style ?: return@collect
            style.getSourceAs<GeoJsonSource>(SOURCE_ROUTE_LINE)?.setGeoJson(json)
        }
    }

    LaunchedEffect(styleReadyVersion) {
        if (!styleReady) return@LaunchedEffect
        viewModel.stopsGeoJsonFlow.collect { json ->
            val style = mapLibreMap?.style ?: return@collect
            style.getSourceAs<GeoJsonSource>(SOURCE_ROUTE_STOPS)?.setGeoJson(json)
        }
    }

    // Single unified collector for YouBike: generate missing bitmaps on Dispatchers.Default,
    // then register images and update GeoJsonSource on the main thread.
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
            style.getSourceAs<GeoJsonSource>(SOURCE_YOUBIKE)?.setGeoJson(json)
        }
    }

    // Imperatively collect followedBusPoseFlow without Compose recompositions, updating camera via moveCamera()
    LaunchedEffect(styleReadyVersion, uiState.followingBusId) {
        if (!styleReady) return@LaunchedEffect
        val map = mapLibreMap ?: return@LaunchedEffect
        if (uiState.followingBusId == null) return@LaunchedEffect

        viewModel.followedBusPoseFlow.collect { pose ->
            if (pose == null) return@collect
            val currentPos = map.cameraPosition
            val targetZoom = currentPos.zoom.coerceAtLeast(15.6)
            map.moveCamera(
                CameraUpdateFactory.newCameraPosition(
                    CameraPosition.Builder(currentPos)
                        .target(LatLng(pose.latitude, pose.longitude))
                        .zoom(targetZoom)
                        .build(),
                ),
            )
        }
    }

    // Center camera when a static route is selected from search without a live bus
    LaunchedEffect(
        styleReadyVersion,
        uiState.selectedRoute?.bus?.busId,
        uiState.selectedRoute?.bus?.goBack,
    ) {
        if (!styleReady) return@LaunchedEffect
        val map = mapLibreMap ?: return@LaunchedEffect
        val route = uiState.selectedRoute ?: return@LaunchedEffect
        if (route.bus.isInactiveRoutePlaceholder) {
            fitRouteBounds(map, route)
        }
    }

    // Follow user's current location when enabled
    LaunchedEffect(styleReadyVersion, uiState.isFollowingUser) {
        if (!styleReady || !uiState.isFollowingUser) return@LaunchedEffect
        val map = mapLibreMap ?: return@LaunchedEffect
        viewModel.userLocationFlow.collect { userLoc ->
            if (userLoc == null) return@collect
            val currentPos = map.cameraPosition
            val targetZoom = currentPos.zoom.coerceAtLeast(15.6)
            map.animateCamera(
                CameraUpdateFactory.newCameraPosition(
                    CameraPosition.Builder(currentPos)
                        .target(LatLng(userLoc.latitude, userLoc.longitude))
                        .zoom(targetZoom)
                        .build(),
                ),
                450,
            )
        }
    }

    // Center camera on selected bus stop when clicked from map or bottom list
    LaunchedEffect(styleReadyVersion, uiState.selectedStopId) {
        if (!styleReady) return@LaunchedEffect
        val stopId = uiState.selectedStopId ?: return@LaunchedEffect
        val route = uiState.selectedRoute ?: return@LaunchedEffect
        val stop = route.stops.firstOrNull { it.id == stopId } ?: return@LaunchedEffect
        val map = mapLibreMap ?: return@LaunchedEffect

        val currentPos = map.cameraPosition
        val targetZoom = currentPos.zoom.coerceAtLeast(15.8)
        map.animateCamera(
            CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder(currentPos)
                    .target(LatLng(stop.latitude, stop.longitude))
                    .zoom(targetZoom)
                    .build(),
            ),
            380,
        )
    }

    // Center camera on selected YouBike station when clicked
    LaunchedEffect(styleReadyVersion, uiState.selectedYouBikeStation?.stationNo) {
        if (!styleReady) return@LaunchedEffect
        val station = uiState.selectedYouBikeStation ?: return@LaunchedEffect
        val map = mapLibreMap ?: return@LaunchedEffect

        val currentPos = map.cameraPosition
        val targetZoom = currentPos.zoom.coerceAtLeast(15.8)
        map.animateCamera(
            CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder(currentPos)
                    .target(LatLng(station.latitude, station.longitude))
                    .zoom(targetZoom)
                    .build(),
            ),
            380,
        )
    }

    // Toggle 3D / 2D camera tilt
    LaunchedEffect(styleReadyVersion, uiState.is3dMode) {
        if (!styleReady) return@LaunchedEffect
        val map = mapLibreMap ?: return@LaunchedEffect
        val current = map.cameraPosition
        val targetTilt = if (uiState.is3dMode) 52.0 else 0.0
        map.animateCamera(
            CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder(current)
                    .tilt(targetTilt)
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
                        isZoomBelowYouBikeThreshold = map.cameraPosition.zoom < 13.8
                        syncCameraViewportToViewModel(map, viewModel)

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
                                syncCameraViewportToViewModel(map, viewModel)
                            }
                        }

                        map.addOnCameraIdleListener {
                            val pos = map.cameraPosition
                            val belowThreshold = pos.zoom < 13.8
                            if (isZoomBelowYouBikeThreshold != belowThreshold) {
                                isZoomBelowYouBikeThreshold = belowThreshold
                            }
                            syncCameraViewportToViewModel(map, viewModel)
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

                            // 1. Check if a bus was tapped (only when bus feature is enabled)
                            val busFeatures = if (currentIsBusEnabled) {
                                map.queryRenderedFeatures(
                                    hitBox,
                                    *ALL_BUS_CLICK_LAYERS,
                                )
                            } else {
                                emptyList()
                            }
                            val clickedBusId = busFeatures.firstOrNull()
                                ?.getStringProperty(BusMapViewModel.PROP_BUS_ID)

                            if (!clickedBusId.isNullOrBlank()) {
                                currentOnSelectBus(clickedBusId)
                                val currentZoom = map.cameraPosition.zoom
                                map.animateCamera(
                                    CameraUpdateFactory.newLatLngZoom(
                                        latLng,
                                        currentZoom.coerceAtLeast(15.2),
                                    ),
                                    450,
                                )
                                return@addOnMapClickListener true
                            }

                            // 2. Check if a bus stop on the active route was tapped
                            val stopFeatures = map.queryRenderedFeatures(
                                hitBox,
                                LAYER_ROUTE_STOP_SELECTED,
                                LAYER_ROUTE_STOPS,
                            )
                            val clickedStopId = stopFeatures.firstOrNull()
                                ?.getNumberProperty(BusMapViewModel.PROP_STOP_ID)
                                ?.toInt()

                            if (clickedStopId != null) {
                                currentOnSelectStop(clickedStopId)
                                return@addOnMapClickListener true
                            }

                            // 3. Check if the active bus route line path was tapped
                            if (uiState.isBusEnabled && uiState.selectedRoute != null) {
                                val routeLineHitBox = RectF(
                                    screenPoint.x - 24f * dp,
                                    screenPoint.y - 24f * dp,
                                    screenPoint.x + 24f * dp,
                                    screenPoint.y + 24f * dp,
                                )
                                val routeLineFeatures = map.queryRenderedFeatures(
                                    routeLineHitBox,
                                    LAYER_ROUTE_LINE,
                                    LAYER_ROUTE_CASING,
                                )
                                if (routeLineFeatures.isNotEmpty()) {
                                    currentOnSelectRouteLine()
                                    return@addOnMapClickListener true
                                }
                            }

                            // 4. Check if a YouBike station was tapped
                            val youBikeFeatures = map.queryRenderedFeatures(
                                hitBox,
                                LAYER_YOUBIKE_SELECTED,
                                LAYER_YOUBIKE_STATIONS,
                            )
                            val clickedYouBikeNo = youBikeFeatures.firstOrNull()
                                ?.getStringProperty(BusMapViewModel.PROP_YB_NO)

                            if (!clickedYouBikeNo.isNullOrBlank()) {
                                currentOnSelectYouBike(clickedYouBikeNo)
                                return@addOnMapClickListener true
                            }

                            // 5. Otherwise clear selection
                            currentOnClearSelection()
                            true
                        }
                    }
                }
            },
        )

        // Upper-right icon buttons row (Search, Bus toggle, Location, YouBike toggle, 3D/2D, Refresh, Settings)
        TopRightIconButtonsRow(
            isBusEnabled = uiState.isBusEnabled,
            isFollowingUser = uiState.isFollowingUser,
            isYouBikeEnabled = uiState.isYouBikeEnabled,
            is3dMode = uiState.is3dMode,
            isRefreshing = uiState.isRefreshing,
            onOpenSearch = viewModel::openSearch,
            onToggleBus = viewModel::toggleBusEnabled,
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

        // Top banners column (YouBike zoom hint, Active Line-Only Filter banner, Pinned buses row)
        Column(
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = statusBarTop + 62.dp, start = 12.dp, end = 12.dp),
        ) {
            if (uiState.isYouBikeEnabled && isZoomBelowYouBikeThreshold) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    tonalElevation = 4.dp,
                    shadowElevation = 4.dp,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.PedalBike,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "放大地圖以顯示雙北 YouBike 站點 (${uiState.youBikeStationCount} 站)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            // Active Line-Only Filter pill banner
            val activeRouteName = uiState.selectedBus?.routeName ?: uiState.selectedRoute?.bus?.routeName
            if (uiState.isFilteringSelectedLineOnly && !activeRouteName.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFFE65100),
                    contentColor = Color.White,
                    shadowElevation = 5.dp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { viewModel.disableFilterSelectedLineOnly() },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.FilterAlt,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "僅顯示 $activeRouteName 路線公車 (${uiState.sameLineBusCount} 輛)",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = AppIcons.Close,
                            contentDescription = "顯示全部公車",
                            tint = Color.White.copy(alpha = 0.9f),
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }

            if (uiState.isBusEnabled && uiState.pinnedBusIds.isNotEmpty()) {
                PinnedBusesRow(
                    pinnedBusIds = uiState.pinnedBusIds,
                    busesById = uiState.busesById,
                    selectedBusId = uiState.selectedBus?.busId,
                    onSelectPinnedBus = viewModel::selectBusById,
                    onUnpinBus = viewModel::togglePinBus,
                    onClearAllPinned = viewModel::clearAllPinnedBuses,
                )
            }
        }

        // Loading indicator on initial fetch
        if (uiState.isLoading && uiState.isBusEnabled) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                modifier = Modifier.align(Alignment.Center),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.6.dp,
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Text(
                        text = "正在載入臺北市即時公車與離線地圖…",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }

        // Error banner if network fails
        uiState.errorMessage?.let { errorMsg ->
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = statusBarTop + 68.dp, start = 16.dp, end = 16.dp),
            ) {
                Text(
                    text = errorMsg,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }

        // Bottom Sheet Card for selected bus (or selected route from search) OR selected YouBike station
        val hasBusOrRouteSelection = uiState.selectedBus != null || uiState.selectedRoute != null
        AnimatedVisibility(
            visible = hasBusOrRouteSelection || uiState.selectedYouBikeStation != null,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it }),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
        ) {
            val selectedBus = uiState.selectedBus
            val selectedRoute = uiState.selectedRoute
            val selectedYouBike = uiState.selectedYouBikeStation

            when {
                (uiState.isRouteDrawerOpen || selectedBus == null) && selectedRoute != null -> {
                    BusLineDrawer(
                        routeSelection = selectedRoute,
                        allRoutes = uiState.allRoutes,
                        sameLineBusCount = uiState.sameLineBusCount,
                        isFilteringSelectedLineOnly = uiState.isFilteringSelectedLineOnly,
                        stopEtas = uiState.selectedRouteEtas,
                        selectedStopId = uiState.selectedStopId,
                        isRouteLoading = uiState.isRouteLoading,
                        onToggleFilterSelectedLineOnly = viewModel::toggleFilterSelectedLineOnly,
                        onSelectDirection = viewModel::selectRouteDirection,
                        onSelectStop = { stop -> viewModel.selectStop(stop.id) },
                        onFitRoute = {
                            val map = mapLibreMap ?: return@BusLineDrawer
                            viewModel.stopFollowingBus()
                            fitRouteBounds(map, selectedRoute)
                        },
                        onDismiss = viewModel::clearSelectedBus,
                    )
                }

                selectedBus != null -> {
                    val isPinned = !selectedBus.isInactiveRoutePlaceholder &&
                        uiState.pinnedBusIds.contains(selectedBus.busId)
                    val isFollowingThisBus = uiState.followingBusId == selectedBus.busId
                    SelectedBusInfoCard(
                        bus = selectedBus,
                        sameLineBusCount = uiState.sameLineBusCount,
                        isFilteringSelectedLineOnly = uiState.isFilteringSelectedLineOnly,
                        isPinned = isPinned,
                        isFollowingBus = isFollowingThisBus,
                        onToggleFilterSelectedLineOnly = viewModel::toggleFilterSelectedLineOnly,
                        onTogglePin = {
                            if (!selectedBus.isInactiveRoutePlaceholder) {
                                viewModel.togglePinBus(selectedBus.busId)
                            }
                        },
                        onToggleFollowBus = viewModel::toggleFollowSelectedBus,
                        onOpenRouteDrawer = viewModel::selectActiveRouteLine,
                        onDismiss = viewModel::clearSelectedBus,
                    )
                }

                selectedYouBike != null -> {
                    SelectedYouBikeStationCard(
                        station = selectedYouBike,
                        onDismiss = viewModel::clearSelectedYouBikeStation,
                    )
                }
            }
        }

        // Fullscreen Search Overlay for Bus Lines & License Plates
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
                onSelectLicensePlate = viewModel::selectLicensePlateFromSearch,
                onTogglePinBus = viewModel::togglePinBus,
                onClose = viewModel::closeSearch,
            )
        }

        // Fullscreen Settings Page Overlay
        AnimatedVisibility(
            visible = uiState.isSettingsOpen,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it }),
            modifier = Modifier.fillMaxSize(),
        ) {
            SettingsScreen(
                currentThemeMode = uiState.themeMode,
                isBusEnabled = uiState.isBusEnabled,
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

@Composable
private fun TopRightIconButtonsRow(
    isBusEnabled: Boolean,
    isFollowingUser: Boolean,
    isYouBikeEnabled: Boolean,
    is3dMode: Boolean,
    isRefreshing: Boolean,
    onOpenSearch: () -> Unit,
    onToggleBus: () -> Unit,
    onLocationClick: () -> Unit,
    onToggleYouBike: () -> Unit,
    onToggle3d: () -> Unit,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        MapOverlayIconButton(
            icon = AppIcons.Search,
            contentDescription = "搜尋公車路線或車牌",
            isActive = false,
            onClick = onOpenSearch,
        )

        MapOverlayIconButton(
            icon = AppIcons.DirectionsBus,
            contentDescription = if (isBusEnabled) "隱藏公車圖層" else "顯示公車圖層",
            isActive = isBusEnabled,
            activeContainerColor = Color(0xFF0D6ED5),
            onClick = onToggleBus,
        )

        MapOverlayIconButton(
            icon = if (isFollowingUser) AppIcons.MyLocation else AppIcons.LocationSearching,
            contentDescription = if (isFollowingUser) "停止跟隨我的位置" else "定位並跟隨我的位置",
            isActive = isFollowingUser,
            onClick = onLocationClick,
        )

        MapOverlayIconButton(
            icon = AppIcons.PedalBike,
            contentDescription = if (isYouBikeEnabled) "隱藏雙北 YouBike 站點" else "顯示雙北 YouBike 站點",
            isActive = isYouBikeEnabled,
            activeContainerColor = Color(0xFF2E7D32),
            onClick = onToggleYouBike,
        )

        MapOverlayIconButton(
            icon = if (is3dMode) AppIcons.Cube3d else AppIcons.Map2d,
            contentDescription = if (is3dMode) "切換 2D 視角" else "切換 3D 視角",
            isActive = is3dMode,
            onClick = onToggle3d,
        )

        FilledIconButton(
            onClick = onRefresh,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
            modifier = Modifier.size(42.dp),
        ) {
            if (isRefreshing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.2.dp,
                )
            } else {
                Icon(
                    imageVector = AppIcons.Refresh,
                    contentDescription = "立即更新動態",
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        MapOverlayIconButton(
            icon = AppIcons.Settings,
            contentDescription = "開啟設定",
            isActive = false,
            onClick = onOpenSettings,
        )
    }
}

@Composable
private fun MapOverlayIconButton(
    icon: ImageVector,
    contentDescription: String,
    isActive: Boolean,
    onClick: () -> Unit,
    activeContainerColor: Color = MaterialTheme.colorScheme.primary,
) {
    FilledIconButton(
        onClick = onClick,
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = if (isActive) {
                activeContainerColor
            } else {
                MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
            },
            contentColor = if (isActive) {
                Color.White
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        ),
        modifier = Modifier.size(42.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun PinnedBusesRow(
    pinnedBusIds: Set<String>,
    busesById: Map<String, BusInfo>,
    selectedBusId: String?,
    onSelectPinnedBus: (String) -> Unit,
    onUnpinBus: (String) -> Unit,
    onClearAllPinned: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.horizontalScroll(rememberScrollState()),
    ) {
        pinnedBusIds.forEach { busId ->
            val bus = busesById[busId]
            val isSelected = busId == selectedBusId
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (isSelected) Color(0xFFD84315) else Color(0xFF7B1FA2),
                contentColor = Color.White,
                shadowElevation = 5.dp,
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { onSelectPinnedBus(busId) },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.PushPin,
                        contentDescription = null,
                        tint = Color(0xFFFFEE58),
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (bus != null) "${bus.routeName} (${bus.busId})" else busId,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .clickable { onUnpinBus(busId) },
                    ) {
                        Icon(
                            imageVector = AppIcons.Close,
                            contentDescription = "取消釘選 $busId",
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }

        if (pinnedBusIds.size > 1) {
            FilledIconButton(
                onClick = onClearAllPinned,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    imageVector = AppIcons.Close,
                    contentDescription = "清除全部釘選",
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun SelectedBusInfoCard(
    bus: BusInfo,
    sameLineBusCount: Int,
    isFilteringSelectedLineOnly: Boolean,
    isPinned: Boolean,
    isFollowingBus: Boolean,
    onToggleFilterSelectedLineOnly: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleFollowBus: () -> Unit,
    onOpenRouteDrawer: () -> Unit,
    onDismiss: () -> Unit,
) {
    val isLiveBus = !bus.isInactiveRoutePlaceholder

    Card(
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            // Header Row: Route Badge, Direction & Endpoints, and Actions
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                // Route Number Badge (also opens drawer when clicked)
                Surface(
                    color = if (isPinned) Color(0xFF7B1FA2) else Color(0xFFE64A19),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onOpenRouteDrawer),
                ) {
                    Text(
                        text = bus.routeName,
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = bus.directionLabel,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )

                        if (sameLineBusCount > 0) {
                            Surface(
                                color = Color(0xFFFF8F00).copy(alpha = 0.20f),
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text(
                                    text = "同線 $sameLineBusCount 輛",
                                    color = if (isAppInDarkTheme()) Color(0xFFFFB74D) else Color(0xFFE65100),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    if (bus.endpointsLabel.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = bus.endpointsLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                // Actions: Filter Line, Pin, Follow, Dismiss
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FilledIconButton(
                        onClick = onToggleFilterSelectedLineOnly,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = if (isFilteringSelectedLineOnly) {
                                Color(0xFFE65100)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            contentColor = if (isFilteringSelectedLineOnly) {
                                Color.White
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        ),
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.FilterAlt,
                            contentDescription = if (isFilteringSelectedLineOnly) "取消僅顯示此路線公車" else "僅顯示此路線公車",
                            modifier = Modifier.size(17.dp),
                        )
                    }

                    if (isLiveBus) {
                        FilledIconButton(
                            onClick = onTogglePin,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = if (isPinned) {
                                    Color(0xFF7B1FA2)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                contentColor = if (isPinned) {
                                    Color(0xFFFFEE58)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            ),
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                imageVector = if (isPinned) AppIcons.PushPin else AppIcons.PushPinOutlined,
                                contentDescription = if (isPinned) "取消釘選公車" else "釘選公車",
                                modifier = Modifier.size(17.dp),
                            )
                        }

                        FilledIconButton(
                            onClick = onToggleFollowBus,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = if (isFollowingBus) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                contentColor = if (isFollowingBus) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            ),
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                imageVector = AppIcons.Navigation,
                                contentDescription = if (isFollowingBus) "停止跟隨此公車" else "跟隨此公車移動",
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.Close,
                            contentDescription = "關閉",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (isLiveBus) {
                BusLiveMetadataRow(bus = bus)
            } else {
                Text(
                    text = "目前此路線無發車中車輛 · 顯示路線軌跡",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Open Route Drawer button
            Surface(
                onClick = onOpenRouteDrawer,
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.DirectionsBus,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "查看路線沿途停靠站與預估到站時間",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Icon(
                        imageVector = AppIcons.ChevronRight,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun BusLineDrawer(
    routeSelection: SelectedBusRouteOverlay,
    allRoutes: List<BusRouteMeta>,
    sameLineBusCount: Int,
    isFilteringSelectedLineOnly: Boolean,
    stopEtas: Map<Int, StopEtaInfo>,
    selectedStopId: Int?,
    isRouteLoading: Boolean,
    onToggleFilterSelectedLineOnly: () -> Unit,
    onSelectDirection: (String) -> Unit,
    onSelectStop: (BusStop) -> Unit,
    onFitRoute: () -> Unit,
    onDismiss: () -> Unit,
) {
    val stopsListState = rememberLazyListState()

    // Smooth scroll vertical list to the selected stop
    LaunchedEffect(selectedStopId, routeSelection.stops) {
        val targetId = selectedStopId ?: return@LaunchedEffect
        val idx = routeSelection.stops.indexOfFirst { it.id == targetId }
        if (idx >= 0) {
            val scrollTarget = (idx - 1).coerceAtLeast(0)
            stopsListState.animateScrollToItem(scrollTarget)
        }
    }

    val effectiveBus = routeSelection.bus
    val headerRouteName = effectiveBus.routeName.ifBlank { "公車路線" }
    val matchingRouteMeta = remember(effectiveBus.routeName, effectiveBus.mainRouteId, allRoutes) {
        allRoutes.firstOrNull { it.id == effectiveBus.mainRouteId || it.nameZh == effectiveBus.routeName }
    }

    val rawGoDest = matchingRouteMeta?.destinationZh?.takeIf { it.isNotBlank() }
        ?: effectiveBus.destinationZh.takeIf { it.isNotBlank() }
        ?: "去程"
    val rawBackDest = matchingRouteMeta?.departureZh?.takeIf { it.isNotBlank() }
        ?: effectiveBus.departureZh.takeIf { it.isNotBlank() }
        ?: "返程"

    val goTabName = if (rawGoDest.startsWith("往")) rawGoDest else "往 $rawGoDest"
    val backTabName = if (rawBackDest.startsWith("往")) rawBackDest else "往 $rawBackDest"
    val isGoSelected = effectiveBus.goBack != "1"

    Card(
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.58f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
        ) {
            // Drag Handle
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 36.dp, height = 4.dp)
                        .background(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(2.dp),
                        ),
                )
            }

            // Top Header: Route badge, direction text, sameLine count, and action buttons
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                Surface(
                    color = Color(0xFFE64A19),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(
                        text = headerRouteName,
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = if (isGoSelected) goTabName else backTabName,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )

                        if (sameLineBusCount > 0) {
                            Surface(
                                color = Color(0xFFFF8F00).copy(alpha = 0.20f),
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text(
                                    text = "同線 $sameLineBusCount 輛",
                                    color = if (isAppInDarkTheme()) Color(0xFFFFB74D) else Color(0xFFE65100),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }

                    val endpoints = matchingRouteMeta?.endpointsLabel ?: effectiveBus.endpointsLabel
                    if (endpoints.isNotBlank()) {
                        Text(
                            text = endpoints,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    // Filter Line Only
                    FilledIconButton(
                        onClick = onToggleFilterSelectedLineOnly,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = if (isFilteringSelectedLineOnly) {
                                Color(0xFFE65100)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            contentColor = if (isFilteringSelectedLineOnly) {
                                Color.White
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        ),
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.FilterAlt,
                            contentDescription = if (isFilteringSelectedLineOnly) "取消僅顯示此路線公車" else "僅顯示此路線公車",
                            modifier = Modifier.size(17.dp),
                        )
                    }

                    // Fit Route Bounds
                    FilledIconButton(
                        onClick = onFitRoute,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ),
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.ZoomOutMap,
                            contentDescription = "檢視整條路線",
                            modifier = Modifier.size(17.dp),
                        )
                    }

                    // Close Drawer
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.Close,
                            contentDescription = "關閉",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            // Direction Tabs: 去程 & 回程 buttons with destination name as tab name
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DirectionTabButton(
                    text = goTabName,
                    isSelected = isGoSelected,
                    onClick = { onSelectDirection("0") },
                    modifier = Modifier.weight(1f),
                )
                DirectionTabButton(
                    text = backTabName,
                    isSelected = !isGoSelected,
                    onClick = { onSelectDirection("1") },
                    modifier = Modifier.weight(1f),
                )
            }

            // Subtitle & Status
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "沿途停靠站 (${routeSelection.stops.size} 站) · 點擊站牌定位",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
                if (isRouteLoading) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            strokeWidth = 1.5.dp,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "載入中…",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                thickness = 0.5.dp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            )

            // Vertical Stops Timeline List
            if (routeSelection.stops.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (isRouteLoading) "正在載入站牌與即時到站時間…" else "暫無此方向之站牌資料",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    state = stopsListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    itemsIndexed(
                        items = routeSelection.stops,
                        key = { _, stop -> "${stop.id}_${stop.seqNo}" },
                        contentType = { _, _ -> "vertical_route_stop" },
                    ) { index, stop ->
                        StopVerticalTimelineItem(
                            stop = stop,
                            etaInfo = stopEtas[stop.id],
                            isSelected = stop.id == selectedStopId,
                            isFirst = index == 0,
                            isLast = index == routeSelection.stops.lastIndex,
                            onClick = { onSelectStop(stop) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DirectionTabButton(
    text: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = isAppInDarkTheme()
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.primary
        } else {
            if (isDark) Color(0xFF2C2C2E) else Color(0xFFF0F0F2)
        },
        contentColor = if (isSelected) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        border = if (isSelected) {
            null
        } else {
            BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        },
        modifier = modifier.height(38.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 8.dp),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Isolated leaf composable for the 1-second timestamp counter so that only this Text row
 * recomposes every second, avoiding recomposing the entire `SelectedBusRouteCard` and `LazyRow`.
 */
@Composable
private fun BusLiveMetadataRow(bus: BusInfo) {
    val nowMillis by produceState(initialValue = System.currentTimeMillis(), bus.dataTimeEpochMillis) {
        while (true) {
            delay(1.seconds)
            value = System.currentTimeMillis()
        }
    }
    val timeDiffText = bus.formatLocationTimeDiff(nowMillis)

    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.horizontalScroll(rememberScrollState()),
    ) {
        Text(
            text = "車牌 ${bus.busId}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "· ${bus.carTypeLabel}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "· ${bus.speed} km/h",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "· 方位 ${bus.azimuth.toInt()}°",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            ) {
                Icon(
                    imageVector = AppIcons.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(12.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "定位於 $timeDiffText (${bus.dataTime.substringAfter(' ')})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun SelectedYouBikeStationCard(
    station: YouBikeStation,
    onDismiss: () -> Unit,
) {
    val tier = station.colorTier
    val isDark = isAppInDarkTheme()
    val tierBadgeColor = Color(tier.badgeArgb)
    val tierTextColor = Color(tier.contentTextArgb(isDark))

    Card(
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Surface(
                    color = tierBadgeColor,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.PedalBike,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "YouBike",
                            color = Color.White,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = station.nameTw,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${station.cityNameTw} · ${station.districtTw} · ${station.addressTw}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.Close,
                        contentDescription = "關閉",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 3 Metric Boxes: Ordinary Bikes, Electric Bikes (2.0E), Available Spaces
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                YouBikeMetricBox(
                    title = "一般車 (2.0)",
                    value = station.ordinaryBikes.toString(),
                    accentColor = tierTextColor,
                    icon = AppIcons.PedalBike,
                    modifier = Modifier.weight(1f),
                )
                YouBikeMetricBox(
                    title = "電輔車 (2.0E)",
                    value = station.electricBikes.toString(),
                    accentColor = if (isDark) Color(0xFFFFB74D) else Color(0xFFEF6C00),
                    icon = AppIcons.ElectricBolt,
                    modifier = Modifier.weight(1f),
                )
                YouBikeMetricBox(
                    title = "可還空位",
                    value = station.emptySpaces.toString(),
                    accentColor = if (station.emptySpaces > 0) {
                        if (isDark) Color(0xFF4DD0E1) else Color(0xFF00838F)
                    } else {
                        if (isDark) Color(0xFF9FA8DA) else Color(0xFF3949AB)
                    },
                    icon = null,
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = tierTextColor.copy(alpha = if (isDark) 0.22f else 0.15f),
                    border = BorderStroke(1.dp, tierTextColor.copy(alpha = 0.65f)),
                ) {
                    Text(
                        text = tier.statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = tierTextColor,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }

                Text(
                    text = "總車位 ${station.totalSpaces} · 更新於 ${station.updatedAt.substringAfter(' ')}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun YouBikeMetricBox(
    title: String,
    value: String,
    accentColor: Color,
    icon: ImageVector?,
    modifier: Modifier = Modifier,
) {
    val isDark = isAppInDarkTheme()
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = accentColor.copy(alpha = if (isDark) 0.20f else 0.11f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = if (isDark) 0.55f else 0.35f)),
        modifier = modifier,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                }
                Text(
                    text = value,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = accentColor,
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun StopVerticalTimelineItem(
    stop: BusStop,
    etaInfo: StopEtaInfo?,
    isSelected: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit,
) {
    val isArriving = etaInfo?.category == EtaStatusCategory.ARRIVING
    val isSoon = etaInfo?.category == EtaStatusCategory.SOON

    val lineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    val nodeColor = when {
        isSelected -> MaterialTheme.colorScheme.primary
        isArriving -> Color(0xFFD84315)
        isSoon -> Color(0xFFEF6C00)
        else -> MaterialTheme.colorScheme.outline
    }

    Surface(
        onClick = onClick,
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        } else {
            Color.Transparent
        },
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp, horizontal = 4.dp),
        ) {
            // Timeline Node Column
            Box(
                modifier = Modifier
                    .width(28.dp)
                    .height(44.dp),
                contentAlignment = Alignment.Center,
            ) {
                // Top Connecting Line
                if (!isFirst) {
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .height(22.dp)
                            .align(Alignment.TopCenter)
                            .background(lineColor),
                    )
                }
                // Bottom Connecting Line
                if (!isLast) {
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .height(22.dp)
                            .align(Alignment.BottomCenter)
                            .background(lineColor),
                    )
                }
                // Node Circle
                Box(
                    modifier = Modifier
                        .size(if (isSelected || isArriving) 14.dp else 10.dp)
                        .background(nodeColor, CircleShape)
                        .then(
                            if (isSelected) {
                                Modifier.border(
                                    2.dp,
                                    MaterialTheme.colorScheme.surface,
                                    CircleShape
                                )
                            } else {
                                Modifier
                            },
                        ),
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            // Sequence Number
            Text(
                text = "${stop.seqNo}.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.widthIn(min = 22.dp),
            )

            // Stop Name
            Text(
                text = stop.nameZh,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                color = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )

            Spacer(modifier = Modifier.width(8.dp))

            // ETA Badge
            StopEtaBadge(etaInfo = etaInfo)
        }
    }
}

@Composable
private fun StopEtaBadge(
    etaInfo: StopEtaInfo?,
) {
    val etaText = etaInfo?.displayText ?: "載入中…"
    val category = etaInfo?.category

    val (bgColor, textColor) = when (category) {
        EtaStatusCategory.ARRIVING -> Color(0xFFD84315) to Color.White
        EtaStatusCategory.SOON -> Color(0xFFEF6C00) to Color.White
        EtaStatusCategory.MINUTES -> {
            if (isAppInDarkTheme()) {
                Color(0xFF1976D2).copy(alpha = 0.25f) to Color(0xFF64B5F6)
            } else {
                Color(0xFFE3F2FD) to Color(0xFF1565C0)
            }
        }
        EtaStatusCategory.INACTIVE, null -> {
            MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
        }
    }

    Surface(
        shape = RoundedCornerShape(6.dp),
        color = bgColor,
        modifier = Modifier.widthIn(min = 60.dp),
    ) {
        Text(
            text = etaText,
            color = textColor,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

private fun hasAnyLocationPermission(context: Context): Boolean {
    val fine = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_FINE_LOCATION,
    ) == PackageManager.PERMISSION_GRANTED
    val coarse = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    ) == PackageManager.PERMISSION_GRANTED
    return fine || coarse
}

private fun syncCameraViewportToViewModel(
    map: MapLibreMap,
    viewModel: BusMapViewModel,
) {
    runCatching {
        val pos = map.cameraPosition
        val target = pos.target ?: return
        val zoom = pos.zoom
        val bounds = map.projection.visibleRegion.latLngBounds

        val scale = 2.0.pow(14.5 - zoom.coerceIn(10.0, 18.0))
        val maxHalfSpan = (0.036 * scale).coerceIn(0.005, 0.35)

        val minLat = bounds.latitudeSouth.coerceAtLeast(target.latitude - maxHalfSpan)
        val maxLat = bounds.latitudeNorth.coerceAtMost(target.latitude + maxHalfSpan)
        val minLon = bounds.longitudeWest.coerceAtLeast(target.longitude - maxHalfSpan)
        val maxLon = bounds.longitudeEast.coerceAtMost(target.longitude + maxHalfSpan)

        viewModel.updateCameraViewport(
            minLat = minLat,
            maxLat = maxLat,
            minLon = minLon,
            maxLon = maxLon,
            zoom = zoom,
        )
    }
}

@SuppressLint("MissingPermission")
private fun startMapLocationEngineForwarding(
    locationComponent: LocationComponent,
    engine: LocationEngine?,
    request: LocationEngineRequest,
    callback: LocationEngineCallback<LocationEngineResult>,
    onLastKnownLocation: (Location) -> Unit,
) {
    runCatching {
        locationComponent.lastKnownLocation?.let(onLastKnownLocation)
        engine?.getLastLocation(callback)
        engine?.requestLocationUpdates(request, callback, Looper.getMainLooper())
    }
}

@SuppressLint("MissingPermission")
private fun enableMapLocationComponent(
    context: Context,
    map: MapLibreMap,
    style: Style,
    intervalSeconds: Int = 5,
    isFollowingUser: Boolean = false,
) {
    runCatching {
        val locationComponent = map.locationComponent
        val options = LocationComponentOptions.builder(context)
            .pulseEnabled(false)
            .compassAnimationEnabled(false)
            .accuracyAnimationEnabled(false)
            .build()

        val intervalMs = (intervalSeconds * 1000L).coerceAtLeast(1_000L)
        val activationOptions = LocationComponentActivationOptions
            .builder(context, style)
            .locationComponentOptions(options)
            .useDefaultLocationEngine(true)
            .locationEngineRequest(
                LocationEngineRequest.Builder(intervalMs)
                    .setFastestInterval(1000L)
                    .setPriority(LocationEngineRequest.PRIORITY_HIGH_ACCURACY)
                    .build(),
            )
            .build()

        locationComponent.activateLocationComponent(activationOptions)
        locationComponent.isLocationComponentEnabled = true
        locationComponent.renderMode = if (isFollowingUser) RenderMode.COMPASS else RenderMode.NORMAL
        locationComponent.cameraMode = CameraMode.NONE
    }
}

private fun apply3dBuildingSettingsToStyle(
    style: Style,
    enabled: Boolean,
    opacityPercent: Int,
    heightScalePercent: Int,
) {
    val buildingLayer = style.getLayer(LAYER_BUILDING_3D) as? FillExtrusionLayer ?: return
    val vis = if (enabled) Property.VISIBLE else Property.NONE
    val opacity = (opacityPercent / 100f).coerceIn(0.15f, 1.0f)
    val scale = (heightScalePercent / 100f).coerceIn(0.3f, 2.5f)

    buildingLayer.setProperties(
        PropertyFactory.visibility(vis),
        PropertyFactory.fillExtrusionOpacity(opacity),
        PropertyFactory.fillExtrusionHeight(
            Expression.interpolate(
                Expression.linear(),
                Expression.zoom(),
                Expression.stop(13.5f, 0f),
                Expression.stop(
                    14.2f,
                    Expression.product(
                        Expression.get("render_height"),
                        Expression.literal(scale),
                    ),
                ),
            ),
        ),
        PropertyFactory.fillExtrusionBase(
            Expression.interpolate(
                Expression.linear(),
                Expression.zoom(),
                Expression.stop(13.5f, 0f),
                Expression.stop(
                    14.2f,
                    Expression.product(
                        Expression.get("render_min_height"),
                        Expression.literal(scale),
                    ),
                ),
            ),
        ),
    )
}

/**
 * Configures the MapLibre z-order hierarchy so that:
 * 1. `other-buses` (tier 0) render at the bottom of the transit stack.
 * 2. `youbike-stations` and `youbike-selected` render compact text-free icons (with overlap allowed).
 * 3. `selected-route-line` and `selected-route-stops` render IN FRONT of `other-buses`.
 * 4. `sameline-buses` (tier 1), `pinned-buses` (tier 2), and `selected-bus` (tier 3)
 *    render at the very front.
 */
private fun setupTransitSourcesAndLayers(
    context: Context,
    style: Style,
    isDarkTheme: Boolean,
    isBusEnabled: Boolean,
    isYouBikeEnabled: Boolean,
    is3dBuildingsEnabled: Boolean,
    building3dOpacityPercent: Int,
    building3dHeightScalePercent: Int,
) {
    apply3dBuildingSettingsToStyle(
        style = style,
        enabled = is3dBuildingsEnabled,
        opacityPercent = building3dOpacityPercent,
        heightScalePercent = building3dHeightScalePercent,
    )

    // Register top-down bus icons and station markers
    style.addImage(
        BusMarkerBitmaps.IMAGE_BUS_NORMAL,
        BusMarkerBitmaps.createTopViewBusIcon(context, BusVisualVariant.NORMAL),
    )
    style.addImage(
        BusMarkerBitmaps.IMAGE_BUS_SAME_LINE,
        BusMarkerBitmaps.createTopViewBusIcon(context, BusVisualVariant.SAME_LINE),
    )
    style.addImage(
        BusMarkerBitmaps.IMAGE_BUS_PINNED,
        BusMarkerBitmaps.createTopViewBusIcon(context, BusVisualVariant.PINNED),
    )
    style.addImage(
        BusMarkerBitmaps.IMAGE_BUS_SELECTED,
        BusMarkerBitmaps.createTopViewBusIcon(context, BusVisualVariant.SELECTED),
    )
    style.addImage(
        BusMarkerBitmaps.IMAGE_STATION,
        BusMarkerBitmaps.createStationIcon(context, selected = false),
    )
    style.addImage(
        BusMarkerBitmaps.IMAGE_STATION_SELECTED,
        BusMarkerBitmaps.createStationIcon(context, selected = true),
    )

    val busSourceOptions = GeoJsonOptions().withCluster(false).withMaxZoom(15)
    val stationSourceOptions = GeoJsonOptions().withCluster(false).withMaxZoom(14)

    if (style.getSource(SOURCE_BUSES) == null) {
        style.addSource(GeoJsonSource(SOURCE_BUSES, busSourceOptions))
    }
    if (style.getSource(SOURCE_BUSES_HIGHLIGHTED) == null) {
        style.addSource(GeoJsonSource(SOURCE_BUSES_HIGHLIGHTED, busSourceOptions))
    }
    if (style.getSource(SOURCE_ROUTE_LINE) == null) {
        style.addSource(GeoJsonSource(SOURCE_ROUTE_LINE))
    }
    if (style.getSource(SOURCE_ROUTE_STOPS) == null) {
        style.addSource(GeoJsonSource(SOURCE_ROUTE_STOPS, stationSourceOptions))
    }
    if (style.getSource(SOURCE_YOUBIKE) == null) {
        style.addSource(GeoJsonSource(SOURCE_YOUBIKE, stationSourceOptions))
    }

    val labelHaloColor = if (isDarkTheme) "#111722" else "#FFFFFF"
    val otherBusLabelColor = if (isDarkTheme) "#90CAF9" else "#0A3D7A"
    val stopLabelColor = if (isDarkTheme) "#F1F5F9" else "#1E293B"
    val busVis = if (isBusEnabled) Property.VISIBLE else Property.NONE
    val youBikeVis = if (isYouBikeEnabled) Property.VISIBLE else Property.NONE

    // 1. Background: Buses of OTHER lines (tier == 0)
    if (style.getLayer(LAYER_OTHER_BUSES_ICON) == null) {
        val otherIconLayer = SymbolLayer(LAYER_OTHER_BUSES_ICON, SOURCE_BUSES).withProperties(
            PropertyFactory.visibility(busVis),
            PropertyFactory.iconImage(BusMarkerBitmaps.IMAGE_BUS_NORMAL),
            PropertyFactory.iconSize(
                Expression.interpolate(
                    Expression.linear(),
                    Expression.zoom(),
                    Expression.stop(10, 0.40f),
                    Expression.stop(13, 0.58f),
                    Expression.stop(15, 0.78f),
                    Expression.stop(17, 0.96f),
                ),
            ),
            PropertyFactory.iconRotate(Expression.get(BusMapViewModel.PROP_AZIMUTH)),
            PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
        )
        style.addLayer(otherIconLayer)
    }

    if (style.getLayer(LAYER_OTHER_BUSES_LABEL) == null) {
        val otherLabelLayer = SymbolLayer(LAYER_OTHER_BUSES_LABEL, SOURCE_BUSES).withProperties(
            PropertyFactory.visibility(busVis),
            PropertyFactory.textField(Expression.get(BusMapViewModel.PROP_ROUTE_NAME)),
            PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
            PropertyFactory.textSize(
                Expression.interpolate(
                    Expression.linear(),
                    Expression.zoom(),
                    Expression.stop(14.4f, 10f),
                    Expression.stop(16.5f, 12.5f),
                ),
            ),
            PropertyFactory.textOffset(arrayOf(0f, 1.45f)),
            PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
            PropertyFactory.textColor(otherBusLabelColor),
            PropertyFactory.textHaloColor(labelHaloColor),
            PropertyFactory.textHaloWidth(1.6f),
            PropertyFactory.textAllowOverlap(true),
            PropertyFactory.textIgnorePlacement(true),
        )
        otherLabelLayer.minZoom = 14.4f
        style.addLayer(otherLabelLayer)
    }

    // 2. YouBike 2.0 / 2.0E Stations Layer (compact text-free icon, overlap allowed, never hidden)
    if (style.getLayer(LAYER_YOUBIKE_STATIONS) == null) {
        val youBikeLayer = SymbolLayer(LAYER_YOUBIKE_STATIONS, SOURCE_YOUBIKE)
            .withProperties(
                PropertyFactory.visibility(youBikeVis),
                PropertyFactory.iconImage(Expression.get(BusMapViewModel.PROP_YB_ICON)),
                PropertyFactory.iconAnchor(Property.ICON_ANCHOR_CENTER),
                PropertyFactory.iconSize(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(13.8f, 0.72f),
                        Expression.stop(15.5f, 0.88f),
                        Expression.stop(17.0f, 1.02f),
                    ),
                ),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
            )
            .withFilter(
                Expression.eq(
                    Expression.get(BusMapViewModel.PROP_YB_SELECTED),
                    Expression.literal(0),
                ),
            )
        youBikeLayer.minZoom = 13.8f
        style.addLayer(youBikeLayer)
    }

    if (style.getLayer(LAYER_YOUBIKE_SELECTED) == null) {
        val youBikeSelectedLayer = SymbolLayer(LAYER_YOUBIKE_SELECTED, SOURCE_YOUBIKE)
            .withProperties(
                PropertyFactory.visibility(youBikeVis),
                PropertyFactory.iconImage(Expression.get(BusMapViewModel.PROP_YB_ICON)),
                PropertyFactory.iconAnchor(Property.ICON_ANCHOR_CENTER),
                PropertyFactory.iconSize(1.12f),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
            )
            .withFilter(
                Expression.eq(
                    Expression.get(BusMapViewModel.PROP_YB_SELECTED),
                    Expression.literal(1),
                ),
            )
        youBikeSelectedLayer.minZoom = 13.5f
        style.addLayer(youBikeSelectedLayer)
    }

    // 3. Middle Foreground: Selected Bus Line & Stations (appear IN FRONT of other buses)
    if (style.getLayer(LAYER_ROUTE_CASING) == null) {
        val casingLayer = LineLayer(LAYER_ROUTE_CASING, SOURCE_ROUTE_LINE).withProperties(
            PropertyFactory.visibility(busVis),
            PropertyFactory.lineColor(if (isDarkTheme) "#0D1520" else "#FFFFFF"),
            PropertyFactory.lineWidth(
                Expression.interpolate(
                    Expression.linear(),
                    Expression.zoom(),
                    Expression.stop(11, 6f),
                    Expression.stop(16, 11f),
                ),
            ),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineOpacity(0.94f),
        )
        style.addLayer(casingLayer)
    }

    if (style.getLayer(LAYER_ROUTE_LINE) == null) {
        val routeLayer = LineLayer(LAYER_ROUTE_LINE, SOURCE_ROUTE_LINE).withProperties(
            PropertyFactory.visibility(busVis),
            PropertyFactory.lineColor("#FF5722"),
            PropertyFactory.lineWidth(
                Expression.interpolate(
                    Expression.linear(),
                    Expression.zoom(),
                    Expression.stop(11, 3.8f),
                    Expression.stop(16, 6.8f),
                ),
            ),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineOpacity(0.96f),
        )
        style.addLayer(routeLayer)
    }

    if (style.getLayer(LAYER_ROUTE_STOPS) == null) {
        val stopsLayer = SymbolLayer(LAYER_ROUTE_STOPS, SOURCE_ROUTE_STOPS)
            .withProperties(
                PropertyFactory.visibility(busVis),
                PropertyFactory.iconImage(BusMarkerBitmaps.IMAGE_STATION),
                PropertyFactory.iconSize(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(11, 0.72f),
                        Expression.stop(15, 1.05f),
                    ),
                ),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
                PropertyFactory.textField(Expression.get(BusMapViewModel.PROP_STOP_LABEL)),
                PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
                PropertyFactory.textSize(11.5f),
                PropertyFactory.textOffset(arrayOf(0f, 1.15f)),
                PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
                PropertyFactory.textColor(stopLabelColor),
                PropertyFactory.textHaloColor(labelHaloColor),
                PropertyFactory.textHaloWidth(1.6f),
                PropertyFactory.textOptional(true),
            )
            .withFilter(
                Expression.eq(
                    Expression.get(BusMapViewModel.PROP_STOP_SELECTED),
                    Expression.literal(0),
                ),
            )
        style.addLayer(stopsLayer)
    }

    if (style.getLayer(LAYER_ROUTE_STOP_SELECTED) == null) {
        val selectedStopLayer = SymbolLayer(LAYER_ROUTE_STOP_SELECTED, SOURCE_ROUTE_STOPS)
            .withProperties(
                PropertyFactory.visibility(busVis),
                PropertyFactory.iconImage(BusMarkerBitmaps.IMAGE_STATION_SELECTED),
                PropertyFactory.iconSize(1.15f),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
                PropertyFactory.textField(Expression.get(BusMapViewModel.PROP_STOP_LABEL)),
                PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
                PropertyFactory.textSize(13f),
                PropertyFactory.textOffset(arrayOf(0f, 1.25f)),
                PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
                PropertyFactory.textColor(if (isDarkTheme) "#64B5F6" else "#0D6ED5"),
                PropertyFactory.textHaloColor(labelHaloColor),
                PropertyFactory.textHaloWidth(2.0f),
                PropertyFactory.textAllowOverlap(true),
                PropertyFactory.textIgnorePlacement(true),
            )
            .withFilter(
                Expression.eq(
                    Expression.get(BusMapViewModel.PROP_STOP_SELECTED),
                    Expression.literal(1),
                ),
            )
        style.addLayer(selectedStopLayer)
    }

    // 4. Topmost Foreground: Same-line buses (tier == 1), Pinned buses (tier == 2), Selected bus (tier == 3)
    if (style.getLayer(LAYER_SAMELINE_BUSES_ICON) == null) {
        val sameLineIcon = SymbolLayer(LAYER_SAMELINE_BUSES_ICON, SOURCE_BUSES_HIGHLIGHTED)
            .withProperties(
                PropertyFactory.visibility(busVis),
                PropertyFactory.iconImage(BusMarkerBitmaps.IMAGE_BUS_SAME_LINE),
                PropertyFactory.iconSize(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(10, 0.52f),
                        Expression.stop(13, 0.72f),
                        Expression.stop(15, 0.90f),
                        Expression.stop(17, 1.08f),
                    ),
                ),
                PropertyFactory.iconRotate(Expression.get(BusMapViewModel.PROP_AZIMUTH)),
                PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
            )
            .withFilter(
                Expression.eq(
                    Expression.get(BusMapViewModel.PROP_TIER),
                    Expression.literal(BusMapViewModel.TIER_SAME_LINE),
                ),
            )
        style.addLayer(sameLineIcon)
    }

    if (style.getLayer(LAYER_SAMELINE_BUSES_LABEL) == null) {
        val sameLineLabel = SymbolLayer(LAYER_SAMELINE_BUSES_LABEL, SOURCE_BUSES_HIGHLIGHTED)
            .withProperties(
                PropertyFactory.visibility(busVis),
                PropertyFactory.textField(Expression.get(BusMapViewModel.PROP_ROUTE_NAME)),
                PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
                PropertyFactory.textSize(12.5f),
                PropertyFactory.textOffset(arrayOf(0f, 1.55f)),
                PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
                PropertyFactory.textColor(if (isDarkTheme) "#FFB74D" else "#E65100"),
                PropertyFactory.textHaloColor(labelHaloColor),
                PropertyFactory.textHaloWidth(1.8f),
                PropertyFactory.textAllowOverlap(true),
                PropertyFactory.textIgnorePlacement(true),
            )
            .withFilter(
                Expression.eq(
                    Expression.get(BusMapViewModel.PROP_TIER),
                    Expression.literal(BusMapViewModel.TIER_SAME_LINE),
                ),
            )
        style.addLayer(sameLineLabel)
    }

    if (style.getLayer(LAYER_PINNED_BUSES_ICON) == null) {
        val pinnedIcon = SymbolLayer(LAYER_PINNED_BUSES_ICON, SOURCE_BUSES_HIGHLIGHTED)
            .withProperties(
                PropertyFactory.visibility(busVis),
                PropertyFactory.iconImage(BusMarkerBitmaps.IMAGE_BUS_PINNED),
                PropertyFactory.iconSize(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(10, 0.56f),
                        Expression.stop(13, 0.76f),
                        Expression.stop(15, 0.95f),
                        Expression.stop(17, 1.12f),
                    ),
                ),
                PropertyFactory.iconRotate(Expression.get(BusMapViewModel.PROP_AZIMUTH)),
                PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
            )
            .withFilter(
                Expression.eq(
                    Expression.get(BusMapViewModel.PROP_TIER),
                    Expression.literal(BusMapViewModel.TIER_PINNED),
                ),
            )
        style.addLayer(pinnedIcon)
    }

    if (style.getLayer(LAYER_PINNED_BUSES_LABEL) == null) {
        val pinnedLabel = SymbolLayer(LAYER_PINNED_BUSES_LABEL, SOURCE_BUSES_HIGHLIGHTED)
            .withProperties(
                PropertyFactory.visibility(busVis),
                PropertyFactory.textField(Expression.get(BusMapViewModel.PROP_ROUTE_NAME)),
                PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
                PropertyFactory.textSize(13f),
                PropertyFactory.textOffset(arrayOf(0f, 1.6f)),
                PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
                PropertyFactory.textColor(if (isDarkTheme) "#EA80FC" else "#6A1B9A"),
                PropertyFactory.textHaloColor(labelHaloColor),
                PropertyFactory.textHaloWidth(2.0f),
                PropertyFactory.textAllowOverlap(true),
                PropertyFactory.textIgnorePlacement(true),
            )
            .withFilter(
                Expression.eq(
                    Expression.get(BusMapViewModel.PROP_TIER),
                    Expression.literal(BusMapViewModel.TIER_PINNED),
                ),
            )
        style.addLayer(pinnedLabel)
    }

    if (style.getLayer(LAYER_SELECTED_BUS_ICON) == null) {
        val selectedIcon = SymbolLayer(LAYER_SELECTED_BUS_ICON, SOURCE_BUSES_HIGHLIGHTED)
            .withProperties(
                PropertyFactory.visibility(busVis),
                PropertyFactory.iconImage(BusMarkerBitmaps.IMAGE_BUS_SELECTED),
                PropertyFactory.iconSize(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(10, 0.62f),
                        Expression.stop(13, 0.82f),
                        Expression.stop(15, 1.02f),
                        Expression.stop(17, 1.20f),
                    ),
                ),
                PropertyFactory.iconRotate(Expression.get(BusMapViewModel.PROP_AZIMUTH)),
                PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
            )
            .withFilter(
                Expression.eq(
                    Expression.get(BusMapViewModel.PROP_TIER),
                    Expression.literal(BusMapViewModel.TIER_SELECTED),
                ),
            )
        style.addLayer(selectedIcon)
    }

    if (style.getLayer(LAYER_SELECTED_BUS_LABEL) == null) {
        val selectedLabel = SymbolLayer(LAYER_SELECTED_BUS_LABEL, SOURCE_BUSES_HIGHLIGHTED)
            .withProperties(
                PropertyFactory.visibility(busVis),
                PropertyFactory.textField(Expression.get(BusMapViewModel.PROP_ROUTE_NAME)),
                PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
                PropertyFactory.textSize(14f),
                PropertyFactory.textOffset(arrayOf(0f, 1.65f)),
                PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
                PropertyFactory.textColor(if (isDarkTheme) "#FF8A65" else "#BF360C"),
                PropertyFactory.textHaloColor(labelHaloColor),
                PropertyFactory.textHaloWidth(2.2f),
                PropertyFactory.textAllowOverlap(true),
                PropertyFactory.textIgnorePlacement(true),
            )
            .withFilter(
                Expression.eq(
                    Expression.get(BusMapViewModel.PROP_TIER),
                    Expression.literal(BusMapViewModel.TIER_SELECTED),
                ),
            )
        style.addLayer(selectedLabel)
    }
}

private fun fitRouteBounds(map: MapLibreMap, route: SelectedBusRouteOverlay) {
    val points = buildList {
        route.routeLines.flatten().forEach { pt ->
            add(LatLng(pt.latitude(), pt.longitude()))
        }
        route.stops.forEach { stop ->
            add(LatLng(stop.latitude, stop.longitude))
        }
    }
    if (points.size < 2) return

    runCatching {
        val boundsBuilder = LatLngBounds.Builder()
        points.forEach { boundsBuilder.include(it) }
        map.animateCamera(
            CameraUpdateFactory.newLatLngBounds(
                boundsBuilder.build(),
                140,
                220,
                140,
                680,
            ),
            700,
        )
    }
}
