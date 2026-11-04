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
 * Represents the current MapLibre camera viewport with a precomputed 60% overscan buffer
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
