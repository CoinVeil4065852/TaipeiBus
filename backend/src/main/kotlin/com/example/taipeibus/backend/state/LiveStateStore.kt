package com.example.taipeibus.backend.state

import com.example.taipeibus.proto.v1.BusRecord
import com.example.taipeibus.proto.v1.EstimateRecord
import com.example.taipeibus.proto.v1.YouBikeRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class LiveStateSnapshot(
    val revision: Long = 0L,
    val serverTimeMs: Long = 0L,
    val busUpdateTime: String = "",
    val buses: Map<String, BusRecord> = emptyMap(),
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

    fun updateBuses(
        updateTime: String,
        buses: Map<String, BusRecord>,
    ): LiveStateSnapshot {
        val now = clock()
        lateinit var updated: LiveStateSnapshot
        _snapshotFlow.update { prev ->
            prev.copy(
                revision = prev.revision + 1L,
                serverTimeMs = now,
                busUpdateTime = updateTime.ifBlank { prev.busUpdateTime },
                buses = buses,
                lastBusPollMs = now,
            ).also { updated = it }
        }
        return updated
    }

    fun updateYouBike(
        stations: Map<String, YouBikeRecord>,
    ): LiveStateSnapshot {
        val now = clock()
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
     * Searches all live buses city-wide by normalized license plate (stripping hyphens/spaces/dashes).
     */
    fun searchBusesByPlate(query: String, limit: Int = 60): List<BusRecord> {
        val normQ = normalizePlate(query)
        if (normQ.isEmpty()) return emptyList()
        val snap = _snapshotFlow.value
        if (snap.buses.isEmpty()) return emptyList()

        val scored = ArrayList<Pair<BusRecord, Int>>(32)
        for (bus in snap.buses.values) {
            val normPlate = normalizePlate(bus.bus_id)
            val score = when {
                normPlate == normQ -> 1000
                normPlate.startsWith(normQ) -> 880
                normPlate.contains(normQ) -> 740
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
}
