package com.example.taipeibus.backend.state

import com.example.taipeibus.backend.storage.BackendSqliteStore
import com.example.taipeibus.backend.upstream.RawBusStop
import com.example.taipeibus.backend.upstream.RouteCatalogData
import com.example.taipeibus.proto.v1.BusArrivalEventRecord
import com.example.taipeibus.proto.v1.BusRecord
import com.example.taipeibus.shared.CoordPacker
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Tracks bus-to-stop transitions across continuous polling batches and persists deduplicated
 * arrival events into [BackendSqliteStore] with rolling retention pruning.
 */
class BusArrivalTracker(
    private val sqliteStore: BackendSqliteStore,
    private val retentionDays: Int = DEFAULT_RETENTION_DAYS,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val logger = LoggerFactory.getLogger(BusArrivalTracker::class.java)

    private data class TrackedBusState(
        val routeId: Int,
        val goBack: Int,
        val lastArrivedStopId: Int,
        val lastArrivedAtMs: Long,
        val wasAtStop: Boolean,
        val lastSeenAtMs: Long,
    )

    private val trackedBuses = ConcurrentHashMap<String, TrackedBusState>(2048)
    private val lastPruneEpochMs = AtomicLong(0L)

    fun onBusBatch(
        buses: Map<String, BusRecord>,
        routeCatalog: RouteCatalogData,
        stopsById: Map<Int, RawBusStop>,
        stopsByRouteDir: Map<Pair<Int, Int>, List<RawBusStop>>,
    ): Int {
        if (buses.isEmpty()) return 0
        val nowMs = clock()
        val newArrivals = ArrayList<BusArrivalEventRecord>()

        for ((busId, bus) in buses) {
            if (bus.main_route_id <= 0 || bus.duty_status == 2) continue

            val eventTimeMs = if (bus.data_time_epoch_ms > 0L) bus.data_time_epoch_ms else nowMs
            val prev = trackedBuses[busId]

            var arrivedStop: RawBusStop? = null
            var detectedDeparted = false

            fun findNearestStopByGps(): Pair<RawBusStop?, Double> {
                val lat = CoordPacker.fromE6(bus.lat_e6)
                val lon = CoordPacker.fromE6(bus.lon_e6)
                val routeStops = stopsByRouteDir[bus.main_route_id to bus.go_back]
                if (routeStops.isNullOrEmpty()) return null to Double.MAX_VALUE
                var nearest: RawBusStop? = null
                var nearestDistM = Double.MAX_VALUE
                for (st in routeStops) {
                    val d = haversineMeters(lat, lon, st.latitude, st.longitude)
                    if (d < nearestDistM) {
                        nearestDistM = d
                        nearest = st
                    }
                }
                return nearest to nearestDistM
            }

            when {
                bus.stop_id > 0 && bus.car_on_stop == CAR_ON_STOP_AT_STOP -> {
                    arrivedStop = stopsById[bus.stop_id]
                    if (arrivedStop == null) {
                        val (nearest, distM) = findNearestStopByGps()
                        if (nearest != null && distM <= GPS_ARRIVAL_RADIUS_M) {
                            arrivedStop = nearest
                        }
                    }
                }

                bus.stop_id > 0 && bus.car_on_stop == CAR_ON_STOP_DEPARTED -> {
                    detectedDeparted = true
                }

                else -> {
                    val (nearest, nearestDistM) = findNearestStopByGps()
                    if (nearest != null && nearestDistM <= GPS_ARRIVAL_RADIUS_M) {
                        arrivedStop = nearest
                    } else if (prev != null && prev.wasAtStop) {
                        val lat = CoordPacker.fromE6(bus.lat_e6)
                        val lon = CoordPacker.fromE6(bus.lon_e6)
                        val prevStop = stopsById[prev.lastArrivedStopId]
                        if (prevStop == null || haversineMeters(
                                lat,
                                lon,
                                prevStop.latitude,
                                prevStop.longitude
                            ) > GPS_DEPART_RADIUS_M
                        ) {
                            detectedDeparted = true
                        }
                    }
                }
            }

            if (arrivedStop != null) {
                val sameStopAndRoute = prev != null &&
                        prev.lastArrivedStopId == arrivedStop.id &&
                        prev.routeId == bus.main_route_id &&
                        prev.goBack == bus.go_back

                val shouldSkipDuplicate = sameStopAndRoute &&
                        (prev.wasAtStop || (eventTimeMs - prev.lastArrivedAtMs) < REENTRY_COOLDOWN_MS)

                if (!shouldSkipDuplicate) {
                    val routeName = routeCatalog.byId[bus.main_route_id]?.name_zh
                        ?.takeIf { it.isNotBlank() }
                        ?: bus.route_name_fallback.ifBlank { bus.main_route_id.toString() }
                    newArrivals.add(
                        BusArrivalEventRecord(
                            bus_id = busId,
                            route_id = bus.main_route_id,
                            route_name = routeName,
                            go_back = bus.go_back,
                            stop_id = arrivedStop.id,
                            stop_name = arrivedStop.nameZh.ifBlank { arrivedStop.id.toString() },
                            arrived_at_ms = eventTimeMs,
                            occupancy_level = bus.occupancy_level,
                            passenger_count_plus_one = bus.passenger_count_plus_one,
                        ),
                    )
                    trackedBuses[busId] = TrackedBusState(
                        routeId = bus.main_route_id,
                        goBack = bus.go_back,
                        lastArrivedStopId = arrivedStop.id,
                        lastArrivedAtMs = eventTimeMs,
                        wasAtStop = true,
                        lastSeenAtMs = nowMs,
                    )
                } else {
                    trackedBuses[busId] = prev.copy(
                        wasAtStop = true,
                        lastSeenAtMs = nowMs,
                    )
                }
            } else if (prev != null) {
                trackedBuses[busId] = prev.copy(
                    wasAtStop = !detectedDeparted && prev.wasAtStop,
                    lastSeenAtMs = nowMs,
                )
            }
        }

        if (newArrivals.isNotEmpty()) {
            sqliteStore.insertArrivalsBatch(newArrivals)
        }
        return newArrivals.size
    }

    fun pruneExpiredIfDue(force: Boolean = false) {
        val nowMs = clock()
        val last = lastPruneEpochMs.get()
        if (!force && last > 0L && (nowMs - last) < PRUNE_INTERVAL_MS) return
        if (!lastPruneEpochMs.compareAndSet(last, nowMs)) return

        val cutoffMs = nowMs - retentionDays.toLong() * MS_PER_DAY
        val deletedRows = runCatching { sqliteStore.pruneArrivalsBefore(cutoffMs) }.getOrDefault(0)

        val stateCutoff = nowMs - STALE_STATE_EVICT_MS
        var evictedStates = 0
        val iter = trackedBuses.entries.iterator()
        while (iter.hasNext()) {
            if (iter.next().value.lastSeenAtMs < stateCutoff) {
                iter.remove()
                evictedStates++
            }
        }
        if (deletedRows > 0 || evictedStates > 0) {
            logger.info(
                "Pruned arrival history: deletedRows={}, evictedBusStates={}",
                deletedRows,
                evictedStates,
            )
        }
    }

    companion object {
        const val DEFAULT_RETENTION_DAYS = 70
        const val MS_PER_DAY = 86_400_000L
        private const val CAR_ON_STOP_DEPARTED = 1
        private const val CAR_ON_STOP_AT_STOP = 2
        private const val GPS_ARRIVAL_RADIUS_M = 35.0
        private const val GPS_DEPART_RADIUS_M = 65.0
        private const val REENTRY_COOLDOWN_MS = 180_000L
        private const val PRUNE_INTERVAL_MS = 30L * 60_000L
        private const val STALE_STATE_EVICT_MS = 6L * 3600_000L
        private const val EARTH_RADIUS_M = 6_371_000.0

        private fun haversineMeters(
            lat1: Double,
            lon1: Double,
            lat2: Double,
            lon2: Double,
        ): Double {
            val dLat = (lat2 - lat1) * PI / 180.0
            val dLon = (lon2 - lon1) * PI / 180.0
            val rLat1 = lat1 * PI / 180.0
            val rLat2 = lat2 * PI / 180.0
            val a = sin(dLat / 2.0) * sin(dLat / 2.0) +
                    cos(rLat1) * cos(rLat2) * sin(dLon / 2.0) * sin(dLon / 2.0)
            val c = 2.0 * atan2(sqrt(a), sqrt((1.0 - a).coerceAtLeast(0.0)))
            return EARTH_RADIUS_M * c
        }
    }
}
