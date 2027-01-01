package com.example.taipeibus.map

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.Looper
import android.view.MotionEvent
import androidx.core.content.ContextCompat
import com.example.taipeibus.data.SelectedBusRouteOverlay
import com.example.taipeibus.shared.TaiwanMapBounds
import com.example.taipeibus.ui.BusMapViewModel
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
import kotlin.math.pow

// Note: MapLibre's MapRenderer.setMaximumFps(fps) ignores values <= 0 (`if (maximumFps <= 0) return;`).
// Passing Int.MAX_VALUE sets expectedRenderTime to ~0.46ns, completely disabling Thread.sleep in onDrawFrame
// so the GL render thread runs uncapped at the display's native refresh rate (e.g., 120Hz).
const val MAP_FPS_UNCAPPED: Int = Int.MAX_VALUE

class MapRenderLoopController {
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

object MapControllerHelper {

    fun createConfiguredMapView(
        context: Context,
        renderLoopController: MapRenderLoopController,
    ): MapView {
        val options = MapLibreMapOptions.createFromAttributes(context)
            .compassEnabled(false)
            .logoEnabled(false)
            // Replaced by custom Material 3 MapAttributionBadge & AttributionAndLicensesDialog in BusMapScreen
            .attributionEnabled(false)
            .rotateGesturesEnabled(true)
            .tiltGesturesEnabled(true)
            // Keep shallow parent-tile prefetching for smooth online streaming without excessive bandwidth.
            .setPrefetchZoomDelta(1)
            // Transit overlay symbols already declare explicit overlap/placement rules; disabling
            // cross-source collision sweeps eliminates multi-source placement stalls during zoom/pan.
            .crossSourceCollisions(false)
            .camera(
                CameraPosition.Builder()
                    .target(
                        LatLng(
                            OfflineTileHelper.TAIPEI_MAIN_STATION_LAT,
                            OfflineTileHelper.TAIPEI_MAIN_STATION_LON,
                        ),
                    )
                    .zoom(14.5)
                    .tilt(52.0)
                    .bearing(0.0)
                    .build(),
            )
        return object : MapView(context, options) {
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

    fun hasAnyLocationPermission(context: Context): Boolean {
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

    fun applyTaiwanCameraConstraints(map: MapLibreMap) {
        val taiwanBounds = LatLngBounds.Builder()
            .include(LatLng(TaiwanMapBounds.MIN_LAT, TaiwanMapBounds.MIN_LON))
            .include(LatLng(TaiwanMapBounds.MAX_LAT, TaiwanMapBounds.MAX_LON))
            .build()
        map.setLatLngBoundsForCameraTarget(taiwanBounds)
        map.setMinZoomPreference(TaiwanMapBounds.MIN_ZOOM)
        map.setMaxZoomPreference(TaiwanMapBounds.MAX_ZOOM)
    }

    fun syncCameraViewportToViewModel(
        map: MapLibreMap,
        viewModel: BusMapViewModel,
    ) {
        runCatching {
            val pos = map.cameraPosition
            val target = pos.target ?: return
            val zoom = pos.zoom
            val bounds = map.projection.visibleRegion.latLngBounds

            val scale = 2.0.pow(14.5 - zoom.coerceIn(TaiwanMapBounds.MIN_ZOOM, 18.0))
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
    fun startMapLocationEngineForwarding(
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
    fun enableMapLocationComponent(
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
            locationComponent.renderMode =
                if (isFollowingUser) RenderMode.COMPASS else RenderMode.NORMAL
            locationComponent.cameraMode = CameraMode.NONE
        }
    }

    fun fitRouteBounds(map: MapLibreMap, route: SelectedBusRouteOverlay) {
        val points = buildList {
            route.routeLines.flatten().forEach { pt ->
                add(LatLng(pt.latitude(), pt.longitude()))
            }
            route.stops.forEach { stop ->
                add(LatLng(stop.latitude, stop.longitude))
            }
            if (isEmpty()) {
                route.oppositeRouteLines.flatten().forEach { pt ->
                    add(LatLng(pt.latitude(), pt.longitude()))
                }
                route.oppositeStops.forEach { stop ->
                    add(LatLng(stop.latitude, stop.longitude))
                }
            }
        }
        if (points.size < 2) return

        runCatching {
            val boundsBuilder = LatLngBounds.Builder()
            points.forEach { boundsBuilder.include(it) }
            val mapWidth = map.width.toFloat().takeIf { it > 0f } ?: 1080f
            val mapHeight = map.height.toFloat().takeIf { it > 0f } ?: 1920f
            val horizontalPad = (mapWidth * 0.13f).toInt().coerceIn(32, 140)
            val topPad = (mapHeight * 0.12f).toInt().coerceIn(48, 220)
            val bottomPad = (mapHeight * 0.35f).toInt()
                .coerceIn(96, 680)
                .coerceAtMost(((mapHeight * 0.65f).toInt() - topPad).coerceAtLeast(96))
            map.animateCamera(
                CameraUpdateFactory.newLatLngBounds(
                    boundsBuilder.build(),
                    horizontalPad,
                    topPad,
                    horizontalPad,
                    bottomPad,
                ),
                700,
            )
        }
    }
}
