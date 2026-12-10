package com.example.taipeibus.data

import com.example.taipeibus.map.CameraViewport
import com.example.taipeibus.proto.v1.BBox
import com.example.taipeibus.proto.v1.BusRecord
import com.example.taipeibus.proto.v1.EstimateRecord
import com.example.taipeibus.proto.v1.ServerMessage
import com.example.taipeibus.proto.v1.YouBikeRecord
import com.example.taipeibus.shared.CoordPacker
import com.example.taipeibus.shared.TaipeiTimeUtils
import kotlin.math.abs

/**
 * Immutable snapshot emitted after applying a [ServerMessage] (snapshot or delta).
 */
data class AppliedLiveState(
    val revision: Long,
    val busUpdateTime: String,
    val totalActiveBuses: Int,
    val buses: List<BusInfo>,
    val busesById: Map<String, BusInfo>,
    val youBikeStations: List<YouBikeStation>,
    val youBikeByNo: Map<String, YouBikeStation>,
    val estimatesByStopId: Map<Int, StopEtaInfo>,
    val busesChanged: Boolean,
    val youBikeChanged: Boolean,
    val estimatesChanged: Boolean,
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

    fun toStopEtaInfo(record: EstimateRecord): StopEtaInfo {
        return StopEtaInfo(
            stopId = record.stop_id,
            estimateSeconds = record.estimate_seconds,
            goBack = record.go_back.toString(),
        )
    }
}

/**
 * Pure in-memory accumulator that applies incoming Protobuf [ServerMessage] snapshots and deltas
 * into immutable domain collections.
 */
class LiveStreamAccumulator {

    private val busesMap = LinkedHashMap<String, BusInfo>(256)
    private val youBikeMap = LinkedHashMap<String, YouBikeStation>(256)
    private val estimatesMap = LinkedHashMap<Int, StopEtaInfo>(64)

    var lastRevision: Long = 0L
        private set
    private var lastBusUpdateTime: String = ""
    private var lastTotalActiveBuses: Int = 0

    fun apply(
        message: ServerMessage,
        routesById: Map<Int, BusRouteMeta>,
        routesByPathAttr: Map<Int, BusRouteMeta>,
    ): AppliedLiveState? {
        val snap = message.snapshot
        if (snap != null) {
            busesMap.clear()
            for (rec in snap.buses) {
                busesMap[rec.bus_id] = ProtoMappers.toBusInfo(rec, routesById, routesByPathAttr)
            }
            youBikeMap.clear()
            for (rec in snap.youbike_stations) {
                youBikeMap[rec.station_no] = ProtoMappers.toYouBikeStation(rec)
            }
            estimatesMap.clear()
            for (rec in snap.estimates) {
                estimatesMap[rec.stop_id] = ProtoMappers.toStopEtaInfo(rec)
            }
            lastRevision = snap.revision
            if (snap.bus_update_time.isNotBlank()) lastBusUpdateTime = snap.bus_update_time
            lastTotalActiveBuses = snap.total_active_buses

            return emitState(
                busesChanged = true,
                youBikeChanged = true,
                estimatesChanged = true,
            )
        }

        val delta = message.delta ?: return null
        val busesChanged = delta.bus_upserts.isNotEmpty() || delta.bus_removals.isNotEmpty()
        for (removedId in delta.bus_removals) {
            busesMap.remove(removedId)
        }
        for (rec in delta.bus_upserts) {
            busesMap[rec.bus_id] = ProtoMappers.toBusInfo(rec, routesById, routesByPathAttr)
        }

        val ybChanged = delta.youbike_upserts.isNotEmpty() || delta.youbike_removals.isNotEmpty()
        for (removedNo in delta.youbike_removals) {
            youBikeMap.remove(removedNo)
        }
        for (rec in delta.youbike_upserts) {
            youBikeMap[rec.station_no] = ProtoMappers.toYouBikeStation(rec)
        }

        val estChanged = delta.estimate_upserts.isNotEmpty() || delta.estimate_removals.isNotEmpty()
        for (removedStopId in delta.estimate_removals) {
            estimatesMap.remove(removedStopId)
        }
        for (rec in delta.estimate_upserts) {
            estimatesMap[rec.stop_id] = ProtoMappers.toStopEtaInfo(rec)
        }

        lastRevision = delta.revision
        if (delta.bus_update_time.isNotBlank()) lastBusUpdateTime = delta.bus_update_time
        if (delta.total_active_buses > 0) lastTotalActiveBuses = delta.total_active_buses

        return emitState(
            busesChanged = busesChanged,
            youBikeChanged = ybChanged,
            estimatesChanged = estChanged,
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
        return emitState(busesChanged = true, youBikeChanged = false, estimatesChanged = false)
    }

    fun clear() {
        busesMap.clear()
        youBikeMap.clear()
        estimatesMap.clear()
        lastRevision = 0L
    }

    private fun emitState(
        busesChanged: Boolean,
        youBikeChanged: Boolean,
        estimatesChanged: Boolean,
    ): AppliedLiveState {
        return AppliedLiveState(
            revision = lastRevision,
            busUpdateTime = lastBusUpdateTime,
            totalActiveBuses = lastTotalActiveBuses,
            buses = ArrayList(busesMap.values),
            busesById = HashMap(busesMap),
            youBikeStations = ArrayList(youBikeMap.values),
            youBikeByNo = HashMap(youBikeMap),
            estimatesByStopId = HashMap(estimatesMap),
            busesChanged = busesChanged,
            youBikeChanged = youBikeChanged,
            estimatesChanged = estimatesChanged,
        )
    }
}

/**
 * Computes a ~1.5x padded bounding box from the current [CameraViewport] and decides
 * when a camera pan/zoom requires sending an updated `SubscribeFilter` to the backend.
 */
object ViewportFilterHelper {

    private const val BUS_ZOOM_THRESHOLD = 12.0
    private const val YOUBIKE_ZOOM_THRESHOLD = 12.5
    private const val DEFAULT_INITIAL_LAT = 25.0462
    private const val DEFAULT_INITIAL_LON = 121.5175
    private const val DEFAULT_INITIAL_HALF_SPAN = 0.03

    fun computePaddedBBox(viewport: CameraViewport): BBox {
        // Fallback when MapLibre hasn't emitted its first real viewport yet
        val rawLatSpan = viewport.maxLat - viewport.minLat
        val rawLonSpan = viewport.maxLon - viewport.minLon
        if (rawLatSpan > 0.7 || rawLonSpan > 0.9) {
            return BBox(
                min_lat_e6 = CoordPacker.toE6(DEFAULT_INITIAL_LAT - DEFAULT_INITIAL_HALF_SPAN),
                min_lon_e6 = CoordPacker.toE6(DEFAULT_INITIAL_LON - DEFAULT_INITIAL_HALF_SPAN),
                max_lat_e6 = CoordPacker.toE6(DEFAULT_INITIAL_LAT + DEFAULT_INITIAL_HALF_SPAN),
                max_lon_e6 = CoordPacker.toE6(DEFAULT_INITIAL_LON + DEFAULT_INITIAL_HALF_SPAN),
            )
        }
        // 1.5x viewport = +25% padding on each side
        val padLat = rawLatSpan.coerceAtLeast(0.002) * 0.25
        val padLon = rawLonSpan.coerceAtLeast(0.002) * 0.25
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
        if (rawLatSpan > 0.7 || rawLonSpan > 0.9) return false

        // Crossed zoom thresholds or zoomed significantly
        if ((viewport.zoom >= BUS_ZOOM_THRESHOLD) != (lastSentZoom >= BUS_ZOOM_THRESHOLD)) return true
        if ((viewport.zoom >= YOUBIKE_ZOOM_THRESHOLD) != (lastSentZoom >= YOUBIKE_ZOOM_THRESHOLD)) return true
        if (abs(viewport.zoom - lastSentZoom) >= 1.0) return true

        // Visible viewport moved outside previously sent 1.5x padded bbox
        val minLatE6 = CoordPacker.toE6(viewport.minLat)
        val maxLatE6 = CoordPacker.toE6(viewport.maxLat)
        val minLonE6 = CoordPacker.toE6(viewport.minLon)
        val maxLonE6 = CoordPacker.toE6(viewport.maxLon)

        return minLatE6 < lastSentPaddedBBox.min_lat_e6 ||
            maxLatE6 > lastSentPaddedBBox.max_lat_e6 ||
            minLonE6 < lastSentPaddedBBox.min_lon_e6 ||
            maxLonE6 > lastSentPaddedBBox.max_lon_e6
    }
}
