package com.example.taipeibus.ui.bus

import com.example.taipeibus.data.BusInfo
import com.example.taipeibus.data.BusStop
import com.example.taipeibus.data.BusStopPresence
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sqrt

data class RouteStopBusPositions(
    val atStop: Map<Int, List<BusInfo>> = emptyMap(),
    val betweenStops: Map<Int, List<BusInfo>> = emptyMap(),
) {
    val hasAnyBus: Boolean
        get() = atStop.isNotEmpty() || betweenStops.isNotEmpty()

    companion object {
        val EMPTY = RouteStopBusPositions()
    }
}

private const val EARTH_RADIUS_METERS = 6_371_000.0
private const val DEG_TO_RAD = PI / 180.0
private const val MAX_ROUTE_SNAP_DISTANCE_M = 500.0
private const val AT_STOP_NEAREST_DISTANCE_M = 45.0
private const val AT_STOP_SEGMENT_ENDPOINT_DISTANCE_M = 60.0
private const val SEGMENT_START_T_THRESHOLD = 0.12
private const val SEGMENT_END_T_THRESHOLD = 0.88

fun computeRouteStopBusPositions(
    stops: List<BusStop>,
    routeBuses: List<BusInfo>,
    lineKey: String,
    goBack: String,
    highlightedBusId: String? = null,
): RouteStopBusPositions {
    if (stops.isEmpty() || routeBuses.isEmpty() || lineKey.isBlank()) {
        return RouteStopBusPositions.EMPTY
    }

    val stopIndicesById = HashMap<Int, MutableList<Int>>(stops.size * 2)
    stops.forEachIndexed { index, stop ->
        stopIndicesById.getOrPut(stop.id) { ArrayList(1) }.add(index)
    }

    val atStopBuckets = HashMap<Int, MutableList<BusInfo>>()
    val betweenBuckets = HashMap<Int, MutableList<BusInfo>>()

    for (bus in routeBuses) {
        if (bus.isInactiveRoutePlaceholder) continue
        if (bus.dutyStatus == "2") continue
        if (bus.lineKey != lineKey) continue
        if (bus.goBack != goBack) continue

        val eventStopId = bus.stopId
        val matchedStopIdx = if (eventStopId != null) {
            resolveStopIndex(stopIndicesById[eventStopId], stops, bus)
        } else {
            null
        }

        if (matchedStopIdx != null) {
            when (bus.stopPresence) {
                BusStopPresence.DEPARTED -> {
                    if (matchedStopIdx < stops.lastIndex) {
                        betweenBuckets.getOrPut(matchedStopIdx) { ArrayList(1) }.add(bus)
                    }
                }

                BusStopPresence.AT_STOP, null -> {
                    atStopBuckets.getOrPut(matchedStopIdx) { ArrayList(1) }.add(bus)
                }
            }
            continue
        }

        placeByGpsFallback(
            bus = bus,
            stops = stops,
            atStopBuckets = atStopBuckets,
            betweenBuckets = betweenBuckets,
        )
    }

    if (atStopBuckets.isEmpty() && betweenBuckets.isEmpty()) {
        return RouteStopBusPositions.EMPTY
    }

    val comparator = compareByDescending<BusInfo> { it.busId == highlightedBusId }
        .thenBy { it.busId }

    val sortedAtStop = HashMap<Int, List<BusInfo>>(atStopBuckets.size * 2)
    for ((idx, list) in atStopBuckets) {
        sortedAtStop[idx] = if (list.size > 1) list.sortedWith(comparator) else list
    }

    val sortedBetween = HashMap<Int, List<BusInfo>>(betweenBuckets.size * 2)
    for ((idx, list) in betweenBuckets) {
        sortedBetween[idx] = if (list.size > 1) list.sortedWith(comparator) else list
    }

    return RouteStopBusPositions(
        atStop = sortedAtStop,
        betweenStops = sortedBetween,
    )
}

private fun resolveStopIndex(
    candidates: List<Int>?,
    stops: List<BusStop>,
    bus: BusInfo,
): Int? {
    if (candidates.isNullOrEmpty()) return null
    if (candidates.size == 1) return candidates[0]

    val cosLat = cos(bus.latitude * DEG_TO_RAD)
    var bestIdx = candidates[0]
    var bestDistSq = Double.MAX_VALUE
    for (idx in candidates) {
        val stop = stops[idx]
        val dx = (stop.longitude - bus.longitude) * DEG_TO_RAD * EARTH_RADIUS_METERS * cosLat
        val dy = (stop.latitude - bus.latitude) * DEG_TO_RAD * EARTH_RADIUS_METERS
        val distSq = dx * dx + dy * dy
        if (distSq < bestDistSq) {
            bestDistSq = distSq
            bestIdx = idx
        }
    }
    return bestIdx
}

private fun placeByGpsFallback(
    bus: BusInfo,
    stops: List<BusStop>,
    atStopBuckets: MutableMap<Int, MutableList<BusInfo>>,
    betweenBuckets: MutableMap<Int, MutableList<BusInfo>>,
) {
    if (!bus.latitude.isFinite() || !bus.longitude.isFinite()) return

    val cosLat = cos(bus.latitude * DEG_TO_RAD)
    val stopXs = DoubleArray(stops.size)
    val stopYs = DoubleArray(stops.size)

    var nearestIdx = 0
    var nearestDistSq = Double.MAX_VALUE
    for (i in stops.indices) {
        val stop = stops[i]
        val x = (stop.longitude - bus.longitude) * DEG_TO_RAD * EARTH_RADIUS_METERS * cosLat
        val y = (stop.latitude - bus.latitude) * DEG_TO_RAD * EARTH_RADIUS_METERS
        stopXs[i] = x
        stopYs[i] = y
        val dSq = x * x + y * y
        if (dSq < nearestDistSq) {
            nearestDistSq = dSq
            nearestIdx = i
        }
    }

    val nearestDist = sqrt(nearestDistSq)
    if (stops.size == 1) {
        if (nearestDist <= MAX_ROUTE_SNAP_DISTANCE_M) {
            atStopBuckets.getOrPut(0) { ArrayList(1) }.add(bus)
        }
        return
    }

    var bestSegIdx = 0
    var bestT = 0.0
    var bestSegDistSq = Double.MAX_VALUE

    for (i in 0 until stops.lastIndex) {
        val ax = stopXs[i]
        val ay = stopYs[i]
        val dx = stopXs[i + 1] - ax
        val dy = stopYs[i + 1] - ay
        val segLenSq = dx * dx + dy * dy
        val t = if (segLenSq > 1e-6) {
            ((-ax * dx - ay * dy) / segLenSq).coerceIn(0.0, 1.0)
        } else {
            0.0
        }
        val px = ax + t * dx
        val py = ay + t * dy
        val dSq = px * px + py * py
        if (dSq < bestSegDistSq) {
            bestSegDistSq = dSq
            bestSegIdx = i
            bestT = t
        }
    }

    val bestSegDist = sqrt(bestSegDistSq)
    if (minOf(nearestDist, bestSegDist) > MAX_ROUTE_SNAP_DISTANCE_M) {
        return
    }

    if (nearestDist <= AT_STOP_NEAREST_DISTANCE_M) {
        atStopBuckets.getOrPut(nearestIdx) { ArrayList(1) }.add(bus)
        return
    }

    val dStart =
        sqrt(stopXs[bestSegIdx] * stopXs[bestSegIdx] + stopYs[bestSegIdx] * stopYs[bestSegIdx])
    val dEnd = sqrt(
        stopXs[bestSegIdx + 1] * stopXs[bestSegIdx + 1] +
                stopYs[bestSegIdx + 1] * stopYs[bestSegIdx + 1],
    )

    when {
        bestT <= SEGMENT_START_T_THRESHOLD && dStart <= AT_STOP_SEGMENT_ENDPOINT_DISTANCE_M -> {
            atStopBuckets.getOrPut(bestSegIdx) { ArrayList(1) }.add(bus)
        }

        bestT >= SEGMENT_END_T_THRESHOLD && dEnd <= AT_STOP_SEGMENT_ENDPOINT_DISTANCE_M -> {
            atStopBuckets.getOrPut(bestSegIdx + 1) { ArrayList(1) }.add(bus)
        }

        else -> {
            betweenBuckets.getOrPut(bestSegIdx) { ArrayList(1) }.add(bus)
        }
    }
}
