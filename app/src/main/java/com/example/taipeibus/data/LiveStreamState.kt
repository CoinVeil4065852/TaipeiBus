package com.example.taipeibus.data

import com.example.taipeibus.map.CameraViewport
import com.example.taipeibus.proto.v1.BBox
import com.example.taipeibus.proto.v1.BusRecord
import com.example.taipeibus.proto.v1.EstimateRecord
import com.example.taipeibus.proto.v1.RouteActiveCount
import com.example.taipeibus.proto.v1.ServerMessage
import com.example.taipeibus.proto.v1.YouBikeAvailabilityRecord
import com.example.taipeibus.proto.v1.YouBikeRecord
import com.example.taipeibus.shared.CoordPacker
import com.example.taipeibus.shared.TaipeiTimeUtils
import kotlin.math.abs

/**
 * Citywide active bus counts for a single main route ID, kept accurate even when
 * live bus markers are viewport-scoped.
 */
data class RouteActiveCountInfo(
    val mainRouteId: Int,
    val goCount: Int,
    val backCount: Int,
    val otherCount: Int = 0,
) {
    val totalCount: Int
        get() = goCount + backCount + otherCount
}

/**
 * Immutable snapshot emitted after applying a [ServerMessage] (snapshot or delta)
 * or hydrating from persistent offline SQLite cache.
 */
data class AppliedLiveState(
    val revision: Long,
    val busUpdateTime: String,
    val totalActiveBuses: Int,
    val buses: List<BusInfo>,
    val busesById: Map<String, BusInfo>,
    val routeActiveCounts: Map<Int, RouteActiveCountInfo>,
    val youBikeStations: List<YouBikeStation>,
    val youBikeByNo: Map<String, YouBikeStation>,
    val estimatesByStopId: Map<Int, StopEtaInfo>,
    val busesChanged: Boolean,
    val routeActiveCountsChanged: Boolean,
    val youBikeChanged: Boolean,
    val estimatesChanged: Boolean,
    val hasUnknownYouBikeStation: Boolean = false,
)

object ProtoMappers {

    fun toBusInfo(
        record: BusRecord,
        routesById: Map<Int, BusRouteMeta>,
        routesByPathAttr: Map<Int, BusRouteMeta>,
    ): BusInfo {
        val mainId = record.main_route_id.takeIf { it > 0 }
        val pathAttrId = record.path_attribute_id.takeIf { it > 0 }
        val routeMeta = (mainId?.let { routesById[it] }
            ?: pathAttrId?.let { routesByPathAttr[it] ?: routesById[it] })
        val resolvedMainId = routeMeta?.id ?: mainId
        val resolvedRouteId = (resolvedMainId ?: pathAttrId)?.toString().orEmpty()
        val displayRouteName = routeMeta?.nameZh?.takeIf { it.isNotBlank() }
            ?: record.route_name_fallback.takeIf { it.isNotBlank() }
            ?: resolvedRouteId.takeIf { it.isNotBlank() }
            ?: record.bus_id
        val epochMs = record.data_time_epoch_ms.takeIf { it > 0L }
        val dataTime = if (epochMs != null) TaipeiTimeUtils.formatTaipeiDataTime(epochMs) else ""

        return BusInfo(
            busId = record.bus_id,
            routeId = resolvedRouteId,
            mainRouteId = resolvedMainId,
            pathAttributeId = pathAttrId ?: routeMeta?.pathAttributeId,
            routeName = displayRouteName,
            subRouteName = routeMeta?.pathAttributeName.orEmpty(),
            departureZh = routeMeta?.departureZh.orEmpty(),
            destinationZh = routeMeta?.destinationZh.orEmpty(),
            providerName = routeMeta?.providerName.orEmpty(),
            goBack = record.go_back.toString(),
            longitude = CoordPacker.fromE6(record.lon_e6),
            latitude = CoordPacker.fromE6(record.lat_e6),
            speed = record.speed,
            azimuth = record.azimuth_x10 / 10f,
            carType = record.car_type.toString(),
            dutyStatus = record.duty_status.toString(),
            busStatus = record.bus_status.toString(),
            dataTime = dataTime,
            dataTimeEpochMillis = epochMs,
        )
    }

    fun toRouteActiveCountInfo(record: RouteActiveCount): RouteActiveCountInfo {
        return RouteActiveCountInfo(
            mainRouteId = record.main_route_id,
            goCount = record.go_count,
            backCount = record.back_count,
            otherCount = record.other_count,
        )
    }

    fun toYouBikeStation(record: YouBikeRecord): YouBikeStation {
        val areaCode = if (record.area_code_num == 5) {
            YouBikeStation.AREA_CODE_NEW_TAIPEI
        } else {
            YouBikeStation.AREA_CODE_TAIPEI
        }
        return YouBikeStation(
            stationNo = record.station_no,
            areaCode = areaCode,
            nameTw = record.name_tw,
            districtTw = record.district_tw,
            addressTw = record.address_tw,
            status = record.status,
            totalSpaces = record.total_spaces,
            availableBikes = record.available_bikes,
            ordinaryBikes = record.ordinary_bikes,
            electricBikes = record.electric_bikes,
            emptySpaces = record.empty_spaces,
            forbiddenSpaces = record.forbidden_spaces,
            latitude = CoordPacker.fromE6(record.lat_e6),
            longitude = CoordPacker.fromE6(record.lon_e6),
            updatedAt = record.updated_at,
        )
    }

    fun applyYouBikeAvailability(
        existing: YouBikeStation,
        avail: YouBikeAvailabilityRecord,
    ): YouBikeStation {
        return existing.copy(
            status = avail.status,
            availableBikes = avail.available_bikes,
            ordinaryBikes = avail.ordinary_bikes,
            electricBikes = avail.electric_bikes,
            emptySpaces = avail.empty_spaces,
            forbiddenSpaces = avail.forbidden_spaces,
            updatedAt = avail.updated_at.ifBlank { existing.updatedAt },
        )
    }

    fun toStopEtaInfo(record: EstimateRecord): StopEtaInfo {
        return StopEtaInfo(
            stopId = record.stop_id,
            estimateSeconds = record.estimate_seconds,
            goBack = record.go_back.toString(),
        )
    }
}

/**
 * Pure in-memory accumulator that applies incoming Protobuf [ServerMessage] snapshots and deltas,
 * hydrates from local SQLite offline cache, and merges slim YouBike availability updates onto
 * the full local ~2,800-station catalog.
 */
class LiveStreamAccumulator {

    private val busesMap = LinkedHashMap<String, BusInfo>(512)
    private val busLastTouchedMs = HashMap<String, Long>(512)
    private val routeActiveCountsMap = HashMap<Int, RouteActiveCountInfo>(512)
    private val youBikeMap = LinkedHashMap<String, YouBikeStation>(3000)
    private val estimatesMap = LinkedHashMap<Int, StopEtaInfo>(64)

    var lastRevision: Long = 0L
        private set
    private var lastBusUpdateTime: String = ""
    private var lastTotalActiveBuses: Int = 0

    /**
     * Hydrates the accumulator from local SQLite offline cache on cold start.
     * Never overwrites fresher entries already received from a live WebSocket frame.
     */
    fun hydrateFromCache(
        buses: List<BusInfo>,
        youBikeStations: List<YouBikeStation>,
        routeActiveCounts: Map<Int, RouteActiveCountInfo>,
        busUpdateTime: String,
        totalActiveBuses: Int,
        nowMs: Long = System.currentTimeMillis(),
    ): AppliedLiveState {
        var busesChanged = false
        for (bus in buses) {
            if (!busesMap.containsKey(bus.busId)) {
                busesMap[bus.busId] = bus
                busLastTouchedMs[bus.busId] = nowMs
                busesChanged = true
            }
        }
        var ybChanged = false
        for (st in youBikeStations) {
            if (!youBikeMap.containsKey(st.stationNo)) {
                youBikeMap[st.stationNo] = st
                ybChanged = true
            }
        }
        var countsChanged = false
        if (routeActiveCountsMap.isEmpty() && routeActiveCounts.isNotEmpty()) {
            routeActiveCountsMap.putAll(routeActiveCounts)
            countsChanged = true
        }
        if (lastBusUpdateTime.isBlank() && busUpdateTime.isNotBlank()) {
            lastBusUpdateTime = busUpdateTime
        }
        if (lastTotalActiveBuses == 0 && totalActiveBuses > 0) {
            lastTotalActiveBuses = totalActiveBuses
        }
        return emitState(
            busesChanged = busesChanged,
            routeActiveCountsChanged = countsChanged,
            youBikeChanged = ybChanged,
            estimatesChanged = false,
        )
    }

    /**
     * Merges the full static YouBike catalog (~2,800 stations) into memory while preserving
     * fresher live availability counts for stations already updated over WebSocket.
     */
    fun mergeYouBikeCatalog(stations: List<YouBikeStation>): AppliedLiveState {
        if (stations.isEmpty()) {
            return emitState(
                busesChanged = false,
                routeActiveCountsChanged = false,
                youBikeChanged = false,
                estimatesChanged = false,
            )
        }
        val catalogIds = HashSet<String>(stations.size * 4 / 3 + 1)
        for (st in stations) {
            catalogIds.add(st.stationNo)
            val existing = youBikeMap[st.stationNo]
            if (existing != null && existing.updatedAt.isNotBlank() &&
                (st.updatedAt.isBlank() || existing.updatedAt >= st.updatedAt)
            ) {
                youBikeMap[st.stationNo] = st.copy(
                    status = existing.status,
                    availableBikes = existing.availableBikes,
                    ordinaryBikes = existing.ordinaryBikes,
                    electricBikes = existing.electricBikes,
                    emptySpaces = existing.emptySpaces,
                    forbiddenSpaces = existing.forbiddenSpaces,
                    updatedAt = existing.updatedAt,
                )
            } else {
                youBikeMap[st.stationNo] = st
            }
        }
        val iter = youBikeMap.keys.iterator()
        while (iter.hasNext()) {
            if (!catalogIds.contains(iter.next())) {
                iter.remove()
            }
        }
        return emitState(
            busesChanged = false,
            routeActiveCountsChanged = false,
            youBikeChanged = true,
            estimatesChanged = false,
        )
    }

    /**
     * Seeds a single bus immediately (e.g., when selecting a remote license plate from search)
     * so it renders on the map at 0ms while the WebSocket pinned-bus subscription completes.
     */
    fun seedBus(
        bus: BusInfo,
        nowMs: Long = System.currentTimeMillis(),
    ): AppliedLiveState {
        busesMap[bus.busId] = bus
        busLastTouchedMs[bus.busId] = nowMs
        return emitState(
            busesChanged = true,
            routeActiveCountsChanged = false,
            youBikeChanged = false,
            estimatesChanged = false,
        )
    }

    fun apply(
        message: ServerMessage,
        routesById: Map<Int, BusRouteMeta>,
        routesByPathAttr: Map<Int, BusRouteMeta>,
        retainCache: Boolean = true,
        nowMs: Long = System.currentTimeMillis(),
    ): AppliedLiveState? {
        val snap = message.snapshot
        if (snap != null) {
            if (!retainCache) {
                busesMap.clear()
                busLastTouchedMs.clear()
                youBikeMap.clear()
            }
            for (rec in snap.buses) {
                busesMap[rec.bus_id] = ProtoMappers.toBusInfo(rec, routesById, routesByPathAttr)
                busLastTouchedMs[rec.bus_id] = nowMs
            }
            if (retainCache) {
                pruneStaleBuses(nowMs)
            }

            var hasUnknownYb = false
            for (rec in snap.youbike_stations) {
                youBikeMap[rec.station_no] = ProtoMappers.toYouBikeStation(rec)
            }
            for (avail in snap.youbike_availability) {
                val existing = youBikeMap[avail.station_no]
                if (existing != null) {
                    youBikeMap[avail.station_no] = ProtoMappers.applyYouBikeAvailability(existing, avail)
                } else {
                    hasUnknownYb = true
                }
            }

            estimatesMap.clear()
            for (rec in snap.estimates) {
                estimatesMap[rec.stop_id] = ProtoMappers.toStopEtaInfo(rec)
            }

            val countsChanged = snap.route_active_counts.isNotEmpty()
            if (countsChanged) {
                routeActiveCountsMap.clear()
                for (rec in snap.route_active_counts) {
                    if (rec.main_route_id > 0 && (rec.go_count > 0 || rec.back_count > 0 || rec.other_count > 0)) {
                        routeActiveCountsMap[rec.main_route_id] = ProtoMappers.toRouteActiveCountInfo(rec)
                    }
                }
            }

            lastRevision = snap.revision
            if (snap.bus_update_time.isNotBlank()) lastBusUpdateTime = snap.bus_update_time
            if (snap.total_active_buses > 0) lastTotalActiveBuses = snap.total_active_buses

            return emitState(
                busesChanged = true,
                routeActiveCountsChanged = countsChanged,
                youBikeChanged = snap.youbike_stations.isNotEmpty() || snap.youbike_availability.isNotEmpty() || !retainCache,
                estimatesChanged = true,
                hasUnknownYouBikeStation = hasUnknownYb,
            )
        }

        val delta = message.delta ?: return null
        var busesChanged = delta.bus_upserts.isNotEmpty() || delta.bus_removals.isNotEmpty()
        for (removedId in delta.bus_removals) {
            busesMap.remove(removedId)
            busLastTouchedMs.remove(removedId)
        }
        for (rec in delta.bus_upserts) {
            busesMap[rec.bus_id] = ProtoMappers.toBusInfo(rec, routesById, routesByPathAttr)
            busLastTouchedMs[rec.bus_id] = nowMs
        }
        if (retainCache && delta.bus_upserts.isNotEmpty()) {
            if (pruneStaleBuses(nowMs)) {
                busesChanged = true
            }
        }

        var ybChanged = delta.youbike_upserts.isNotEmpty() || delta.youbike_removals.isNotEmpty()
        var hasUnknownYb = false
        for (removedNo in delta.youbike_removals) {
            if (youBikeMap.remove(removedNo) != null) {
                ybChanged = true
            }
        }
        for (rec in delta.youbike_upserts) {
            youBikeMap[rec.station_no] = ProtoMappers.toYouBikeStation(rec)
        }
        for (avail in delta.youbike_availability_upserts) {
            val existing = youBikeMap[avail.station_no]
            if (existing != null) {
                val updated = ProtoMappers.applyYouBikeAvailability(existing, avail)
                if (updated != existing) {
                    youBikeMap[avail.station_no] = updated
                    ybChanged = true
                }
            } else {
                hasUnknownYb = true
            }
        }

        val estChanged = delta.estimate_upserts.isNotEmpty() || delta.estimate_removals.isNotEmpty()
        for (removedStopId in delta.estimate_removals) {
            estimatesMap.remove(removedStopId)
        }
        for (rec in delta.estimate_upserts) {
            estimatesMap[rec.stop_id] = ProtoMappers.toStopEtaInfo(rec)
        }

        val countsChanged = delta.route_active_counts.isNotEmpty()
        for (rec in delta.route_active_counts) {
            if (rec.main_route_id <= 0) continue
            if (rec.go_count == 0 && rec.back_count == 0 && rec.other_count == 0) {
                routeActiveCountsMap.remove(rec.main_route_id)
            } else {
                routeActiveCountsMap[rec.main_route_id] = ProtoMappers.toRouteActiveCountInfo(rec)
            }
        }

        lastRevision = delta.revision
        if (delta.bus_update_time.isNotBlank()) lastBusUpdateTime = delta.bus_update_time
        if (delta.total_active_buses > 0) lastTotalActiveBuses = delta.total_active_buses

        return emitState(
            busesChanged = busesChanged,
            routeActiveCountsChanged = countsChanged,
            youBikeChanged = ybChanged,
            estimatesChanged = estChanged,
            hasUnknownYouBikeStation = hasUnknownYb,
        )
    }

    /**
     * Re-enriches already cached buses with static route metadata once [StaticBundle] finishes loading.
     */
    fun enrichBusesWithStaticRoutes(
        routesById: Map<Int, BusRouteMeta>,
        routesByPathAttr: Map<Int, BusRouteMeta>,
    ): AppliedLiveState? {
        if (busesMap.isEmpty() || routesById.isEmpty()) return null
        var anyChanged = false
        for ((id, bus) in busesMap.entries) {
            val meta = bus.mainRouteId?.let { routesById[it] }
                ?: bus.pathAttributeId?.let { routesByPathAttr[it] ?: routesById[it] }
            if (meta != null && (bus.departureZh.isBlank() || bus.routeName != meta.nameZh)) {
                busesMap[id] = bus.copy(
                    mainRouteId = meta.id,
                    routeName = meta.nameZh.ifBlank { bus.routeName },
                    subRouteName = meta.pathAttributeName,
                    departureZh = meta.departureZh,
                    destinationZh = meta.destinationZh,
                    providerName = meta.providerName,
                )
                anyChanged = true
            }
        }
        if (!anyChanged) return null
        return emitState(
            busesChanged = true,
            routeActiveCountsChanged = false,
            youBikeChanged = false,
            estimatesChanged = false,
        )
    }

    fun clear() {
        busesMap.clear()
        busLastTouchedMs.clear()
        routeActiveCountsMap.clear()
        youBikeMap.clear()
        estimatesMap.clear()
        lastRevision = 0L
    }

    private fun pruneStaleBuses(nowMs: Long): Boolean {
        if (busesMap.isEmpty()) return false
        var pruned = false
        val iter = busLastTouchedMs.entries.iterator()
        while (iter.hasNext()) {
            val (id, touchedMs) = iter.next()
            if (nowMs - touchedMs > STALE_BUS_TTL_MS) {
                iter.remove()
                busesMap.remove(id)
                pruned = true
            }
        }
        return pruned
    }

    private fun emitState(
        busesChanged: Boolean,
        routeActiveCountsChanged: Boolean,
        youBikeChanged: Boolean,
        estimatesChanged: Boolean,
        hasUnknownYouBikeStation: Boolean = false,
    ): AppliedLiveState {
        return AppliedLiveState(
            revision = lastRevision,
            busUpdateTime = lastBusUpdateTime,
            totalActiveBuses = lastTotalActiveBuses,
            buses = ArrayList(busesMap.values),
            busesById = HashMap(busesMap),
            routeActiveCounts = HashMap(routeActiveCountsMap),
            youBikeStations = ArrayList(youBikeMap.values),
            youBikeByNo = HashMap(youBikeMap),
            estimatesByStopId = HashMap(estimatesMap),
            busesChanged = busesChanged,
            routeActiveCountsChanged = routeActiveCountsChanged,
            youBikeChanged = youBikeChanged,
            estimatesChanged = estimatesChanged,
            hasUnknownYouBikeStation = hasUnknownYouBikeStation,
        )
    }

    companion object {
        // Buses left outside the user's viewport without refresh for > 3 minutes are lazily pruned
        // only while online (never pruned when offline).
        const val STALE_BUS_TTL_MS = 180_000L
    }
}

/**
 * Computes a ~3.0x prefetch bounding box (+100% per side, capped to server span limits)
 * and triggers early prefetch updates with a 35% inner edge hysteresis margin so panning
 * stays completely free of pop-in lag.
 */
object ViewportFilterHelper {

    const val BUS_ZOOM_THRESHOLD = 10.5
    const val YOUBIKE_ZOOM_THRESHOLD = 12.5
    private const val DEFAULT_INITIAL_LAT = 25.0462
    private const val DEFAULT_INITIAL_LON = 121.5175
    private const val DEFAULT_INITIAL_HALF_SPAN = 0.045
    private const val MAX_PADDED_LAT_SPAN = 0.90
    private const val MAX_PADDED_LON_SPAN = 1.15

    fun computePaddedBBox(viewport: CameraViewport): BBox {
        // Fallback when MapLibre hasn't emitted its first real viewport yet
        val rawLatSpan = viewport.maxLat - viewport.minLat
        val rawLonSpan = viewport.maxLon - viewport.minLon
        if (rawLatSpan > 0.9 || rawLonSpan > 1.15) {
            return BBox(
                min_lat_e6 = CoordPacker.toE6(DEFAULT_INITIAL_LAT - DEFAULT_INITIAL_HALF_SPAN),
                min_lon_e6 = CoordPacker.toE6(DEFAULT_INITIAL_LON - DEFAULT_INITIAL_HALF_SPAN),
                max_lat_e6 = CoordPacker.toE6(DEFAULT_INITIAL_LAT + DEFAULT_INITIAL_HALF_SPAN),
                max_lon_e6 = CoordPacker.toE6(DEFAULT_INITIAL_LON + DEFAULT_INITIAL_HALF_SPAN),
            )
        }
        // 3.0x viewport = +100% padding on each side, clamped to server span limits
        val maxAllowedPadLat = ((MAX_PADDED_LAT_SPAN - rawLatSpan) * 0.5).coerceAtLeast(0.0)
        val maxAllowedPadLon = ((MAX_PADDED_LON_SPAN - rawLonSpan) * 0.5).coerceAtLeast(0.0)
        val padLat = (rawLatSpan.coerceAtLeast(0.002) * 1.0).coerceAtMost(maxAllowedPadLat)
        val padLon = (rawLonSpan.coerceAtLeast(0.002) * 1.0).coerceAtMost(maxAllowedPadLon)
        return BBox(
            min_lat_e6 = CoordPacker.toE6(viewport.minLat - padLat),
            min_lon_e6 = CoordPacker.toE6(viewport.minLon - padLon),
            max_lat_e6 = CoordPacker.toE6(viewport.maxLat + padLat),
            max_lon_e6 = CoordPacker.toE6(viewport.maxLon + padLon),
        )
    }

    fun needsFilterUpdateForViewport(
        viewport: CameraViewport,
        lastSentPaddedBBox: BBox?,
        lastSentZoom: Double?,
    ): Boolean {
        if (lastSentPaddedBBox == null || lastSentZoom == null) return true
        val rawLatSpan = viewport.maxLat - viewport.minLat
        val rawLonSpan = viewport.maxLon - viewport.minLon
        if (rawLatSpan > 0.9 || rawLonSpan > 1.15) return false

        // Crossed zoom thresholds or zoomed significantly
        if ((viewport.zoom >= BUS_ZOOM_THRESHOLD) != (lastSentZoom >= BUS_ZOOM_THRESHOLD)) return true
        if ((viewport.zoom >= YOUBIKE_ZOOM_THRESHOLD) != (lastSentZoom >= YOUBIKE_ZOOM_THRESHOLD)) return true
        if (abs(viewport.zoom - lastSentZoom) >= 0.85) return true

        // Early prefetch trigger: fire before the visible viewport reaches the edge of the
        // 3.0x padded bbox (keeping ~35% of screen span ahead as safety buffer).
        val visibleMinLatE6 = CoordPacker.toE6(viewport.minLat)
        val visibleMaxLatE6 = CoordPacker.toE6(viewport.maxLat)
        val visibleMinLonE6 = CoordPacker.toE6(viewport.minLon)
        val visibleMaxLonE6 = CoordPacker.toE6(viewport.maxLon)

        val paddedLatSpanE6 = (lastSentPaddedBBox.max_lat_e6 - lastSentPaddedBBox.min_lat_e6).coerceAtLeast(1)
        val paddedLonSpanE6 = (lastSentPaddedBBox.max_lon_e6 - lastSentPaddedBBox.min_lon_e6).coerceAtLeast(1)
        val visibleLatSpanE6 = (visibleMaxLatE6 - visibleMinLatE6).coerceAtLeast(1)
        val visibleLonSpanE6 = (visibleMaxLonE6 - visibleMinLonE6).coerceAtLeast(1)

        val hysteresisLatE6 = minOf(
            (visibleLatSpanE6 * 0.35).toInt(),
            ((paddedLatSpanE6 - visibleLatSpanE6) / 3).coerceAtLeast(0),
        )
        val hysteresisLonE6 = minOf(
            (visibleLonSpanE6 * 0.35).toInt(),
            ((paddedLonSpanE6 - visibleLonSpanE6) / 3).coerceAtLeast(0),
        )

        return (visibleMinLatE6 - hysteresisLatE6) < lastSentPaddedBBox.min_lat_e6 ||
            (visibleMaxLatE6 + hysteresisLatE6) > lastSentPaddedBBox.max_lat_e6 ||
            (visibleMinLonE6 - hysteresisLonE6) < lastSentPaddedBBox.min_lon_e6 ||
            (visibleMaxLonE6 + hysteresisLonE6) > lastSentPaddedBBox.max_lon_e6
    }
}
