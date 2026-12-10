package com.example.taipeibus.backend.upstream

import com.example.taipeibus.proto.v1.BusRecord
import com.example.taipeibus.proto.v1.EstimateRecord
import com.example.taipeibus.proto.v1.RouteMetaRecord
import com.example.taipeibus.proto.v1.YouBikeRecord

data class RawBusStop(
    val id: Int,
    val routeId: Int,
    val nameZh: String,
    val nameEn: String,
    val seqNo: Int,
    val goBack: Int,
    val longitude: Double,
    val latitude: Double,
    val address: String,
)

data class RawBusShape(
    val routeId: Int,
    val subRouteId: Int,
    val goBack: Int,
    val wkt: String,
)

data class RouteCatalogData(
    val byId: Map<Int, RouteMetaRecord>,
    val pathAttrToMainId: Map<Int, Int>,
)

data class LiveBusBatch(
    val updateTime: String,
    val buses: Map<String, BusRecord>,
)

interface BusUpstreamSource {
    suspend fun fetchRoutes(): RouteCatalogData
    suspend fun fetchStops(): Map<Int, List<RawBusStop>>
    suspend fun fetchShapes(): List<RawBusShape>
    /** Returns null when upstream responds 304 Not Modified. */
    suspend fun fetchLiveBuses(routeCatalog: RouteCatalogData): LiveBusBatch?
    /** Returns null when upstream responds 304 Not Modified. */
    suspend fun fetchEstimates(): Map<Int, List<EstimateRecord>>?
}

interface YouBikeUpstreamSource {
    /** Returns null when upstream responds 304 Not Modified. */
    suspend fun fetchStations(): Map<String, YouBikeRecord>?
}
