package com.example.taipeibus.map

import com.example.taipeibus.shared.TaiwanMapBounds
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

data class RenderedBusPose(
    val longitude: Double,
    val latitude: Double,
    val azimuth: Float,
)

/**
 * Represents the current map camera viewport with precomputed overscan buffers
 * for culling live bus (90% overscan) and YouBike (110% overscan) features outside
 * the visible region while keeping fast panning completely pop-in-free.
 */
data class CameraViewport(
    val minLat: Double = TaiwanMapBounds.MIN_LAT,
    val maxLat: Double = TaiwanMapBounds.MAX_LAT,
    val minLon: Double = TaiwanMapBounds.MIN_LON,
    val maxLon: Double = TaiwanMapBounds.MAX_LON,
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

    val busStopsPaddedMinLat: Double = minLat - latSpan * BUS_STOPS_OVERSCAN_RATIO
    val busStopsPaddedMaxLat: Double = maxLat + latSpan * BUS_STOPS_OVERSCAN_RATIO
    val busStopsPaddedMinLon: Double = minLon - lonSpan * BUS_STOPS_OVERSCAN_RATIO
    val busStopsPaddedMaxLon: Double = maxLon + lonSpan * BUS_STOPS_OVERSCAN_RATIO

    fun containsWithOverscan(lat: Double, lon: Double): Boolean {
        return lat in paddedMinLat..paddedMaxLat && lon in paddedMinLon..paddedMaxLon
    }

    fun containsWithYouBikeOverscan(lat: Double, lon: Double): Boolean {
        return lat in ybPaddedMinLat..ybPaddedMaxLat && lon in ybPaddedMinLon..ybPaddedMaxLon
    }

    fun containsWithBusStopsOverscan(lat: Double, lon: Double): Boolean {
        return lat in busStopsPaddedMinLat..busStopsPaddedMaxLat &&
                lon in busStopsPaddedMinLon..busStopsPaddedMaxLon
    }

    fun isSpatiallyCoveredBy(built: CameraViewport): Boolean {
        val marginLat = latSpan * SAFETY_MARGIN_RATIO
        val marginLon = lonSpan * SAFETY_MARGIN_RATIO
        return (minLat - marginLat) >= built.paddedMinLat &&
            (maxLat + marginLat) <= built.paddedMaxLat &&
            (minLon - marginLon) >= built.paddedMinLon &&
            (maxLon + marginLon) <= built.paddedMaxLon
    }

    fun isCoveredBy(built: CameraViewport): Boolean {
        if (!isSpatiallyCoveredBy(built)) return false
        val areaRatio = (built.latSpan * built.lonSpan) / (latSpan * lonSpan)
        return areaRatio <= 7.0
    }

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

    fun isYouBikeCoveredBy(built: CameraViewport): Boolean {
        if (!isYouBikeSpatiallyCoveredBy(built)) return false
        if (zoom < YOUBIKE_MIN_RENDER_ZOOM) return true
        val areaRatio = (built.latSpan * built.lonSpan) / (latSpan * lonSpan)
        return areaRatio <= 7.0
    }

    fun isBusStopsSpatiallyCoveredBy(built: CameraViewport): Boolean {
        val wasVisible = built.zoom >= BUS_STOPS_MIN_RENDER_ZOOM
        val nowVisible = zoom >= BUS_STOPS_MIN_RENDER_ZOOM
        if (wasVisible != nowVisible) return false
        if (!nowVisible) return true
        val marginLat = latSpan * 0.25
        val marginLon = lonSpan * 0.25
        return (minLat - marginLat) >= built.busStopsPaddedMinLat &&
                (maxLat + marginLat) <= built.busStopsPaddedMaxLat &&
                (minLon - marginLon) >= built.busStopsPaddedMinLon &&
                (maxLon + marginLon) <= built.busStopsPaddedMaxLon
    }

    fun isBusStopsCoveredBy(built: CameraViewport): Boolean {
        if (!isBusStopsSpatiallyCoveredBy(built)) return false
        if (zoom < BUS_STOPS_MIN_RENDER_ZOOM) return true
        val areaRatio = (built.latSpan * built.lonSpan) / (latSpan * lonSpan)
        return areaRatio <= 7.0
    }

    companion object {
        const val VIEWPORT_OVERSCAN_RATIO = 0.90
        const val SAFETY_MARGIN_RATIO = 0.30
        const val YOUBIKE_OVERSCAN_RATIO = 1.10
        const val YOUBIKE_MIN_RENDER_ZOOM = 13.6
        const val BUS_STOPS_OVERSCAN_RATIO = 0.80
        const val BUS_STOPS_MIN_RENDER_ZOOM = 15.0
    }
}

object GeoMathUtils {
    private const val DEG_TO_RAD = PI / 180.0
    private const val RAD_TO_DEG = 180.0 / PI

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
        val phi1 = lat1 * DEG_TO_RAD
        val phi2 = lat2 * DEG_TO_RAD
        val dLambda = (lon2 - lon1) * DEG_TO_RAD
        val y = sin(dLambda) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLambda)
        val theta = atan2(y, x) * RAD_TO_DEG
        return ((theta + 360.0) % 360.0).toFloat()
    }
}
