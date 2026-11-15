package com.example.taipeibus.data

import androidx.annotation.StringRes
import com.example.taipeibus.R
import com.example.taipeibus.data.util.TaipeiTimeParser
import com.example.taipeibus.data.util.WktParser
import com.example.taipeibus.domain.BusSearchEngine
import org.maplibre.geojson.Point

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
    val normalizedNameZh: String = BusSearchEngine.normalizeRouteQuery(nameZh)
    val normalizedNameEn: String = BusSearchEngine.normalizeRouteQuery(nameEn)
    val normalizedSubName: String = BusSearchEngine.normalizeRouteQuery(pathAttributeName)
    val normalizedEndpoints: String =
        BusSearchEngine.normalizeRouteQuery("$departureZh$destinationZh$providerName")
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
) {
    @Transient
    private var _normalizedPlate: String? = null
    val normalizedPlate: String
        get() = _normalizedPlate ?: BusSearchEngine.normalizePlateQuery(busId).also {
            _normalizedPlate = it
        }

    @Transient
    private var _normalizedRouteName: String? = null
    val normalizedRouteName: String
        get() = _normalizedRouteName ?: BusSearchEngine.normalizeRouteQuery(routeName).also {
            _normalizedRouteName = it
        }

    val isInactiveRoutePlaceholder: Boolean
        get() = dutyStatus == DUTY_INACTIVE_ROUTE

    /** Canonical identifier for grouping all running buses belonging to the same bus line. */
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

data class BusShapeRecord(
    val routeId: Int,
    val subRouteId: Int,
    val goBack: Int,
    val wkt: String,
) {
    val lines: List<List<Point>> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        WktParser.parseWktLines(wkt)
    }
}

data class SelectedBusRouteOverlay(
    val bus: BusInfo,
    val routeLines: List<List<Point>>,
    val stops: List<BusStop>,
    val oppositeRouteLines: List<List<Point>> = emptyList(),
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
)

data class TaggedRoutePolyline(
    val lineKey: String,
    val mainRouteId: Int,
    val routeName: String,
    val goBack: String,
    val stopId: Int? = null,
    val points: List<Point>,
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
    val routeLinesByLineKey: Map<String, List<List<Point>>>,
    val servingRouteLines: List<TaggedRoutePolyline> = emptyList(),
    val oppositeRouteLines: List<TaggedRoutePolyline> = emptyList(),
) {
    val servingLineKeys: Set<String> = routes.mapTo(HashSet()) { it.lineKey }
    val servingLineDirections: Set<Pair<String, String>> =
        routes.mapTo(HashSet()) { it.lineKey to it.goBack }
}

data class SelectedStopGroupOverlay(
    val stopNameZh: String,
    val selectedClusterCode: String,
    val clusters: List<StopLocationCluster>,
) {
    val activeCluster: StopLocationCluster?
        get() = clusters.firstOrNull { it.code == selectedClusterCode } ?: clusters.firstOrNull()
}

enum class SearchFilterTab(
    @param:StringRes @field:StringRes val labelRes: Int,
) {
    ALL(R.string.search_tab_all),
    ROUTES(R.string.search_tab_routes),
    PLATES(R.string.search_tab_plates),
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
)

data class BusSearchResults(
    val lines: List<BusLineSearchResult> = emptyList(),
    val buses: List<BusInfo> = emptyList(),
)
