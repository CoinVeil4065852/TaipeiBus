package com.example.taipeibus.data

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

    val endpointsLabel: String
        get() = when {
            departureZh.isNotBlank() && destinationZh.isNotBlank() -> "$departureZh ↔ $destinationZh"
            destinationZh.isNotBlank() -> "往 $destinationZh"
            departureZh.isNotBlank() -> departureZh
            else -> providerName
        }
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
    val dataTimeEpochMillis: Long? = parseTaipeiDataTimeMillis(dataTime),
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

    val directionLabel: String
        get() = when (goBack) {
            "0" -> if (destinationZh.isNotBlank()) "往 $destinationZh (去程)" else "去程"
            "1" -> if (departureZh.isNotBlank()) "往 $departureZh (返程)" else "返程"
            else -> "營運中"
        }

    val endpointsLabel: String
        get() = when {
            departureZh.isNotBlank() && destinationZh.isNotBlank() -> "$departureZh ⇄ $destinationZh"
            destinationZh.isNotBlank() -> "往 $destinationZh"
            departureZh.isNotBlank() -> departureZh
            else -> providerName
        }

    val carTypeLabel: String
        get() = when (carType) {
            "1" -> "低底盤"
            "2" -> "大復康巴士"
            "3" -> "狗狗友善公車"
            else -> "一般公車"
        }

    /**
     * Formats the time difference between [nowEpochMillis] and this individual bus's GPS location timestamp.
     */
    fun formatLocationTimeDiff(nowEpochMillis: Long): String {
        if (isInactiveRoutePlaceholder) return "目前無發車"
        val ts = dataTimeEpochMillis ?: return dataTime.substringAfter(' ', dataTime).ifBlank { "未知" }
        val diffSec = ((nowEpochMillis - ts) / 1000L).coerceAtLeast(0L)
        return when {
            diffSec <= 1L -> "剛剛"
            diffSec < 60L -> "${diffSec}秒前"
            diffSec < 3600L -> {
                val mins = diffSec / 60L
                val secs = diffSec % 60L
                if (secs == 0L) "${mins}分前" else "${mins}分${secs}秒前"
            }
            else -> {
                val hours = diffSec / 3600L
                val mins = (diffSec % 3600L) / 60L
                "${hours}小時${mins}分前"
            }
        }
    }

    companion object {
        const val DUTY_INACTIVE_ROUTE = "INACTIVE_ROUTE"
        private const val TAIPEI_UTC_OFFSET_MS = 8L * 3600_000L

        /**
         * Parses Data.Taipei timestamp strings ("yyyy-MM-dd HH:mm:ss" or "yyyy/MM/dd HH:mm:ss")
         * in Asia/Taipei (UTC+08:00) into epoch milliseconds.
         */
        fun parseTaipeiDataTimeMillis(raw: String): Long? {
            val s = raw.trim()
            if (s.length < 19) return null
            val year = s.substring(0, 4).toIntOrNull() ?: return null
            val month = s.substring(5, 7).toIntOrNull() ?: return null
            val day = s.substring(8, 10).toIntOrNull() ?: return null
            val hour = s.substring(11, 13).toIntOrNull() ?: return null
            val minute = s.substring(14, 16).toIntOrNull() ?: return null
            val second = s.substring(17, 19).toIntOrNull() ?: return null
            if (month !in 1..12 || day !in 1..31 || hour !in 0..23 || minute !in 0..59 || second !in 0..60) {
                return null
            }
            val days = daysFromCivil(year, month, day)
            val utcIfZeroOffsetMs = ((days * 86_400L) + hour * 3600L + minute * 60L + second) * 1000L
            return utcIfZeroOffsetMs - TAIPEI_UTC_OFFSET_MS
        }

        private fun daysFromCivil(year: Int, month: Int, day: Int): Long {
            val y = (if (month <= 2) year - 1 else year).toLong()
            val era = if (y >= 0) y / 400L else (y - 399L) / 400L
            val yoe = y - era * 400L
            val m = month.toLong()
            val doy = (153L * (if (m > 2) m - 3L else m + 9L) + 2L) / 5L + day.toLong() - 1L
            val doe = yoe * 365L + yoe / 4L - yoe / 100L + doy
            return era * 146097L + doe - 719468L
        }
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

    val displayText: String
        get() = when {
            estimateSeconds in 0..45 -> "進站中"
            estimateSeconds in 46..119 -> "即將進站"
            estimateSeconds >= 120 -> "約 ${estimateSeconds / 60} 分"
            estimateSeconds == -1 -> "尚未發車"
            estimateSeconds == -2 -> "交管不停"
            estimateSeconds == -3 -> "末班已過"
            estimateSeconds == -4 -> "今日未營"
            else -> "暫無預估"
        }

    val shortMapLabel: String
        get() = when {
            estimateSeconds in 0..45 -> "進站中"
            estimateSeconds in 46..119 -> "1分"
            estimateSeconds >= 120 -> "${estimateSeconds / 60}分"
            estimateSeconds == -1 -> "未發車"
            estimateSeconds == -3 -> "末班過"
            else -> ""
        }
}

data class BusShapeRecord(
    val routeId: Int,
    val subRouteId: Int,
    val goBack: Int,
    val wkt: String,
) {
    val lines: List<List<Point>> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        TaipeiBusRepository.parseWktLines(wkt)
    }
}

data class SelectedBusRouteOverlay(
    val bus: BusInfo,
    val routeLines: List<List<Point>>,
    val stops: List<BusStop>,
)

enum class SearchFilterTab(val label: String) {
    ALL("全部"),
    ROUTES("公車路線"),
    PLATES("車牌號碼"),
}

data class BusLineSearchResult(
    val lineKey: String,
    val mainRouteId: Int?,
    val routeName: String,
    val departureZh: String,
    val destinationZh: String,
    val endpointsLabel: String,
    val providerName: String,
    val activeBusCount: Int,
    val goCount: Int,
    val backCount: Int,
    val sampleGoBusId: String?,
    val sampleBackBusId: String?,
    val sampleAnyBusId: String?,
    val pinnedCount: Int,
)

data class BusSearchResults(
    val lines: List<BusLineSearchResult> = emptyList(),
    val buses: List<BusInfo> = emptyList(),
)

object BusSearchEngine {

    /**
     * Strips hyphens, spaces, and underscores, and uppercases ASCII characters so
     * "eaa-105", "EAA 105", and "EAA-105" normalize identically to "EAA105".
     */
    fun normalizePlateQuery(raw: String): String {
        if (raw.isEmpty()) return ""
        val sb = StringBuilder(raw.length)
        for (i in 0 until raw.length) {
            val ch = raw[i]
            if (ch == '-' || ch == '_' || ch.isWhitespace()) continue
            sb.append(if (ch in 'a'..'z') (ch - 32) else ch)
        }
        return sb.toString()
    }

    /**
     * Strips whitespace and lowercases ASCII characters for fast route/station matching.
     */
    fun normalizeRouteQuery(raw: String): String {
        if (raw.isEmpty()) return ""
        val sb = StringBuilder(raw.length)
        for (i in 0 until raw.length) {
            val ch = raw[i]
            if (ch.isWhitespace()) continue
            sb.append(if (ch in 'A'..'Z') (ch + 32) else ch)
        }
        return sb.toString()
    }

    private class MutableLineGroup(
        val lineKey: String,
        var mainRouteId: Int?,
        var routeName: String,
        var normalizedName: String,
        var normalizedSubName: String,
        var normalizedNameEn: String,
        var normalizedEndpoints: String,
        var departureZh: String,
        var destinationZh: String,
        var providerName: String,
    ) {
        var activeBusCount: Int = 0
        var goCount: Int = 0
        var backCount: Int = 0
        var sampleGoBusId: String? = null
        var sampleBackBusId: String? = null
        var sampleAnyBusId: String? = null
        var pinnedCount: Int = 0

        fun toResult(): BusLineSearchResult {
            val endpoints = when {
                departureZh.isNotBlank() && destinationZh.isNotBlank() -> "$departureZh ↔ $destinationZh"
                destinationZh.isNotBlank() -> "往 $destinationZh"
                departureZh.isNotBlank() -> departureZh
                else -> providerName
            }
            return BusLineSearchResult(
                lineKey = lineKey,
                mainRouteId = mainRouteId,
                routeName = routeName,
                departureZh = departureZh,
                destinationZh = destinationZh,
                endpointsLabel = endpoints,
                providerName = providerName,
                activeBusCount = activeBusCount,
                goCount = goCount,
                backCount = backCount,
                sampleGoBusId = sampleGoBusId,
                sampleBackBusId = sampleBackBusId,
                sampleAnyBusId = sampleAnyBusId,
                pinnedCount = pinnedCount,
            )
        }
    }

    private class ScoredItem<T>(
        val item: T,
        val score: Int,
    )

    fun search(
        query: String,
        tab: SearchFilterTab,
        liveBuses: List<BusInfo>,
        allRoutes: List<BusRouteMeta>,
        pinnedBusIds: Set<String>,
        maxLines: Int = 40,
        maxPlates: Int = 60,
    ): BusSearchResults {
        val normRouteQ = normalizeRouteQuery(query)
        val normPlateQ = normalizePlateQuery(query)
        val isBlankQuery = normRouteQ.isEmpty() && normPlateQ.isEmpty()

        val includeLines = tab != SearchFilterTab.PLATES
        val includePlates = tab != SearchFilterTab.ROUTES

        val matchedLines: List<BusLineSearchResult> = if (!includeLines) {
            emptyList()
        } else {
            val groupsByKey = HashMap<String, MutableLineGroup>(allRoutes.size + 256)
            for (i in allRoutes.indices) {
                val meta = allRoutes[i]
                val key = meta.id.toString()
                if (!groupsByKey.containsKey(key)) {
                    groupsByKey[key] = MutableLineGroup(
                        lineKey = key,
                        mainRouteId = meta.id,
                        routeName = meta.nameZh,
                        normalizedName = meta.normalizedNameZh,
                        normalizedSubName = meta.normalizedSubName,
                        normalizedNameEn = meta.normalizedNameEn,
                        normalizedEndpoints = meta.normalizedEndpoints,
                        departureZh = meta.departureZh,
                        destinationZh = meta.destinationZh,
                        providerName = meta.providerName,
                    )
                }
            }

            for (i in liveBuses.indices) {
                val bus = liveBuses[i]
                val key = bus.lineKey
                val group = groupsByKey.getOrPut(key) {
                    MutableLineGroup(
                        lineKey = key,
                        mainRouteId = bus.mainRouteId,
                        routeName = bus.routeName,
                        normalizedName = bus.normalizedRouteName,
                        normalizedSubName = normalizeRouteQuery(bus.subRouteName),
                        normalizedNameEn = "",
                        normalizedEndpoints = normalizeRouteQuery(
                            "${bus.departureZh}${bus.destinationZh}${bus.providerName}",
                        ),
                        departureZh = bus.departureZh,
                        destinationZh = bus.destinationZh,
                        providerName = bus.providerName,
                    )
                }
                group.activeBusCount++
                if (group.sampleAnyBusId == null) group.sampleAnyBusId = bus.busId
                if (bus.goBack == "0") {
                    group.goCount++
                    if (group.sampleGoBusId == null) group.sampleGoBusId = bus.busId
                } else if (bus.goBack == "1") {
                    group.backCount++
                    if (group.sampleBackBusId == null) group.sampleBackBusId = bus.busId
                }
                if (pinnedBusIds.contains(bus.busId)) {
                    group.pinnedCount++
                }
            }

            if (isBlankQuery) {
                groupsByKey.values
                    .filter { it.activeBusCount > 0 || it.pinnedCount > 0 }
                    .sortedWith(
                        compareByDescending<MutableLineGroup> { it.pinnedCount > 0 }
                            .thenByDescending { it.activeBusCount }
                            .thenBy { it.routeName.length }
                            .thenBy { it.routeName },
                    )
                    .take(maxLines)
                    .map { it.toResult() }
            } else {
                val scored = ArrayList<ScoredItem<MutableLineGroup>>(64)
                for (group in groupsByKey.values) {
                    val s = scoreLineGroup(group, normRouteQ)
                    if (s > 0) {
                        scored.add(ScoredItem(group, s))
                    }
                }
                scored.sortWith { a, b ->
                    var cmp = b.score.compareTo(a.score)
                    if (cmp != 0) return@sortWith cmp
                    cmp = (b.item.pinnedCount > 0).compareTo(a.item.pinnedCount > 0)
                    if (cmp != 0) return@sortWith cmp
                    cmp = b.item.activeBusCount.compareTo(a.item.activeBusCount)
                    if (cmp != 0) return@sortWith cmp
                    cmp = a.item.routeName.length.compareTo(b.item.routeName.length)
                    if (cmp != 0) return@sortWith cmp
                    a.item.routeName.compareTo(b.item.routeName)
                }
                val limit = scored.size.coerceAtMost(maxLines)
                val out = ArrayList<BusLineSearchResult>(limit)
                for (i in 0 until limit) {
                    out.add(scored[i].item.toResult())
                }
                out
            }
        }

        val matchedBuses: List<BusInfo> = if (!includePlates) {
            emptyList()
        } else if (isBlankQuery) {
            val limit = if (tab == SearchFilterTab.ALL) 12 else maxPlates
            liveBuses
                .sortedWith(
                    compareByDescending<BusInfo> { pinnedBusIds.contains(it.busId) }
                        .thenByDescending { it.dataTimeEpochMillis ?: 0L },
                )
                .take(limit)
        } else {
            val scored = ArrayList<ScoredItem<BusInfo>>(64)
            for (i in liveBuses.indices) {
                val bus = liveBuses[i]
                val s = scoreBusPlate(bus, normPlateQ, normRouteQ, allowRouteMatch = tab == SearchFilterTab.PLATES)
                if (s > 0) {
                    scored.add(ScoredItem(bus, s))
                }
            }
            scored.sortWith { a, b ->
                var cmp = b.score.compareTo(a.score)
                if (cmp != 0) return@sortWith cmp
                cmp = pinnedBusIds.contains(b.item.busId).compareTo(pinnedBusIds.contains(a.item.busId))
                if (cmp != 0) return@sortWith cmp
                cmp = a.item.normalizedPlate.length.compareTo(b.item.normalizedPlate.length)
                if (cmp != 0) return@sortWith cmp
                a.item.busId.compareTo(b.item.busId)
            }
            val limit = scored.size.coerceAtMost(maxPlates)
            val out = ArrayList<BusInfo>(limit)
            for (i in 0 until limit) {
                out.add(scored[i].item)
            }
            out
        }

        return BusSearchResults(
            lines = matchedLines,
            buses = matchedBuses,
        )
    }

    private fun scoreLineGroup(group: MutableLineGroup, normRouteQ: String): Int {
        if (normRouteQ.isEmpty()) return 0
        return when {
            group.normalizedName == normRouteQ ||
                (group.normalizedSubName.isNotEmpty() && group.normalizedSubName == normRouteQ) ||
                (group.normalizedNameEn.isNotEmpty() && group.normalizedNameEn == normRouteQ) -> 1000
            group.normalizedName.startsWith(normRouteQ) ||
                (group.normalizedSubName.isNotEmpty() && group.normalizedSubName.startsWith(normRouteQ)) ||
                (group.normalizedNameEn.isNotEmpty() && group.normalizedNameEn.startsWith(normRouteQ)) -> 850
            group.normalizedName.contains(normRouteQ) ||
                (group.normalizedSubName.isNotEmpty() && group.normalizedSubName.contains(normRouteQ)) ||
                (group.normalizedNameEn.isNotEmpty() && group.normalizedNameEn.contains(normRouteQ)) -> 680
            group.normalizedEndpoints.contains(normRouteQ) -> 450
            else -> 0
        }
    }

    private fun scoreBusPlate(
        bus: BusInfo,
        normPlateQ: String,
        normRouteQ: String,
        allowRouteMatch: Boolean,
    ): Int {
        if (normPlateQ.isNotEmpty()) {
            when {
                bus.normalizedPlate == normPlateQ -> return 1000
                bus.normalizedPlate.startsWith(normPlateQ) -> return 880
                bus.normalizedPlate.contains(normPlateQ) -> return 740
            }
        }
        if (allowRouteMatch && normRouteQ.isNotEmpty() && bus.normalizedRouteName == normRouteQ) {
            return 520
        }
        return 0
    }
}
