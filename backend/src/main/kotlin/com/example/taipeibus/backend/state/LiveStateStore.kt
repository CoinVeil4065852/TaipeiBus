package com.example.taipeibus.backend.state

import com.example.taipeibus.proto.v1.BusRecord
import com.example.taipeibus.proto.v1.EstimateRecord
import com.example.taipeibus.proto.v1.RouteActiveCount
import com.example.taipeibus.proto.v1.YouBikeRecord
import com.example.taipeibus.proto.v1.YouBikeStaticCatalog
import com.example.taipeibus.proto.v1.YouBikeStaticRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.security.MessageDigest

data class LiveStateSnapshot(
    val revision: Long = 0L,
    val serverTimeMs: Long = 0L,
    val busUpdateTime: String = "",
    val buses: Map<String, BusRecord> = emptyMap(),
    val routeActiveCounts: Map<Int, RouteActiveCount> = emptyMap(),
    val youBikeStations: Map<String, YouBikeRecord> = emptyMap(),
    val estimatesByStopId: Map<Int, List<EstimateRecord>> = emptyMap(),
    val lastBusPollMs: Long = 0L,
    val lastEtaPollMs: Long = 0L,
    val lastYouBikePollMs: Long = 0L,
)

class LiveStateStore(
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val _snapshotFlow = MutableStateFlow(LiveStateSnapshot())
    val snapshotFlow: StateFlow<LiveStateSnapshot> = _snapshotFlow.asStateFlow()

    val current: LiveStateSnapshot
        get() = _snapshotFlow.value

    private val youBikeCatalogLock = Any()

    @Volatile
    private var cachedYouBikeStaticCatalog: CachedBinaryPayload? = null
    private var lastYouBikeStaticSignature: Map<String, StaticStationKey> = emptyMap()

    private data class StaticStationKey(
        val areaCodeNum: Int,
        val nameTw: String,
        val districtTw: String,
        val addressTw: String,
        val totalSpaces: Int,
        val latE6: Int,
        val lonE6: Int,
    )

    private class MutableRouteCount(
        var go: Int = 0,
        var back: Int = 0,
        var other: Int = 0,
    )

    fun youBikeStaticCatalogPayload(): CachedBinaryPayload? = cachedYouBikeStaticCatalog

    fun updateBuses(
        updateTime: String,
        buses: Map<String, BusRecord>,
    ): LiveStateSnapshot {
        val now = clock()
        val routeCounts = computeRouteActiveCounts(buses)
        lateinit var updated: LiveStateSnapshot
        _snapshotFlow.update { prev ->
            prev.copy(
                revision = prev.revision + 1L,
                serverTimeMs = now,
                busUpdateTime = updateTime.ifBlank { prev.busUpdateTime },
                buses = buses,
                routeActiveCounts = routeCounts,
                lastBusPollMs = now,
            ).also { updated = it }
        }
        return updated
    }

    fun updateYouBike(
        stations: Map<String, YouBikeRecord>,
    ): LiveStateSnapshot {
        val now = clock()
        rebuildYouBikeStaticCatalogIfChanged(stations, now)
        lateinit var updated: LiveStateSnapshot
        _snapshotFlow.update { prev ->
            prev.copy(
                revision = prev.revision + 1L,
                serverTimeMs = now,
                youBikeStations = stations,
                lastYouBikePollMs = now,
            ).also { updated = it }
        }
        return updated
    }

    fun updateEstimates(
        estimatesByStopId: Map<Int, List<EstimateRecord>>,
    ): LiveStateSnapshot {
        val now = clock()
        lateinit var updated: LiveStateSnapshot
        _snapshotFlow.update { prev ->
            prev.copy(
                revision = prev.revision + 1L,
                serverTimeMs = now,
                estimatesByStopId = estimatesByStopId,
                lastEtaPollMs = now,
            ).also { updated = it }
        }
        return updated
    }

    /**
     * Searches all live buses city-wide by normalized license plate (stripping hyphens/spaces/dashes)
     * and optionally by matching route IDs (e.g. when the user searches a route number on the Plates tab).
     * A blank query returns the freshest active buses city-wide.
     */
    fun searchBusesByPlate(
        query: String,
        limit: Int = 60,
        matchingRouteIds: Set<Int> = emptySet(),
    ): List<BusRecord> {
        val snap = _snapshotFlow.value
        if (snap.buses.isEmpty()) return emptyList()

        val normQ = normalizePlate(query)
        if (normQ.isEmpty()) {
            return snap.buses.values
                .sortedWith(
                    compareByDescending<BusRecord> { it.data_time_epoch_ms }
                        .thenBy { it.bus_id },
                )
                .take(limit)
        }

        val scored = ArrayList<Pair<BusRecord, Int>>(64)
        for (bus in snap.buses.values) {
            val normPlate = normalizePlate(bus.bus_id)
            val score = when {
                normPlate == normQ -> 1000
                normPlate.startsWith(normQ) -> 880
                normPlate.contains(normQ) -> 740
                matchingRouteIds.isNotEmpty() &&
                    (matchingRouteIds.contains(bus.main_route_id) ||
                        matchingRouteIds.contains(bus.path_attribute_id)) -> 520
                else -> 0
            }
            if (score > 0) {
                scored.add(bus to score)
            }
        }
        scored.sortWith(
            compareByDescending<Pair<BusRecord, Int>> { it.second }
                .thenBy { it.first.bus_id.length }
                .thenBy { it.first.bus_id },
        )
        return scored.take(limit).map { it.first }
    }

    private fun computeRouteActiveCounts(
        buses: Map<String, BusRecord>,
    ): Map<Int, RouteActiveCount> {
        if (buses.isEmpty()) return emptyMap()
        val acc = HashMap<Int, MutableRouteCount>(1024)
        for (bus in buses.values) {
            val routeId = bus.main_route_id
            if (routeId <= 0) continue
            val counts = acc.getOrPut(routeId) { MutableRouteCount() }
            when (bus.go_back) {
                0 -> counts.go++
                1 -> counts.back++
                else -> counts.other++
            }
        }
        val out = HashMap<Int, RouteActiveCount>(acc.size * 4 / 3 + 1)
        for ((routeId, c) in acc) {
            out[routeId] = RouteActiveCount(
                main_route_id = routeId,
                go_count = c.go,
                back_count = c.back,
                other_count = c.other,
            )
        }
        return out
    }

    private fun rebuildYouBikeStaticCatalogIfChanged(
        stations: Map<String, YouBikeRecord>,
        nowMs: Long,
    ) {
        if (stations.isEmpty()) return
        synchronized(youBikeCatalogLock) {
            var changed = cachedYouBikeStaticCatalog == null ||
                stations.size != lastYouBikeStaticSignature.size
            val nextSignature = HashMap<String, StaticStationKey>(stations.size * 4 / 3 + 1)
            for ((stationNo, st) in stations) {
                val key = StaticStationKey(
                    areaCodeNum = st.area_code_num,
                    nameTw = st.name_tw,
                    districtTw = st.district_tw,
                    addressTw = st.address_tw,
                    totalSpaces = st.total_spaces,
                    latE6 = st.lat_e6,
                    lonE6 = st.lon_e6,
                )
                nextSignature[stationNo] = key
                if (!changed && lastYouBikeStaticSignature[stationNo] != key) {
                    changed = true
                }
            }
            if (!changed) return

            val districtIndex = LinkedHashMap<String, Int>(64)
            val districts = ArrayList<String>(64)
            districtIndex[""] = 0
            districts.add("")

            val sortedStations = stations.values.sortedBy { it.station_no }
            val staticRecords = ArrayList<YouBikeStaticRecord>(sortedStations.size)
            for (st in sortedStations) {
                val distIdx = districtIndex.getOrPut(st.district_tw) {
                    val idx = districts.size
                    districts.add(st.district_tw)
                    idx
                }
                staticRecords.add(
                    YouBikeStaticRecord(
                        station_no = st.station_no,
                        area_code_num = st.area_code_num,
                        name_tw = st.name_tw,
                        district_idx = distIdx,
                        address_tw = st.address_tw,
                        total_spaces = st.total_spaces,
                        lat_e6 = st.lat_e6,
                        lon_e6 = st.lon_e6,
                    ),
                )
            }

            // Encode with generated_at_ms = 0 for deterministic content hashing, then embed real timestamp
            val canonicalForHash = YouBikeStaticCatalog(
                generated_at_ms = 0L,
                districts = districts,
                stations = staticRecords,
            )
            val etag = computeEtag(YouBikeStaticCatalog.ADAPTER.encode(canonicalForHash))
            val catalog = canonicalForHash.copy(generated_at_ms = nowMs)
            val bytes = YouBikeStaticCatalog.ADAPTER.encode(catalog)

            lastYouBikeStaticSignature = nextSignature
            cachedYouBikeStaticCatalog = CachedBinaryPayload(
                bytes = bytes,
                etag = etag,
                generatedAtMs = nowMs,
            )
        }
    }

    private fun computeEtag(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(34)
        sb.append('"')
        for (i in 0 until 16) {
            val b = digest[i].toInt() and 0xFF
            sb.append(HEX_CHARS[b ushr 4])
            sb.append(HEX_CHARS[b and 0x0F])
        }
        sb.append('"')
        return sb.toString()
    }

    private fun normalizePlate(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            if (ch == '-' || ch == '_' || ch == '－' || ch == '–' || ch == '—' ||
                ch == '―' || ch == '‐' || ch == '‑' || ch == '−' || ch.isWhitespace()
            ) {
                continue
            }
            sb.append(if (ch in 'a'..'z') (ch - 32) else ch)
        }
        return sb.toString()
    }

    companion object {
        private val HEX_CHARS = "0123456789abcdef".toCharArray()
    }
}
