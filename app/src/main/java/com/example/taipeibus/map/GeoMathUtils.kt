package com.example.taipeibus.map

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

data class RenderedBusPose(
    val longitude: Double,
    val latitude: Double,
    val azimuth: Float,
)

/**
 * Represents the current MapLibre camera viewport with precomputed overscan buffers
 * for culling live bus (90% overscan) and YouBike (110% overscan) features outside
 * the visible region while keeping fast panning completely pop-in-free.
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

    val ybPaddedMinLat: Double = minLat - latSpan * YOUBIKE_OVERSCAN_RATIO
    val ybPaddedMaxLat: Double = maxLat + latSpan * YOUBIKE_OVERSCAN_RATIO
    val ybPaddedMinLon: Double = minLon - lonSpan * YOUBIKE_OVERSCAN_RATIO
    val ybPaddedMaxLon: Double = maxLon + lonSpan * YOUBIKE_OVERSCAN_RATIO

    fun containsWithOverscan(lat: Double, lon: Double): Boolean {
        return lat in paddedMinLat..paddedMaxLat && lon in paddedMinLon..paddedMaxLon
    }

    fun containsWithYouBikeOverscan(lat: Double, lon: Double): Boolean {
        return lat in ybPaddedMinLat..ybPaddedMaxLat && lon in ybPaddedMinLon..ybPaddedMaxLon
    }

    /**
     * Returns true if this viewport (plus a 30% inner safety margin on all 4 edges)
     * is completely contained within [built]'s 90%-overscanned bounds, ignoring
     * zoom-in area shrinkage so active zoom-in gestures never trigger pointless rebuilds.
     */
    fun isSpatiallyCoveredBy(built: CameraViewport): Boolean {
        val marginLat = latSpan * SAFETY_MARGIN_RATIO
        val marginLon = lonSpan * SAFETY_MARGIN_RATIO
        return (minLat - marginLat) >= built.paddedMinLat &&
                (maxLat + marginLat) <= built.paddedMaxLat &&
                (minLon - marginLon) >= built.paddedMinLon &&
                (maxLon + marginLon) <= built.paddedMaxLon
    }

    /**
     * Returns true if this viewport (plus a 30% inner safety margin on all 4 edges)
     * is completely contained within [built]'s 90%-overscanned bounds, and [built]
     * is not more than 7x larger in area (after zooming in by > ~1.4 zoom levels).
     */
    fun isCoveredBy(built: CameraViewport): Boolean {
        if (!isSpatiallyCoveredBy(built)) return false
        val areaRatio = (built.latSpan * built.lonSpan) / (latSpan * lonSpan)
        return areaRatio <= 7.0
    }

    /**
     * Returns true if YouBike stations rendered for [built] spatially cover this viewport
     * with a 35% inner safety margin and matching render-zoom visibility state, ignoring
     * zoom-in area shrinkage during active camera gestures.
     */
    fun isYouBikeSpatiallyCoveredBy(built: CameraViewport): Boolean {
        val wasVisible = built.zoom >= YOUBIKE_MIN_RENDER_ZOOM
        val nowVisible = zoom >= YOUBIKE_MIN_RENDER_ZOOM
        if (wasVisible != nowVisible) return false
        if (!nowVisible) return true
        val marginLat = latSpan * 0.35
        val marginLon = lonSpan * 0.35
        return (minLat - marginLat) >= built.ybPaddedMinLat &&
                (maxLat + marginLat) <= built.ybPaddedMaxLat &&
                (minLon - marginLon) >= built.ybPaddedMinLon &&
                (maxLon + marginLon) <= built.ybPaddedMaxLon
    }

    /**
     * Returns true if YouBike stations rendered for [built] still cover this viewport
     * with a 35% inner safety margin and matching render-zoom visibility state.
     */
    fun isYouBikeCoveredBy(built: CameraViewport): Boolean {
        if (!isYouBikeSpatiallyCoveredBy(built)) return false
        if (zoom < YOUBIKE_MIN_RENDER_ZOOM) return true
        val areaRatio = (built.latSpan * built.lonSpan) / (latSpan * lonSpan)
        return areaRatio <= 7.0
    }

    companion object {
        const val VIEWPORT_OVERSCAN_RATIO = 0.90
        const val SAFETY_MARGIN_RATIO = 0.30
        const val YOUBIKE_OVERSCAN_RATIO = 1.10
        // Unselected YouBike icons only render at zoom >= 13.8 (selected at >= 13.5),
        // so starting viewport serialization at 13.6 avoids building hundreds of invisible
        // stations & bitmaps at z13.0-13.5 while keeping zero pop-in.
        const val YOUBIKE_MIN_RENDER_ZOOM = 13.6
    }
}

object GeoMathUtils {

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
}
