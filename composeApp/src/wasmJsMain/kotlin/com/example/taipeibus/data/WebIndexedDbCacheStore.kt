@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.example.taipeibus.data

import com.example.taipeibus.platform.CachedBlobRecord
import com.example.taipeibus.platform.CachedLiveMetadata
import com.example.taipeibus.platform.JsBlobRecord
import com.example.taipeibus.platform.JsRouteShapeRecord
import com.example.taipeibus.platform.PlatformLocalCacheStore
import com.example.taipeibus.platform.WebIoBridge
import com.example.taipeibus.platform.toByteArray
import com.example.taipeibus.platform.toUint8Array
import com.example.taipeibus.proto.v1.YouBikeStaticCatalog
import com.example.taipeibus.shared.CoordPacker
import kotlinx.browser.window
import kotlinx.coroutines.await
import kotlin.js.JsArray
import kotlin.js.get

class WebIndexedDbCacheStore : PlatformLocalCacheStore {

    private val youBikeByNo = HashMap<String, YouBikeStation>(3072)
    private val cachedBusesById = HashMap<String, BusInfo>(3072)
    private val routeActiveCounts = HashMap<Int, RouteActiveCountInfo>(1024)

    override suspend fun getBlob(key: String): CachedBlobRecord? {
        val row = runCatching {
            WebIoBridge.idbGetBlob(key).await<JsBlobRecord?>()
        }.getOrNull() ?: return null
        return CachedBlobRecord(
            bytes = row.bytes.toByteArray(),
            etag = row.etag,
            updatedAtMs = row.updatedAtMs.toLong(),
        )
    }

    override suspend fun putBlob(
        key: String,
        bytes: ByteArray,
        etag: String,
        updatedAtMs: Long,
    ) {
        runCatching {
            WebIoBridge.idbPutBlob(
                key = key,
                bytes = bytes.toUint8Array(),
                etag = etag,
                updatedAtMs = updatedAtMs.toDouble(),
            ).await<kotlin.js.JsAny?>()
        }
    }

    override suspend fun touchBlobTimestamp(key: String, updatedAtMs: Long) {
        runCatching {
            WebIoBridge.idbTouchBlob(key, updatedAtMs.toDouble()).await<kotlin.js.JsAny?>()
        }
    }

    override suspend fun loadLiveMetadata(): CachedLiveMetadata {
        val busUpdateTime = runCatching {
            window.localStorage.getItem(KEY_LIVE_UPDATE_TIME)
        }.getOrNull().orEmpty()
        val totalActiveBuses = runCatching {
            window.localStorage.getItem(KEY_LIVE_TOTAL_BUSES)?.toIntOrNull()
        }.getOrNull() ?: 0
        return CachedLiveMetadata(
            busUpdateTime = busUpdateTime,
            totalActiveBuses = totalActiveBuses,
        )
    }

    override suspend fun saveLiveMetadata(busUpdateTime: String, totalActiveBuses: Int) {
        runCatching {
            window.localStorage.setItem(KEY_LIVE_UPDATE_TIME, busUpdateTime)
            window.localStorage.setItem(KEY_LIVE_TOTAL_BUSES, totalActiveBuses.toString())
        }
    }

    override suspend fun getRouteShape(routeId: Int): CachedBlobRecord? {
        val row = runCatching {
            WebIoBridge.idbGetRouteShape(routeId).await<JsRouteShapeRecord?>()
        }.getOrNull() ?: return null
        return CachedBlobRecord(
            bytes = row.bytes.toByteArray(),
            etag = row.etag,
            updatedAtMs = row.updatedAtMs.toLong(),
        )
    }

    override suspend fun getRouteShapesBatch(routeIds: Collection<Int>): Map<Int, CachedBlobRecord> {
        if (routeIds.isEmpty()) return emptyMap()
        val csv = routeIds.joinToString(",")
        val rows = runCatching {
            WebIoBridge.idbGetRouteShapesBatch(csv).await<JsArray<JsRouteShapeRecord>>()
        }.getOrNull() ?: return emptyMap()
        val out = HashMap<Int, CachedBlobRecord>(rows.length)
        for (i in 0 until rows.length) {
            val row = rows[i] ?: continue
            out[row.routeId] = CachedBlobRecord(
                bytes = row.bytes.toByteArray(),
                etag = row.etag,
                updatedAtMs = row.updatedAtMs.toLong(),
            )
        }
        return out
    }

    override suspend fun putRouteShape(
        routeId: Int,
        bytes: ByteArray,
        etag: String,
        updatedAtMs: Long,
    ) {
        runCatching {
            WebIoBridge.idbPutRouteShape(
                routeId = routeId,
                bytes = bytes.toUint8Array(),
                etag = etag,
                updatedAtMs = updatedAtMs.toDouble(),
            ).await<kotlin.js.JsAny?>()
        }
    }

    override suspend fun touchRouteShapeTimestamp(routeId: Int, updatedAtMs: Long) {
        runCatching {
            WebIoBridge.idbTouchRouteShape(routeId, updatedAtMs.toDouble()).await<kotlin.js.JsAny?>()
        }
    }

    override suspend fun putRouteShapesBatch(
        entries: List<Triple<Int, ByteArray, String>>,
        updatedAtMs: Long,
    ) {
        if (entries.isEmpty()) return
        runCatching {
            val builder = WebIoBridge.createRouteShapeBatchBuilder()
            for ((routeId, bytes, etag) in entries) {
                builder.add(routeId, bytes.toUint8Array(), etag)
            }
            builder.commit(updatedAtMs.toDouble()).await<kotlin.js.JsAny?>()
        }
    }

    override suspend fun loadAllYouBikeStations(): List<YouBikeStation> {
        return youBikeByNo.values.toList()
    }

    override suspend fun upsertYouBikeStaticCatalog(
        catalog: YouBikeStaticCatalog,
        nowMs: Long,
    ): List<YouBikeStation> {
        val districts = catalog.districts
        val existingSnapshot = HashMap(youBikeByNo)
        youBikeByNo.clear()
        val merged = ArrayList<YouBikeStation>(catalog.stations.size)
        for (rec in catalog.stations) {
            val districtTw = districts.getOrElse(rec.district_idx) { "" }
            val prev = existingSnapshot[rec.station_no]
            val station = YouBikeStation(
                stationNo = rec.station_no,
                areaCode = if (rec.area_code_num == 5) {
                    YouBikeStation.AREA_CODE_NEW_TAIPEI
                } else {
                    YouBikeStation.AREA_CODE_TAIPEI
                },
                nameTw = rec.name_tw,
                districtTw = districtTw,
                addressTw = rec.address_tw,
                status = prev?.status ?: 1,
                totalSpaces = rec.total_spaces,
                availableBikes = prev?.availableBikes ?: 0,
                ordinaryBikes = prev?.ordinaryBikes ?: 0,
                electricBikes = prev?.electricBikes ?: 0,
                emptySpaces = prev?.emptySpaces ?: rec.total_spaces,
                forbiddenSpaces = prev?.forbiddenSpaces ?: 0,
                latitude = CoordPacker.fromE6(rec.lat_e6),
                longitude = CoordPacker.fromE6(rec.lon_e6),
                updatedAt = prev?.updatedAt ?: "",
            )
            youBikeByNo[station.stationNo] = station
            merged.add(station)
        }
        return merged
    }

    override suspend fun upsertYouBikeStationsBatch(
        stations: Collection<YouBikeStation>,
        nowMs: Long,
    ) {
        for (st in stations) {
            youBikeByNo[st.stationNo] = st
        }
    }

    override suspend fun applyIncrementalYouBikeChanges(
        fullUpserts: Collection<YouBikeStation>,
        availabilityUpserts: Collection<YouBikeStation>,
        removedStationNos: Collection<String>,
        nowMs: Long,
    ) {
        for (no in removedStationNos) {
            youBikeByNo.remove(no)
        }
        for (st in fullUpserts) {
            youBikeByNo[st.stationNo] = st
        }
        for (avail in availabilityUpserts) {
            val prev = youBikeByNo[avail.stationNo]
            youBikeByNo[avail.stationNo] = if (prev != null) {
                prev.copy(
                    status = avail.status,
                    availableBikes = avail.availableBikes,
                    ordinaryBikes = avail.ordinaryBikes,
                    electricBikes = avail.electricBikes,
                    emptySpaces = avail.emptySpaces,
                    forbiddenSpaces = avail.forbiddenSpaces,
                    updatedAt = avail.updatedAt.ifBlank { prev.updatedAt },
                )
            } else {
                avail
            }
        }
    }

    override suspend fun loadCachedBuses(
        routesById: Map<Int, BusRouteMeta>,
        routesByPathAttr: Map<Int, BusRouteMeta>,
    ): List<BusInfo> {
        return cachedBusesById.values.toList()
    }

    override suspend fun replaceCachedBuses(buses: Collection<BusInfo>, nowMs: Long) {
        cachedBusesById.clear()
        for (bus in buses) {
            if (!bus.isInactiveRoutePlaceholder) {
                cachedBusesById[bus.busId] = bus
            }
        }
    }

    override suspend fun applyIncrementalBusChanges(
        upserts: Collection<BusInfo>,
        removedBusIds: Collection<String>,
        nowMs: Long,
    ) {
        for (id in removedBusIds) {
            cachedBusesById.remove(id)
        }
        for (bus in upserts) {
            if (!bus.isInactiveRoutePlaceholder) {
                cachedBusesById[bus.busId] = bus
            }
        }
    }

    override suspend fun loadRouteActiveCounts(): Map<Int, RouteActiveCountInfo> {
        return HashMap(routeActiveCounts)
    }

    override suspend fun replaceRouteActiveCounts(counts: Map<Int, RouteActiveCountInfo>) {
        routeActiveCounts.clear()
        routeActiveCounts.putAll(counts)
    }

    override suspend fun applyIncrementalRouteActiveCountChanges(
        upserts: Collection<RouteActiveCountInfo>,
        removedRouteIds: Collection<Int>,
    ) {
        for (id in removedRouteIds) {
            routeActiveCounts.remove(id)
        }
        for (info in upserts) {
            routeActiveCounts[info.mainRouteId] = info
        }
    }

    override fun close() {
        // IndexedDB connection and memory maps require no explicit teardown.
    }

    companion object {
        private const val KEY_LIVE_UPDATE_TIME = "taipeibus_live_meta_update_time"
        private const val KEY_LIVE_TOTAL_BUSES = "taipeibus_live_meta_total_buses"
    }
}
