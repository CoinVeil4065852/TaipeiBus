package com.example.taipeibus.map

import android.os.SystemClock
import com.example.taipeibus.data.BusInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

class BusPoseTrack(
    var startLon: Double,
    var startLat: Double,
    var startAzimuth: Float,
    var targetLon: Double,
    var targetLat: Double,
    var targetAzimuth: Float,
    @Volatile var currentLon: Double = targetLon,
    @Volatile var currentLat: Double = targetLat,
    @Volatile var currentAzimuth: Float = targetAzimuth,
    var hasMovedInBatch: Boolean = false,
)

class BusPoseInterpolator(
    private val scope: CoroutineScope,
    private val onRebuildRequested: () -> Unit,
) {
    @Volatile
    var poseTracks: Map<String, BusPoseTrack> = HashMap(4096)
        private set

    private var animationJob: Job? = null

    private val _isBusAnimatingFlow = MutableStateFlow(false)
    val isBusAnimatingFlow: StateFlow<Boolean> = _isBusAnimatingFlow.asStateFlow()

    private val _followedBusPoseFlow = MutableStateFlow<RenderedBusPose?>(null)
    val followedBusPoseFlow: StateFlow<RenderedBusPose?> = _followedBusPoseFlow.asStateFlow()

    fun cancelAnimation() {
        animationJob?.cancel()
        _isBusAnimatingFlow.value = false
    }

    /**
     * Cancels any in-flight 30fps bus pose animation when the user starts panning/zooming
     * and snaps moving tracks to their latest target coordinates in memory without triggering
     * a mid-gesture `GeoJsonSource.setGeoJson()` storm.
     * Returns true if an active animation was interrupted and needs a flush on camera idle.
     */
    fun snapAnimationToTargetsWithoutRebuild(): Boolean {
        val wasAnimating = animationJob?.isActive == true
        if (!wasAnimating) return false
        animationJob?.cancel()
        _isBusAnimatingFlow.value = false
        val tracks = poseTracks
        for (track in tracks.values) {
            if (track.hasMovedInBatch) {
                track.currentLon = track.targetLon
                track.currentLat = track.targetLat
                track.currentAzimuth = track.targetAzimuth
                track.hasMovedInBatch = false
            }
        }
        return true
    }

    fun clearFollowedBusPose() {
        _followedBusPoseFlow.value = null
    }

    fun updateFollowedBusPoseImmediate(bus: BusInfo) {
        val track = poseTracks[bus.busId]
        _followedBusPoseFlow.value = if (track != null) {
            RenderedBusPose(track.currentLon, track.currentLat, track.currentAzimuth)
        } else {
            RenderedBusPose(bus.longitude, bus.latitude, bus.azimuth)
        }
    }

    /**
     * Smoothly interpolates only buses whose coordinates or heading actually changed,
     * while triggering MapLibre GeoJSON string rebuilds on a background dispatcher.
     * When `cameraViewport.zoom < 12.5`, the camera is actively panning/zooming (without
     * following a bus), or app is in background, skips multi-frame interpolation to avoid
     * starving MapLibre's worker/render threads with 30fps `setGeoJson()` storms.
     */
    fun animateBusPosesToNewSnapshot(
        newBuses: List<BusInfo>,
        selectedBusId: String?,
        followingBusIdProvider: () -> String?,
        pinnedBusIds: Set<String>,
        pinnedLineKeys: Set<String> = emptySet(),
        activeLineKey: String?,
        activeStopLineKeys: Set<String> = emptySet(),
        isBusEnabledProvider: () -> Boolean,
        isAppInForegroundProvider: () -> Boolean,
        cameraViewportProvider: () -> CameraViewport,
        isCameraMovingProvider: () -> Boolean = { false },
        onDeferredDuringCameraMove: (() -> Unit)? = null,
    ) {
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
            val folId = followingBusIdProvider()
            _followedBusPoseFlow.value = folId?.let { initialTracks[it] }?.let {
                RenderedBusPose(it.currentLon, it.currentLat, it.currentAzimuth)
            }
            onRebuildRequested()
            return
        }

        val updatedTracks = HashMap<String, BusPoseTrack>(newBuses.size * 4 / 3 + 1)
        val movingTracks = ArrayList<BusPoseTrack>(512)
        val activeViewport = cameraViewportProvider()
        val currentFollowingId = followingBusIdProvider()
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
                    GeoMathUtils.computeBearingDegrees(
                        lat1 = prev.currentLat,
                        lon1 = prev.currentLon,
                        lat2 = bus.latitude,
                        lon2 = bus.longitude,
                    )
                } else {
                    bus.azimuth
                }
                val movedHeading =
                    abs(GeoMathUtils.shortestAngleDelta(prev.currentAzimuth, targetHeading)) > 1.5f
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
                        val isHighlighted = bus.busId == selectedBusId ||
                                bus.busId == currentFollowingId ||
                                pinnedBusIds.contains(bus.busId) ||
                                pinnedLineKeys.contains(bus.lineKey) ||
                                (activeLineKey != null && bus.lineKey == activeLineKey) ||
                                activeStopLineKeys.contains(bus.lineKey)
                        if (
                            isHighlighted ||
                            (isBusEnabledProvider() && (
                                    activeViewport.containsWithOverscan(
                                        bus.latitude,
                                        bus.longitude,
                                    ) ||
                                    activeViewport.containsWithOverscan(
                                        prev.currentLat,
                                        prev.currentLon,
                                    )
                                    ))
                        ) {
                            hasVisibleMovement = true
                        }
                    }
                }
            }
        }
        poseTracks = updatedTracks

        val suppressForCameraGesture = isCameraMovingProvider() && currentFollowingId == null
        val shouldSkipMultiFrameAnimation = !hasVisibleMovement ||
                !isAppInForegroundProvider() ||
                activeViewport.zoom < MIN_BUS_ANIMATION_ZOOM ||
                suppressForCameraGesture

        if (shouldSkipMultiFrameAnimation) {
            for (i in 0 until movingTracks.size) {
                val tr = movingTracks[i]
                tr.currentLon = tr.targetLon
                tr.currentLat = tr.targetLat
                tr.currentAzimuth = tr.targetAzimuth
                tr.hasMovedInBatch = false
            }
            val folId = followingBusIdProvider()
            _followedBusPoseFlow.value = folId?.let { updatedTracks[it] }?.let {
                RenderedBusPose(it.currentLon, it.currentLat, it.currentAzimuth)
            }
            if (suppressForCameraGesture && onDeferredDuringCameraMove != null) {
                onDeferredDuringCameraMove()
            } else {
                onRebuildRequested()
            }
            return
        }

        animationJob = scope.launch(Dispatchers.Default) {
            _isBusAnimatingFlow.value = true
            try {
                val durationMs = ANIMATION_DURATION_MS
                val frameDelayMs = ANIMATION_FRAME_DELAY_MS
                val startRealtime = SystemClock.elapsedRealtime()

                while (isActive && isAppInForegroundProvider()) {
                    val gestureInterrupt = isCameraMovingProvider() && followingBusIdProvider() == null
                    if (gestureInterrupt || cameraViewportProvider().zoom < MIN_BUS_ANIMATION_ZOOM) {
                        for (i in 0 until movingTracks.size) {
                            val tr = movingTracks[i]
                            tr.currentLon = tr.targetLon
                            tr.currentLat = tr.targetLat
                            tr.currentAzimuth = tr.targetAzimuth
                            tr.hasMovedInBatch = false
                        }
                        val folId = followingBusIdProvider()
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
                        if (gestureInterrupt && onDeferredDuringCameraMove != null) {
                            onDeferredDuringCameraMove()
                        } else {
                            onRebuildRequested()
                        }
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
                        tr.currentAzimuth = GeoMathUtils.lerpAngleDegrees(
                            tr.startAzimuth,
                            tr.targetAzimuth,
                            eased,
                        )
                    }

                    val folId = followingBusIdProvider()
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

                    onRebuildRequested()

                    if (rawFraction >= 1f) break
                    delay(frameDelayMs)
                }
            } finally {
                _isBusAnimatingFlow.value = false
            }
        }
    }

    companion object {
        private const val ANIMATION_DURATION_MS = 1_050L
        private const val ANIMATION_FRAME_DELAY_MS = 33L // High-refresh-rate interpolation
        const val MIN_BUS_ANIMATION_ZOOM = 12.5
    }
}
