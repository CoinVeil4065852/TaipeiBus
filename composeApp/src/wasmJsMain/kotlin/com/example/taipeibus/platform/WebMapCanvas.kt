@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.example.taipeibus.platform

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
import com.example.taipeibus.map.MapDefaults
import com.example.taipeibus.ui.BusMapUiState
import com.example.taipeibus.ui.BusMapViewModel
import com.example.taipeibus.ui.MapCameraCommand
import com.example.taipeibus.ui.UserLocationState
import kotlinx.coroutines.await
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.js.JsString

private const val SOURCE_METRO_STRUCTURES = "taipei-metro-structures-source"
private const val SOURCE_METRO_LINES = "taipei-metro-lines-source"
private const val SOURCE_METRO_STATIONS = "taipei-metro-stations-source"
private const val SOURCE_METRO_EXITS = "taipei-metro-exits-source"
private const val SOURCE_BUSES = "taipei-buses-source"
private const val SOURCE_BUSES_HIGHLIGHTED = "taipei-buses-highlighted-source"
private const val SOURCE_PINNED_ROUTES_LINE = "taipei-pinned-routes-line-source"
private const val SOURCE_OPPOSITE_ROUTE_LINE = "taipei-opposite-route-line-source"
private const val SOURCE_OPPOSITE_ROUTE_STOPS = "taipei-opposite-route-stops-source"
private const val SOURCE_ROUTE_LINE = "taipei-selected-route-line-source"
private const val SOURCE_ROUTE_STOPS = "taipei-selected-route-stops-source"
private const val SOURCE_ALL_BUS_STOPS = "taipei-all-bus-stops-source"
private const val SOURCE_YOUBIKE = "taipei-youbike-source"

@Composable
actual fun rememberLocationPermissionRequester(
    onPermissionResult: (Boolean) -> Unit,
): () -> Unit {
    val currentCallback by rememberUpdatedState(onPermissionResult)
    return remember {
        {
            WebIoBridge.requestWebGeolocation { granted ->
                currentCallback(granted)
            }
        }
    }
}

@Composable
actual fun PlatformMapCanvas(
    uiState: BusMapUiState,
    viewModel: BusMapViewModel,
    onMapInteracted: () -> Unit,
    modifier: Modifier,
) {
    var mapHandle by remember { mutableStateOf<JsMapHandle?>(null) }
    var styleReadyVersion by remember { mutableIntStateOf(0) }
    val styleReady = styleReadyVersion > 0
    var appliedStyleVersion by remember { mutableIntStateOf(-1) }

    val hasClickableRouteLines = uiState.selectedRoute != null ||
        uiState.activeStopCluster != null ||
        uiState.pinnedLineKeys.isNotEmpty()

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

    LaunchedEffect(Unit) {
        val state = runCatching {
            WebIoBridge.checkGeolocationPermissionState().await<JsString>().toString()
        }.getOrDefault("prompt")
        viewModel.updateLocationPermission(state == "granted")
    }

    DisposableEffect(Unit) {
        viewModel.setAppInForeground(WebIoBridge.isPageVisible())
        val visibilityHandle = WebIoBridge.addVisibilityChangeListener { visible ->
            viewModel.setAppInForeground(visible)
        }
        onDispose {
            visibilityHandle.dispose()
            mapHandle?.destroy()
            mapHandle = null
        }
    }

    LaunchedEffect(uiState.styleJson, uiState.styleVersion) {
        val json = uiState.styleJson ?: return@LaunchedEffect
        val existing = mapHandle
        if (existing == null) {
            appliedStyleVersion = uiState.styleVersion
            val callbacks = WebMapBridge.createMapCallbacks(
                onStyleReady = { styleReadyVersion++ },
                onViewportChanged = { minLat, maxLat, minLon, maxLon, zoom ->
                    viewModel.updateCameraViewport(
                        minLat = minLat,
                        maxLat = maxLat,
                        minLon = minLon,
                        maxLon = maxLon,
                        zoom = zoom,
                    )
                },
                onCameraMoveStarted = { isUserGesture ->
                    viewModel.setCameraMoving(true)
                    if (isUserGesture) {
                        currentOnUserPan()
                    }
                },
                onCameraIdle = {
                    viewModel.setCameraMoving(false)
                },
                onSelectBus = { busId ->
                    currentOnSelectBusFromMap(busId)
                },
                onMapStopClicked = { stopId, clusterCode ->
                    currentOnMapStopClicked(stopId, clusterCode.takeIf { it.isNotBlank() })
                },
                onMapAllBusStopClicked = { stopId, stopName ->
                    currentOnMapAllBusStopClicked(stopId, stopName.takeIf { it.isNotBlank() })
                },
                onMapRouteLineClicked = { lineKey, goBack, stopId, isOpposite ->
                    currentOnMapRouteLineClicked(
                        lineKey.takeIf { it.isNotBlank() },
                        goBack.takeIf { it.isNotBlank() },
                        stopId.takeIf { it > 0 },
                        isOpposite,
                    )
                },
                onSelectPinnedLine = { lineKey ->
                    currentOnSelectPinnedLineFromMap(lineKey)
                },
                onSelectYouBike = { stationNo ->
                    currentOnSelectYouBike(stationNo)
                },
            )
            mapHandle = WebMapBridge.createMapInstance(
                containerId = "map-root",
                initialStyleJson = json,
                centerLon = MapDefaults.TAIPEI_MAIN_STATION_LON,
                centerLat = MapDefaults.TAIPEI_MAIN_STATION_LAT,
                initialZoom = 14.5,
                initialPitch = 48.0,
                isDarkTheme = uiState.isDarkTheme,
                isBusEnabled = uiState.isBusEnabled,
                isAllBusStopsEnabled = uiState.isAllBusStopsEnabled,
                isYouBikeEnabled = uiState.isYouBikeEnabled,
                isMetroEnabled = uiState.isMetroEnabled,
                is3dBuildingsEnabled = uiState.is3dBuildingsEnabled,
                building3dOpacityPercent = uiState.building3dOpacityPercent,
                building3dHeightScalePercent = uiState.building3dHeightScalePercent,
                hasClickableRouteLinesInitial = hasClickableRouteLines,
                callbacks = callbacks,
            )
        } else if (appliedStyleVersion != uiState.styleVersion) {
            appliedStyleVersion = uiState.styleVersion
            existing.setStyleJson(json, uiState.isDarkTheme)
        }
    }

    LaunchedEffect(mapHandle, hasClickableRouteLines) {
        mapHandle?.setHasClickableRouteLines(hasClickableRouteLines)
    }

    DisposableEffect(mapHandle, styleReadyVersion, uiState.hasLocationPermission) {
        val handle = mapHandle
        if (handle != null && styleReady && uiState.hasLocationPermission) {
            handle.startGeolocationWatch(
                onSuccess = { lat, lon, bearing, accuracy ->
                    handle.setUserLocation(lat, lon, bearing, accuracy)
                    viewModel.updateUserLocation(
                        UserLocationState(
                            latitude = lat,
                            longitude = lon,
                            bearing = bearing.toFloat(),
                            accuracyMeters = accuracy.toFloat(),
                        ),
                    )
                },
                onError = { _, _ -> },
            )
            onDispose { handle.stopGeolocationWatch() }
        } else {
            onDispose { }
        }
    }

    LaunchedEffect(mapHandle, styleReadyVersion, uiState.isBusEnabled) {
        if (!styleReady) return@LaunchedEffect
        mapHandle?.setBusEnabled(uiState.isBusEnabled)
    }

    LaunchedEffect(mapHandle, styleReadyVersion, uiState.isAllBusStopsEnabled) {
        if (!styleReady) return@LaunchedEffect
        mapHandle?.setAllBusStopsEnabled(uiState.isAllBusStopsEnabled)
    }

    LaunchedEffect(mapHandle, styleReadyVersion, uiState.isYouBikeEnabled) {
        if (!styleReady) return@LaunchedEffect
        mapHandle?.setYouBikeEnabled(uiState.isYouBikeEnabled)
    }

    LaunchedEffect(mapHandle, styleReadyVersion, uiState.isMetroEnabled) {
        if (!styleReady) return@LaunchedEffect
        mapHandle?.setMetroEnabled(uiState.isMetroEnabled)
    }

    val isStationSelected = uiState.selectedStopGroup != null
    val isLineSelected = uiState.selectedRoute != null
    LaunchedEffect(mapHandle, styleReadyVersion, isStationSelected, isLineSelected) {
        if (!styleReady) return@LaunchedEffect
        mapHandle?.setSelectionLabelZoomState(
            isStationSelected = isStationSelected,
            isLineSelected = isLineSelected,
        )
    }

    LaunchedEffect(
        mapHandle,
        styleReadyVersion,
        uiState.is3dBuildingsEnabled,
        uiState.building3dOpacityPercent,
        uiState.building3dHeightScalePercent,
    ) {
        if (!styleReady) return@LaunchedEffect
        mapHandle?.set3dBuildingSettings(
            enabled = uiState.is3dBuildingsEnabled,
            opacityPercent = uiState.building3dOpacityPercent,
            heightScalePercent = uiState.building3dHeightScalePercent,
        )
    }

    var hydratedMetroStyleVersion by remember { mutableIntStateOf(-1) }
    LaunchedEffect(mapHandle, styleReadyVersion, uiState.isMetroEnabled) {
        val handle = mapHandle ?: return@LaunchedEffect
        if (!styleReady || !uiState.isMetroEnabled) return@LaunchedEffect
        if (hydratedMetroStyleVersion == styleReadyVersion) return@LaunchedEffect
        viewModel.metroBundleFlow.collect { metro ->
            if (metro == null) return@collect
            if (metro.exitBadges.isNotEmpty()) {
                handle.ensureMetroExitBadges(metro.exitBadges.joinToString("\n"))
            }
            handle.setSourceGeoJson(SOURCE_METRO_STRUCTURES, metro.structuresGeoJson)
            handle.setSourceGeoJson(SOURCE_METRO_LINES, metro.linesGeoJson)
            handle.setSourceGeoJson(SOURCE_METRO_STATIONS, metro.stationsGeoJson)
            handle.setSourceGeoJson(SOURCE_METRO_EXITS, metro.exitsGeoJson)
            hydratedMetroStyleVersion = styleReadyVersion
        }
    }

    LaunchedEffect(mapHandle, styleReadyVersion) {
        val handle = mapHandle ?: return@LaunchedEffect
        if (!styleReady) return@LaunchedEffect
        launch {
            viewModel.busesGeoJsonFlow.collect { json ->
                handle.setSourceGeoJson(SOURCE_BUSES, json)
            }
        }
        launch {
            viewModel.highlightedBusesGeoJsonFlow.collect { json ->
                handle.setSourceGeoJson(SOURCE_BUSES_HIGHLIGHTED, json)
            }
        }
        launch {
            viewModel.pinnedRoutesLineGeoJsonFlow.collect { json ->
                handle.setSourceGeoJson(SOURCE_PINNED_ROUTES_LINE, json)
            }
        }
        launch {
            viewModel.oppositeRouteLineGeoJsonFlow.collect { json ->
                handle.setSourceGeoJson(SOURCE_OPPOSITE_ROUTE_LINE, json)
            }
        }
        launch {
            viewModel.oppositeStopsGeoJsonFlow.collect { json ->
                handle.setSourceGeoJson(SOURCE_OPPOSITE_ROUTE_STOPS, json)
            }
        }
        launch {
            viewModel.routeLineGeoJsonFlow.collect { json ->
                handle.setSourceGeoJson(SOURCE_ROUTE_LINE, json)
            }
        }
        launch {
            viewModel.stopsGeoJsonFlow.collect { json ->
                handle.setSourceGeoJson(SOURCE_ROUTE_STOPS, json)
            }
        }
        launch {
            viewModel.allBusStopsGeoJsonFlow.collect { json ->
                handle.setSourceGeoJson(SOURCE_ALL_BUS_STOPS, json)
            }
        }
        launch {
            viewModel.youBikeRenderFlow.collectLatest { payload ->
                handle.setSourceGeoJson(SOURCE_YOUBIKE, payload.geoJson)
            }
        }
    }

    LaunchedEffect(mapHandle, styleReadyVersion, uiState.followingBusId) {
        val handle = mapHandle ?: return@LaunchedEffect
        if (!styleReady || uiState.followingBusId == null) return@LaunchedEffect
        viewModel.followedBusPoseFlow.collect { pose ->
            if (pose == null) return@collect
            handle.jumpToPoint(pose.longitude, pose.latitude, 15.6)
        }
    }

    LaunchedEffect(mapHandle, styleReadyVersion, uiState.cameraCommand?.requestId) {
        val handle = mapHandle ?: return@LaunchedEffect
        if (!styleReady) return@LaunchedEffect
        val cmd = uiState.cameraCommand ?: return@LaunchedEffect
        when (cmd) {
            is MapCameraCommand.FitRoute -> {
                var minLat = Double.POSITIVE_INFINITY
                var maxLat = Double.NEGATIVE_INFINITY
                var minLon = Double.POSITIVE_INFINITY
                var maxLon = Double.NEGATIVE_INFINITY
                var count = 0

                fun addPt(lat: Double, lon: Double) {
                    if (!lat.isFinite() || !lon.isFinite()) return
                    if (lat < minLat) minLat = lat
                    if (lat > maxLat) maxLat = lat
                    if (lon < minLon) minLon = lon
                    if (lon > maxLon) maxLon = lon
                    count++
                }

                for (line in cmd.route.routeLines) {
                    for (pt in line) addPt(pt.latitude(), pt.longitude())
                }
                for (stop in cmd.route.stops) addPt(stop.latitude, stop.longitude)

                if (count < 2) {
                    for (line in cmd.route.oppositeRouteLines) {
                        for (pt in line) addPt(pt.latitude(), pt.longitude())
                    }
                    for (stop in cmd.route.oppositeStops) addPt(stop.latitude, stop.longitude)
                }

                if (count >= 2) {
                    handle.fitBounds(minLon, minLat, maxLon, maxLat, 700)
                }
            }

            is MapCameraCommand.MoveToPoint -> {
                handle.easeToPoint(cmd.longitude, cmd.latitude, cmd.minZoom, 420)
            }
        }
        viewModel.consumeCameraCommand(cmd.requestId)
    }

    LaunchedEffect(mapHandle, styleReadyVersion, uiState.isFollowingUser) {
        val handle = mapHandle ?: return@LaunchedEffect
        if (!styleReady || !uiState.isFollowingUser) return@LaunchedEffect
        viewModel.userLocationFlow.collect { userLoc ->
            if (userLoc == null) return@collect
            handle.easeToPoint(userLoc.longitude, userLoc.latitude, 15.6, 450)
        }
    }
}
