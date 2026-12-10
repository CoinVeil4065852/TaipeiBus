package com.example.taipeibus.backend.ws

import com.example.taipeibus.backend.state.LiveStateSnapshot
import com.example.taipeibus.proto.v1.BBox
import com.example.taipeibus.proto.v1.BusRecord
import com.example.taipeibus.proto.v1.EstimateRecord
import com.example.taipeibus.proto.v1.LiveDelta
import com.example.taipeibus.proto.v1.LiveSnapshot
import com.example.taipeibus.proto.v1.ServerMessage
import com.example.taipeibus.proto.v1.SubscribeFilter
import com.example.taipeibus.proto.v1.YouBikeRecord

/**
 * Per-client WebSocket state and diff engine.
 * Tracks exactly which Bus, YouBike, and ETA records are currently on the client,
 * emitting a full [LiveSnapshot] on initial subscribe and minimal [LiveDelta] frames thereafter.
 */
class LiveStreamSession {

    private var currentFilter: SubscribeFilter? = null
    private var hasSentSnapshot: Boolean = false
    private var lastSentRevision: Long = 0L

    private val sentBuses = HashMap<String, BusRecord>(256)
    private val sentYouBike = HashMap<String, YouBikeRecord>(256)
    private val sentEstimates = HashMap<Int, EstimateRecord>(64)

    fun currentFilter(): SubscribeFilter? = currentFilter

    fun updateFilter(filter: SubscribeFilter) {
        currentFilter = filter
    }

    /**
     * Computes the next [ServerMessage] for [snapshot] given the current [SubscribeFilter].
     * Returns `null` when nothing in the client's viewport or watched sets changed.
     */
    fun computeNextMessage(
        snapshot: LiveStateSnapshot,
        forceSnapshot: Boolean = false,
    ): ServerMessage? {
        val filter = currentFilter ?: return null

        val desiredBuses = selectDesiredBuses(snapshot, filter)
        val desiredYouBike = selectDesiredYouBike(snapshot, filter)
        val desiredEstimates = selectDesiredEstimates(snapshot, filter)

        if (!hasSentSnapshot || forceSnapshot) {
            hasSentSnapshot = true
            lastSentRevision = snapshot.revision
            sentBuses.clear()
            sentBuses.putAll(desiredBuses)
            sentYouBike.clear()
            sentYouBike.putAll(desiredYouBike)
            sentEstimates.clear()
            sentEstimates.putAll(desiredEstimates)

            return ServerMessage(
                snapshot = LiveSnapshot(
                    revision = snapshot.revision,
                    server_time_ms = snapshot.serverTimeMs,
                    bus_update_time = snapshot.busUpdateTime,
                    total_active_buses = snapshot.buses.size,
                    buses = desiredBuses.values.toList(),
                    youbike_stations = desiredYouBike.values.toList(),
                    estimates = desiredEstimates.values.toList(),
                ),
            )
        }

        val busUpserts = ArrayList<BusRecord>()
        val busRemovals = ArrayList<String>()
        for ((id, rec) in desiredBuses) {
            val prev = sentBuses[id]
            if (prev == null || prev != rec) {
                busUpserts.add(rec)
            }
        }
        val busIter = sentBuses.keys.iterator()
        while (busIter.hasNext()) {
            val id = busIter.next()
            if (!desiredBuses.containsKey(id)) {
                busRemovals.add(id)
                busIter.remove()
            }
        }
        for (rec in busUpserts) {
            sentBuses[rec.bus_id] = rec
        }

        val ybUpserts = ArrayList<YouBikeRecord>()
        val ybRemovals = ArrayList<String>()
        for ((id, rec) in desiredYouBike) {
            val prev = sentYouBike[id]
            if (prev == null || prev != rec) {
                ybUpserts.add(rec)
            }
        }
        val ybIter = sentYouBike.keys.iterator()
        while (ybIter.hasNext()) {
            val id = ybIter.next()
            if (!desiredYouBike.containsKey(id)) {
                ybRemovals.add(id)
                ybIter.remove()
            }
        }
        for (rec in ybUpserts) {
            sentYouBike[rec.station_no] = rec
        }

        val estUpserts = ArrayList<EstimateRecord>()
        val estRemovals = ArrayList<Int>()
        for ((stopId, rec) in desiredEstimates) {
            val prev = sentEstimates[stopId]
            if (prev == null || prev != rec) {
                estUpserts.add(rec)
            }
        }
        val estIter = sentEstimates.keys.iterator()
        while (estIter.hasNext()) {
            val stopId = estIter.next()
            if (!desiredEstimates.containsKey(stopId)) {
                estRemovals.add(stopId)
                estIter.remove()
            }
        }
        for (rec in estUpserts) {
            sentEstimates[rec.stop_id] = rec
        }

        if (busUpserts.isEmpty() && busRemovals.isEmpty() &&
            ybUpserts.isEmpty() && ybRemovals.isEmpty() &&
            estUpserts.isEmpty() && estRemovals.isEmpty()
        ) {
            lastSentRevision = snapshot.revision
            return null
        }

        val baseRevision = lastSentRevision
        lastSentRevision = snapshot.revision

        return ServerMessage(
            delta = LiveDelta(
                base_revision = baseRevision,
                revision = snapshot.revision,
                server_time_ms = snapshot.serverTimeMs,
                bus_update_time = snapshot.busUpdateTime,
                total_active_buses = snapshot.buses.size,
                bus_upserts = busUpserts,
                bus_removals = busRemovals,
                youbike_upserts = ybUpserts,
                youbike_removals = ybRemovals,
                estimate_upserts = estUpserts,
                estimate_removals = estRemovals,
            ),
        )
    }

    private fun selectDesiredBuses(
        snapshot: LiveStateSnapshot,
        filter: SubscribeFilter,
    ): Map<String, BusRecord> {
        val pinnedRoutes = if (filter.pinned_route_ids.isNotEmpty()) {
            filter.pinned_route_ids.toHashSet()
        } else {
            emptySet()
        }
        val pinnedBuses = if (filter.pinned_bus_ids.isNotEmpty()) {
            filter.pinned_bus_ids.toHashSet()
        } else {
            emptySet()
        }

        val bbox = filter.bbox
        val includeViewportBuses = filter.enable_buses &&
            filter.include_all_buses &&
            filter.zoom_level >= MIN_ALL_BUSES_ZOOM &&
            bbox != null &&
            isBboxWithinSpan(bbox, MAX_BUS_LAT_SPAN_E6, MAX_BUS_LON_SPAN_E6)

        if (!includeViewportBuses && pinnedRoutes.isEmpty() && pinnedBuses.isEmpty()) {
            return emptyMap()
        }

        val out = HashMap<String, BusRecord>(256)
        for ((busId, bus) in snapshot.buses) {
            val isPinned = (pinnedBuses.isNotEmpty() && pinnedBuses.contains(busId)) ||
                (pinnedRoutes.isNotEmpty() &&
                    (pinnedRoutes.contains(bus.main_route_id) || pinnedRoutes.contains(bus.path_attribute_id)))

            if (isPinned || (includeViewportBuses && bbox != null && containsPoint(bbox, bus.lat_e6, bus.lon_e6))) {
                out[busId] = bus
            }
        }
        return out
    }

    private fun selectDesiredYouBike(
        snapshot: LiveStateSnapshot,
        filter: SubscribeFilter,
    ): Map<String, YouBikeRecord> {
        if (!filter.enable_youbike) return emptyMap()
        val bbox = filter.bbox ?: return emptyMap()
        if (filter.zoom_level < MIN_YOUBIKE_ZOOM) return emptyMap()
        if (!isBboxWithinSpan(bbox, MAX_YOUBIKE_LAT_SPAN_E6, MAX_YOUBIKE_LON_SPAN_E6)) return emptyMap()

        val out = HashMap<String, YouBikeRecord>(256)
        for ((stationNo, st) in snapshot.youBikeStations) {
            if (containsPoint(bbox, st.lat_e6, st.lon_e6)) {
                out[stationNo] = st
            }
        }
        return out
    }

    private fun selectDesiredEstimates(
        snapshot: LiveStateSnapshot,
        filter: SubscribeFilter,
    ): Map<Int, EstimateRecord> {
        if (filter.watch_stop_ids.isEmpty()) return emptyMap()
        val preferredRouteId = filter.watch_eta_route_id.takeIf { it > 0 }
        val out = HashMap<Int, EstimateRecord>(filter.watch_stop_ids.size * 2)

        for (stopId in filter.watch_stop_ids) {
            val candidates = snapshot.estimatesByStopId[stopId] ?: continue
            var best: EstimateRecord? = null
            for (cand in candidates) {
                if (preferredRouteId == null || cand.route_id == preferredRouteId || best == null) {
                    val existing = best
                    val isBetter = existing == null ||
                        (existing.estimate_seconds < 0 && cand.estimate_seconds >= 0) ||
                        (existing.estimate_seconds >= 0 && cand.estimate_seconds >= 0 && cand.estimate_seconds < existing.estimate_seconds)
                    val shouldWrite = existing == null ||
                        (preferredRouteId != null && cand.route_id == preferredRouteId && (existing.route_id != preferredRouteId || isBetter)) ||
                        (preferredRouteId == null && isBetter)
                    if (shouldWrite) {
                        best = cand
                    }
                }
            }
            if (best != null) {
                out[stopId] = best
            }
        }
        return out
    }

    private fun containsPoint(bbox: BBox, latE6: Int, lonE6: Int): Boolean {
        return latE6 in bbox.min_lat_e6..bbox.max_lat_e6 &&
            lonE6 in bbox.min_lon_e6..bbox.max_lon_e6
    }

    private fun isBboxWithinSpan(bbox: BBox, maxLatSpanE6: Int, maxLonSpanE6: Int): Boolean {
        val latSpan = bbox.max_lat_e6 - bbox.min_lat_e6
        val lonSpan = bbox.max_lon_e6 - bbox.min_lon_e6
        return latSpan in 0..maxLatSpanE6 && lonSpan in 0..maxLonSpanE6
    }

    companion object {
        const val MIN_ALL_BUSES_ZOOM = 12.0f
        const val MIN_YOUBIKE_ZOOM = 12.5f
        // ~0.65 deg lat (~72 km), ~0.85 deg lon (~85 km) covers metro Taipei when zoomed >= 12
        const val MAX_BUS_LAT_SPAN_E6 = 650_000
        const val MAX_BUS_LON_SPAN_E6 = 850_000
        const val MAX_YOUBIKE_LAT_SPAN_E6 = 450_000
        const val MAX_YOUBIKE_LON_SPAN_E6 = 600_000
    }
}
