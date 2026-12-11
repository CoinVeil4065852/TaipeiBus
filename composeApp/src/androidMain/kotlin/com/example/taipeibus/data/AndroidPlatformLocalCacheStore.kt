package com.example.taipeibus.data

import android.content.Context
import com.example.taipeibus.platform.CachedBlobRecord
import com.example.taipeibus.platform.CachedLiveMetadata
import com.example.taipeibus.platform.PlatformLocalCacheStore
import com.example.taipeibus.proto.v1.YouBikeStaticCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AndroidPlatformLocalCacheStore(
    context: Context,
) : PlatformLocalCacheStore {

    private val db = TaipeiBusLocalCacheDb(context.applicationContext)

    override suspend fun getBlob(key: String): CachedBlobRecord? = withContext(Dispatchers.IO) {
        db.getBlob(key)
    }

    override suspend fun putBlob(
        key: String,
        bytes: ByteArray,
        etag: String,
        updatedAtMs: Long,
    ) = withContext(Dispatchers.IO) {
        db.putBlob(key, bytes, etag, updatedAtMs)
    }

    override suspend fun touchBlobTimestamp(key: String, updatedAtMs: Long) =
        withContext(Dispatchers.IO) {
            db.touchBlobTimestamp(key, updatedAtMs)
        }

    override suspend fun loadLiveMetadata(): CachedLiveMetadata = withContext(Dispatchers.IO) {
        db.loadLiveMetadata()
    }

    override suspend fun saveLiveMetadata(busUpdateTime: String, totalActiveBuses: Int) =
        withContext(Dispatchers.IO) {
            db.saveLiveMetadata(busUpdateTime, totalActiveBuses)
        }

    override suspend fun getRouteShape(routeId: Int): CachedBlobRecord? =
        withContext(Dispatchers.IO) {
            db.getRouteShape(routeId)
        }

    override suspend fun getRouteShapesBatch(routeIds: Collection<Int>): Map<Int, CachedBlobRecord> =
        withContext(Dispatchers.IO) {
            db.getRouteShapesBatch(routeIds)
        }

    override suspend fun putRouteShape(
        routeId: Int,
        bytes: ByteArray,
        etag: String,
        updatedAtMs: Long,
    ) = withContext(Dispatchers.IO) {
        db.putRouteShape(routeId, bytes, etag, updatedAtMs)
    }

    override suspend fun touchRouteShapeTimestamp(routeId: Int, updatedAtMs: Long) =
        withContext(Dispatchers.IO) {
            db.touchRouteShapeTimestamp(routeId, updatedAtMs)
        }

    override suspend fun putRouteShapesBatch(
        entries: List<Triple<Int, ByteArray, String>>,
        updatedAtMs: Long,
    ) = withContext(Dispatchers.IO) {
        db.putRouteShapesBatch(entries, updatedAtMs)
    }

    override suspend fun loadAllYouBikeStations(): List<YouBikeStation> =
        withContext(Dispatchers.IO) {
            db.loadAllYouBikeStations()
        }

    override suspend fun upsertYouBikeStaticCatalog(
        catalog: YouBikeStaticCatalog,
        nowMs: Long,
    ): List<YouBikeStation> = withContext(Dispatchers.IO) {
        db.upsertYouBikeStaticCatalog(catalog, nowMs)
    }

    override suspend fun upsertYouBikeStationsBatch(
        stations: Collection<YouBikeStation>,
        nowMs: Long,
    ) = withContext(Dispatchers.IO) {
        db.upsertYouBikeStationsBatch(stations, nowMs)
    }

    override suspend fun applyIncrementalYouBikeChanges(
        fullUpserts: Collection<YouBikeStation>,
        availabilityUpserts: Collection<YouBikeStation>,
        removedStationNos: Collection<String>,
        nowMs: Long,
    ) = withContext(Dispatchers.IO) {
        db.applyIncrementalYouBikeChanges(
            fullUpserts = fullUpserts,
            availabilityUpserts = availabilityUpserts,
            removedStationNos = removedStationNos,
            nowMs = nowMs,
        )
    }

    override suspend fun loadCachedBuses(
        routesById: Map<Int, BusRouteMeta>,
        routesByPathAttr: Map<Int, BusRouteMeta>,
    ): List<BusInfo> = withContext(Dispatchers.IO) {
        db.loadCachedBuses(routesById, routesByPathAttr)
    }

    override suspend fun replaceCachedBuses(buses: Collection<BusInfo>, nowMs: Long) =
        withContext(Dispatchers.IO) {
            db.replaceCachedBuses(buses, nowMs)
        }

    override suspend fun applyIncrementalBusChanges(
        upserts: Collection<BusInfo>,
        removedBusIds: Collection<String>,
        nowMs: Long,
    ) = withContext(Dispatchers.IO) {
        db.applyIncrementalBusChanges(upserts, removedBusIds, nowMs)
    }

    override suspend fun loadRouteActiveCounts(): Map<Int, RouteActiveCountInfo> =
        withContext(Dispatchers.IO) {
            db.loadRouteActiveCounts()
        }

    override suspend fun replaceRouteActiveCounts(counts: Map<Int, RouteActiveCountInfo>) =
        withContext(Dispatchers.IO) {
            db.replaceRouteActiveCounts(counts)
        }

    override suspend fun applyIncrementalRouteActiveCountChanges(
        upserts: Collection<RouteActiveCountInfo>,
        removedRouteIds: Collection<Int>,
    ) = withContext(Dispatchers.IO) {
        db.applyIncrementalRouteActiveCountChanges(upserts, removedRouteIds)
    }

    override fun close() {
        db.close()
    }
}
