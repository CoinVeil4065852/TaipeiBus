package com.example.taipeibus.data

import com.example.taipeibus.data.util.TaipeiTimeParser
import com.example.taipeibus.domain.BusSearchEngine
import com.example.taipeibus.map.GeoPoint
import org.jetbrains.compose.resources.StringResource
import taipeibus.composeapp.generated.resources.Res
import taipeibus.composeapp.generated.resources.search_tab_all
import taipeibus.composeapp.generated.resources.search_tab_plates
import taipeibus.composeapp.generated.resources.search_tab_routes
import taipeibus.composeapp.generated.resources.search_tab_stops

data class BusRouteMeta(
    val id: Int,
    val pathAttributeId: Int,
    val nameZh: String,
    val nameEn: String,
    val pathAttributeName: String,
    val departureZh: String,
    val destinationZh: String,
    val providerName: String,
) {
    val keyString: String = id.toString()

    private var _normalizedNameZh: String? = null
    val normalizedNameZh: String
        get() = _normalizedNameZh ?: BusSearchEngine.normalizeRouteQuery(nameZh).also {
            _normalizedNameZh = it
        }

    private var _normalizedNameEn: String? = null
    val normalizedNameEn: String
        get() = _normalizedNameEn ?: BusSearchEngine.normalizeRouteQuery(nameEn).also {
            _normalizedNameEn = it
        }

    private var _normalizedSubName: String? = null
    val normalizedSubName: String
        get() = _normalizedSubName ?: BusSearchEngine.normalizeRouteQuery(pathAttributeName).also {
            _normalizedSubName = it
        }

    private var _normalizedEndpoints: String? = null
    val normalizedEndpoints: String
        get() = _normalizedEndpoints
            ?: BusSearchEngine.normalizeRouteQuery("$departureZh$destinationZh$providerName").also {
                _normalizedEndpoints = it
            }
}

enum class BusOccupancyLevel {
    COMFORTABLE,
    NORMAL,
    CROWDED,
}

enum class BusStopPresence {
    DEPARTED,
    AT_STOP,
}

data class BusInfo(
    val busId: String,
    val routeId: String,
    val mainRouteId: Int?,
    val pathAttributeId: Int?,
    val routeName: String,
    val subRouteName: String,
    val departureZh: String,
    val destinationZh: String,
    val providerName: String,
    val goBack: String,
    val longitude: Double,
    val latitude: Double,
    val speed: Int,
    val azimuth: Float,
    val carType: String,
    val dutyStatus: String,
    val busStatus: String,
    val dataTime: String,
    val dataTimeEpochMillis: Long? = TaipeiTimeParser.parseTaipeiDataTimeMillis(dataTime),
    val stopId: Int? = null,
    val stopPresence: BusStopPresence? = null,
    val occupancyLevel: BusOccupancyLevel? = null,
    val passengerCount: Int? = null,
) {
    private var _normalizedPlate: String? = null
    val normalizedPlate: String
        get() = _normalizedPlate ?: BusSearchEngine.normalizePlateQuery(busId).also {
            _normalizedPlate = it
        }

    private var _normalizedRouteName: String? = null
    val normalizedRouteName: String
        get() = _normalizedRouteName ?: BusSearchEngine.normalizeRouteQuery(routeName).also {
            _normalizedRouteName = it
        }

    val isInactiveRoutePlaceholder: Boolean
        get() = dutyStatus == DUTY_INACTIVE_ROUTE

    val lineKey: String = mainRouteId?.toString()
        ?: routeId.takeIf { it.isNotBlank() && it != "0" }
        ?: routeName

    companion object {
        const val DUTY_INACTIVE_ROUTE = "INACTIVE_ROUTE"
    }
}

data class BusStop(
    val id: Int,
    val routeId: Int,
    val nameZh: String,
    val nameEn: String,
    val seqNo: Int,
    val goBack: String,
    val longitude: Double,
    val latitude: Double,
    val address: String,
)

enum class EtaStatusCategory {
    ARRIVING,
    SOON,
    MINUTES,
    INACTIVE,
}

data class StopEtaInfo(
    val stopId: Int,
    val estimateSeconds: Int,
    val goBack: String,
) {
    val category: EtaStatusCategory
        get() = when {
            estimateSeconds in 0..59 -> EtaStatusCategory.ARRIVING
            estimateSeconds in 60..179 -> EtaStatusCategory.SOON
            estimateSeconds >= 180 -> EtaStatusCategory.MINUTES
            else -> EtaStatusCategory.INACTIVE
        }
}

fun StopEtaInfo?.etaSortRankSeconds(): Int {
    if (this == null) return Int.MAX_VALUE - 10
    return if (estimateSeconds >= 0) {
        estimateSeconds
    } else {
        Int.MAX_VALUE - 1000 - estimateSeconds.coerceIn(-900, -1)
    }
}

data class DecodedRouteShape(
    val routeId: Int,
    val subRouteId: Int,
    val goBack: Int,
    val lines: List<List<GeoPoint>>,
)

data class SelectedBusRouteOverlay(
    val bus: BusInfo,
    val routeLines: List<List<GeoPoint>>,
    val stops: List<BusStop>,
    val oppositeRouteLines: List<List<GeoPoint>> = emptyList(),
    val oppositeStops: List<BusStop> = emptyList(),
    val initialScrollStopId: Int? = null,
)

data class StopRouteEntry(
    val lineKey: String,
    val mainRouteId: Int,
    val routeName: String,
    val goBack: String,
    val departureZh: String,
    val destinationZh: String,
    val providerName: String,
    val stopId: Int,
    val seqNo: Int,
    val passingStopNames: Set<String> = emptySet(),
    val subsequentStopOffsets: Map<String, Int> = emptyMap(),
) {
    private var _normalizedPassingPairs: List<Pair<String, String>>? = null
    private val normalizedPassingPairs: List<Pair<String, String>>
        get() = _normalizedPassingPairs ?: passingStopNames.map { stopName ->
            stopName to BusSearchEngine.normalizeRouteQuery(stopName)
        }.also { _normalizedPassingPairs = it }

    private var _normalizedSubsequentTriples: List<Triple<String, String, Int>>? = null
    private val normalizedSubsequentTriples: List<Triple<String, String, Int>>
        get() = _normalizedSubsequentTriples ?: subsequentStopOffsets.entries.map { (stopName, offset) ->
            Triple(stopName, BusSearchEngine.normalizeRouteQuery(stopName), offset)
        }.also { _normalizedSubsequentTriples = it }

    fun matchesPassingStopFilter(filterQuery: String): Boolean {
        val norm = BusSearchEngine.normalizeRouteQuery(filterQuery)
        if (norm.isEmpty()) return true
        if (passingStopNames.contains(filterQuery)) return true
        val pairs = normalizedPassingPairs
        for (i in pairs.indices) {
            if (pairs[i].second.contains(norm)) return true
        }
        return false
    }

    fun resolveMatchedPassingStop(filterQuery: String): Pair<String, Int?>? {
        val norm = BusSearchEngine.normalizeRouteQuery(filterQuery)
        if (norm.isEmpty()) return null
        if (subsequentStopOffsets.containsKey(filterQuery)) {
            return filterQuery to subsequentStopOffsets[filterQuery]
        }
        if (passingStopNames.contains(filterQuery)) {
            return filterQuery to null
        }
        val triples = normalizedSubsequentTriples
        for (i in triples.indices) {
            val t = triples[i]
            if (t.second.contains(norm)) {
                return t.first to t.third
            }
        }
        val pairs = normalizedPassingPairs
        for (i in pairs.indices) {
            val p = pairs[i]
            if (p.second.contains(norm)) {
                return p.first to null
            }
        }
        return null
    }
}

data class PassingStopCandidate(
    val stopNameZh: String,
    val routeCount: Int,
    val forwardRouteCount: Int = 0,
) {
    val normalizedNameZh: String = BusSearchEngine.normalizeRouteQuery(stopNameZh)
}

data class TaggedRoutePolyline(
    val lineKey: String,
    val mainRouteId: Int,
    val routeName: String,
    val goBack: String,
    val stopId: Int? = null,
    val points: List<GeoPoint>,
)

data class StopLocationCluster(
    val code: String,
    val nameZh: String,
    val latitude: Double,
    val longitude: Double,
    val address: String,
    val directionHint: String,
    val stopIds: Set<Int>,
    val routes: List<StopRouteEntry>,
    val routeLinesByLineKey: Map<String, List<List<GeoPoint>>>,
    val servingRouteLines: List<TaggedRoutePolyline> = emptyList(),
    val oppositeRouteLines: List<TaggedRoutePolyline> = emptyList(),
) {
    val servingLineKeys: Set<String> = routes.mapTo(HashSet()) { it.lineKey }
    val servingLineDirections: Set<Pair<String, String>> =
        routes.mapTo(HashSet()) { it.lineKey to it.goBack }

    val passingStopCandidates: List<PassingStopCandidate> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val totalByStop = HashMap<String, MutableSet<String>>()
        val forwardByStop = HashMap<String, MutableSet<String>>()
        for (i in routes.indices) {
            val r = routes[i]
            val routeKey = "${r.mainRouteId}_${r.goBack}"
            for (stopName in r.passingStopNames) {
                totalByStop.getOrPut(stopName) { HashSet() }.add(routeKey)
            }
            for (stopName in r.subsequentStopOffsets.keys) {
                forwardByStop.getOrPut(stopName) { HashSet() }.add(routeKey)
            }
        }
        totalByStop.entries
            .map { (stopName, routeSet) ->
                PassingStopCandidate(
                    stopNameZh = stopName,
                    routeCount = routeSet.size,
                    forwardRouteCount = forwardByStop[stopName]?.size ?: 0,
                )
            }
            .sortedWith(
                compareByDescending<PassingStopCandidate> { it.forwardRouteCount }
                    .thenByDescending { it.routeCount }
                    .thenBy { it.stopNameZh.length }
                    .thenBy { it.stopNameZh },
            )
    }

    fun filteredRoutes(passingStopFilter: String?): List<StopRouteEntry> {
        if (passingStopFilter.isNullOrBlank()) return routes
        val matched = routes.filter { it.matchesPassingStopFilter(passingStopFilter) }
        return matched.sortedWith(
            compareBy<StopRouteEntry> {
                it.resolveMatchedPassingStop(passingStopFilter)?.second == null
            }
                .thenBy { it.routeName.length }
                .thenBy { it.routeName }
                .thenBy { it.goBack },
        )
    }
}

data class SelectedStopGroupOverlay(
    val stopNameZh: String,
    val selectedClusterCode: String,
    val clusters: List<StopLocationCluster>,
) {
    val activeCluster: StopLocationCluster?
        get() = clusters.firstOrNull { it.code == selectedClusterCode } ?: clusters.firstOrNull()

    val allPassingStopCandidates: List<PassingStopCandidate> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val totalByStop = HashMap<String, MutableSet<String>>()
        val forwardByStop = HashMap<String, MutableSet<String>>()
        for (c in clusters) {
            for (r in c.routes) {
                for (stopName in r.passingStopNames) {
                    totalByStop.getOrPut(stopName) { HashSet() }.add(r.lineKey)
                }
                for (stopName in r.subsequentStopOffsets.keys) {
                    forwardByStop.getOrPut(stopName) { HashSet() }.add(r.lineKey)
                }
            }
        }
        totalByStop.entries
            .map { (stopName, lineSet) ->
                PassingStopCandidate(
                    stopNameZh = stopName,
                    routeCount = lineSet.size,
                    forwardRouteCount = forwardByStop[stopName]?.size ?: 0,
                )
            }
            .sortedWith(
                compareByDescending<PassingStopCandidate> { it.routeCount }
                    .thenByDescending { it.forwardRouteCount }
                    .thenBy { it.stopNameZh.length }
                    .thenBy { it.stopNameZh },
            )
    }

    fun mergedPassingStopCandidatesForActiveCluster(): List<PassingStopCandidate> {
        val active = activeCluster ?: return allPassingStopCandidates
        if (clusters.size <= 1) return active.passingStopCandidates
        val activeByStop = active.passingStopCandidates.associateBy { it.stopNameZh }
        return allPassingStopCandidates
            .map { global ->
                val local = activeByStop[global.stopNameZh]
                PassingStopCandidate(
                    stopNameZh = global.stopNameZh,
                    routeCount = local?.routeCount?.takeIf { it > 0 } ?: global.routeCount,
                    forwardRouteCount = local?.forwardRouteCount ?: 0,
                )
            }
            .sortedWith(
                compareByDescending<PassingStopCandidate> { activeByStop.containsKey(it.stopNameZh) }
                    .thenByDescending { it.forwardRouteCount }
                    .thenByDescending { it.routeCount }
                    .thenBy { it.stopNameZh.length }
                    .thenBy { it.stopNameZh },
            )
    }
}

enum class SearchFilterTab(
    val labelRes: StringResource,
) {
    ALL(Res.string.search_tab_all),
    ROUTES(Res.string.search_tab_routes),
    STOPS(Res.string.search_tab_stops),
    PLATES(Res.string.search_tab_plates),
}

data class BusLineSearchResult(
    val lineKey: String,
    val mainRouteId: Int?,
    val routeName: String,
    val departureZh: String,
    val destinationZh: String,
    val providerName: String,
    val activeBusCount: Int,
    val goCount: Int,
    val backCount: Int,
    val sampleGoBusId: String?,
    val sampleBackBusId: String?,
    val sampleAnyBusId: String?,
    val pinnedCount: Int,
    val isLinePinned: Boolean = false,
    val formerRouteNumber: String? = null,
)

data class MapBusStopCluster(
    val stopNameZh: String,
    val clusterCode: String,
    val hasMultipleClusters: Boolean,
    val representativeStopId: Int,
    val latitude: Double,
    val longitude: Double,
)

data class BusStopSearchResult(
    val stopNameZh: String,
    val stopNameEn: String,
    val representativeStopId: Int,
    val latitude: Double,
    val longitude: Double,
    val address: String,
    val routeCount: Int,
    val sampleRouteNames: List<String> = emptyList(),
) {
    private var _normalizedNameZh: String? = null
    val normalizedNameZh: String
        get() = _normalizedNameZh ?: BusSearchEngine.normalizeRouteQuery(stopNameZh).also {
            _normalizedNameZh = it
        }

    private var _normalizedNameEn: String? = null
    val normalizedNameEn: String
        get() = _normalizedNameEn ?: BusSearchEngine.normalizeRouteQuery(stopNameEn).also {
            _normalizedNameEn = it
        }

    private var _normalizedAddress: String? = null
    val normalizedAddress: String
        get() = _normalizedAddress ?: BusSearchEngine.normalizeRouteQuery(address).also {
            _normalizedAddress = it
        }
}

data class BusSearchResults(
    val lines: List<BusLineSearchResult> = emptyList(),
    val stops: List<BusStopSearchResult> = emptyList(),
    val buses: List<BusInfo> = emptyList(),
)
