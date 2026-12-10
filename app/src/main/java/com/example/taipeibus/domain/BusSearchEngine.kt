package com.example.taipeibus.domain

import com.example.taipeibus.data.BusInfo
import com.example.taipeibus.data.BusLineSearchResult
import com.example.taipeibus.data.BusRouteMeta
import com.example.taipeibus.data.BusSearchResults
import com.example.taipeibus.data.BusStopSearchResult
import com.example.taipeibus.data.PassingStopCandidate
import com.example.taipeibus.data.RouteActiveCountInfo
import com.example.taipeibus.data.SearchFilterTab

object BusSearchEngine {

    private fun isDashOrSeparator(ch: Char): Boolean {
        return ch == '-' ||
                ch == '_' ||
                ch == '－' ||
                ch == '–' ||
                ch == '—' ||
                ch == '―' ||
                ch == '‐' ||
                ch == '‑' ||
                ch == '−' ||
                ch.isWhitespace()
    }

    /**
     * Strips all ASCII/Unicode hyphens, dashes, spaces, and underscores, and uppercases ASCII characters
     * so "eaa-105", "EAA 105", "EAA－105", and "eaa105" normalize identically to "EAA105".
     */
    fun normalizePlateQuery(raw: String): String {
        if (raw.isEmpty()) return ""
        val sb = StringBuilder(raw.length)
        for (i in 0 until raw.length) {
            val ch = raw[i]
            if (isDashOrSeparator(ch)) continue
            sb.append(if (ch in 'a'..'z') (ch - 32) else ch)
        }
        return sb.toString()
    }

    /**
     * Strips whitespace/dashes, normalizes '臺' to '台', and lowercases ASCII characters
     * for fast route/station matching.
     */
    fun normalizeRouteQuery(raw: String): String {
        if (raw.isEmpty()) return ""
        val sb = StringBuilder(raw.length)
        for (i in 0 until raw.length) {
            val ch = raw[i]
            if (isDashOrSeparator(ch)) continue
            val mapped = when {
                ch in 'A'..'Z' -> ch + 32
                ch == '臺' -> '台'
                else -> ch
            }
            sb.append(mapped)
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
        var isLinePinned: Boolean = false

        fun toResult(): BusLineSearchResult {
            return BusLineSearchResult(
                lineKey = lineKey,
                mainRouteId = mainRouteId,
                routeName = routeName,
                departureZh = departureZh,
                destinationZh = destinationZh,
                providerName = providerName,
                activeBusCount = activeBusCount,
                goCount = goCount,
                backCount = backCount,
                sampleGoBusId = sampleGoBusId,
                sampleBackBusId = sampleBackBusId,
                sampleAnyBusId = sampleAnyBusId,
                pinnedCount = pinnedCount,
                isLinePinned = isLinePinned,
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
        allStops: List<BusStopSearchResult> = emptyList(),
        pinnedBusIds: Set<String>,
        pinnedLineKeys: Set<String> = emptySet(),
        routeActiveCounts: Map<Int, RouteActiveCountInfo> = emptyMap(),
        maxLines: Int = 40,
        maxStops: Int = 40,
        maxPlates: Int = 60,
    ): BusSearchResults {
        val normRouteQ = normalizeRouteQuery(query)
        val normPlateQ = normalizePlateQuery(query)
        val isBlankQuery = normRouteQ.isEmpty() && normPlateQ.isEmpty()

        val includeLines = tab == SearchFilterTab.ALL || tab == SearchFilterTab.ROUTES
        val includeStops = tab == SearchFilterTab.ALL || tab == SearchFilterTab.STOPS
        val includePlates = tab == SearchFilterTab.ALL || tab == SearchFilterTab.PLATES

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
                    ).apply {
                        isLinePinned = pinnedLineKeys.contains(key)
                    }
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
                    ).apply {
                        isLinePinned = pinnedLineKeys.contains(key)
                    }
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

            // Merge citywide active counts from backend so routes outside the current viewport
            // still show accurate active bus counts, Go/Back pills, and popular-route ranking.
            if (routeActiveCounts.isNotEmpty()) {
                for ((mainRouteId, countInfo) in routeActiveCounts) {
                    val group = groupsByKey[mainRouteId.toString()] ?: continue
                    if (countInfo.goCount > group.goCount) {
                        group.goCount = countInfo.goCount
                    }
                    if (countInfo.backCount > group.backCount) {
                        group.backCount = countInfo.backCount
                    }
                    if (countInfo.totalCount > group.activeBusCount) {
                        group.activeBusCount = countInfo.totalCount
                    }
                }
            }

            if (isBlankQuery) {
                groupsByKey.values
                    .filter { it.activeBusCount > 0 || it.pinnedCount > 0 || it.isLinePinned }
                    .sortedWith(
                        compareByDescending<MutableLineGroup> { it.isLinePinned || it.pinnedCount > 0 }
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
                    cmp = (b.item.isLinePinned || b.item.pinnedCount > 0)
                        .compareTo(a.item.isLinePinned || a.item.pinnedCount > 0)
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

        val matchedStops: List<BusStopSearchResult> = if (!includeStops || allStops.isEmpty()) {
            emptyList()
        } else if (isBlankQuery) {
            val limit = if (tab == SearchFilterTab.ALL) 12 else maxStops
            allStops
                .sortedWith(
                    compareByDescending<BusStopSearchResult> { it.routeCount }
                        .thenBy { it.stopNameZh.length }
                        .thenBy { it.stopNameZh },
                )
                .take(limit)
        } else {
            val scored = ArrayList<ScoredItem<BusStopSearchResult>>(64)
            for (i in allStops.indices) {
                val stop = allStops[i]
                val s = scoreStopResult(stop, normRouteQ)
                if (s > 0) {
                    scored.add(ScoredItem(stop, s))
                }
            }
            scored.sortWith { a, b ->
                var cmp = b.score.compareTo(a.score)
                if (cmp != 0) return@sortWith cmp
                cmp = b.item.routeCount.compareTo(a.item.routeCount)
                if (cmp != 0) return@sortWith cmp
                cmp = a.item.stopNameZh.length.compareTo(b.item.stopNameZh.length)
                if (cmp != 0) return@sortWith cmp
                a.item.stopNameZh.compareTo(b.item.stopNameZh)
            }
            val maxAllowed = if (tab == SearchFilterTab.ALL) 20.coerceAtMost(maxStops) else maxStops
            val limit = scored.size.coerceAtMost(maxAllowed)
            val out = ArrayList<BusStopSearchResult>(limit)
            for (i in 0 until limit) {
                out.add(scored[i].item)
            }
            out
        }

        val effectiveIncludePlates =
            includePlates || (matchedLines.isEmpty() && matchedStops.isEmpty() && !isBlankQuery)
        val matchedBuses: List<BusInfo> = if (!effectiveIncludePlates) {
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
                val s = scoreBusPlate(
                    bus,
                    normPlateQ,
                    normRouteQ,
                    allowRouteMatch = tab == SearchFilterTab.PLATES
                )
                if (s > 0) {
                    scored.add(ScoredItem(bus, s))
                }
            }
            scored.sortWith { a, b ->
                var cmp = b.score.compareTo(a.score)
                if (cmp != 0) return@sortWith cmp
                cmp = pinnedBusIds.contains(b.item.busId)
                    .compareTo(pinnedBusIds.contains(a.item.busId))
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
            stops = matchedStops,
            buses = matchedBuses,
        )
    }

    fun filterPassingStopCandidates(
        candidates: List<PassingStopCandidate>,
        query: String,
        maxResults: Int = 30,
    ): List<PassingStopCandidate> {
        if (candidates.isEmpty()) return emptyList()
        val normQ = normalizeRouteQuery(query)
        if (normQ.isEmpty()) {
            return candidates.take(maxResults)
        }
        val scored = ArrayList<ScoredItem<PassingStopCandidate>>(32)
        for (i in candidates.indices) {
            val cand = candidates[i]
            val s = when {
                cand.normalizedNameZh == normQ -> 1000
                cand.normalizedNameZh.startsWith(normQ) -> 850
                cand.normalizedNameZh.contains(normQ) -> 680
                else -> 0
            }
            if (s > 0) {
                scored.add(ScoredItem(cand, s))
            }
        }
        scored.sortWith { a, b ->
            var cmp = b.score.compareTo(a.score)
            if (cmp != 0) return@sortWith cmp
            cmp = b.item.forwardRouteCount.compareTo(a.item.forwardRouteCount)
            if (cmp != 0) return@sortWith cmp
            cmp = b.item.routeCount.compareTo(a.item.routeCount)
            if (cmp != 0) return@sortWith cmp
            cmp = a.item.stopNameZh.length.compareTo(b.item.stopNameZh.length)
            if (cmp != 0) return@sortWith cmp
            a.item.stopNameZh.compareTo(b.item.stopNameZh)
        }
        val limit = scored.size.coerceAtMost(maxResults)
        val out = ArrayList<PassingStopCandidate>(limit)
        for (i in 0 until limit) {
            out.add(scored[i].item)
        }
        return out
    }

    private fun scoreLineGroup(group: MutableLineGroup, normRouteQ: String): Int {
        if (normRouteQ.isEmpty()) return 0
        return when {
            group.normalizedName == normRouteQ ||
                    (group.normalizedSubName.isNotEmpty() && group.normalizedSubName == normRouteQ) ||
                    (group.normalizedNameEn.isNotEmpty() && group.normalizedNameEn == normRouteQ) -> 1000

            group.normalizedName.startsWith(normRouteQ) ||
                    (group.normalizedSubName.isNotEmpty() && group.normalizedSubName.startsWith(
                        normRouteQ
                    )) ||
                    (group.normalizedNameEn.isNotEmpty() && group.normalizedNameEn.startsWith(
                        normRouteQ
                    )) -> 850

            group.normalizedName.contains(normRouteQ) ||
                    (group.normalizedSubName.isNotEmpty() && group.normalizedSubName.contains(
                        normRouteQ
                    )) ||
                    (group.normalizedNameEn.isNotEmpty() && group.normalizedNameEn.contains(
                        normRouteQ
                    )) -> 680

            group.normalizedEndpoints.contains(normRouteQ) -> 450
            else -> 0
        }
    }

    private fun scoreStopResult(stop: BusStopSearchResult, normRouteQ: String): Int {
        if (normRouteQ.isEmpty()) return 0
        return when {
            stop.normalizedNameZh == normRouteQ ||
                    (stop.normalizedNameEn.isNotEmpty() && stop.normalizedNameEn == normRouteQ) -> 1000

            stop.normalizedNameZh.startsWith(normRouteQ) ||
                    (stop.normalizedNameEn.isNotEmpty() && stop.normalizedNameEn.startsWith(
                        normRouteQ
                    )) -> 850

            stop.normalizedNameZh.contains(normRouteQ) ||
                    (stop.normalizedNameEn.isNotEmpty() && stop.normalizedNameEn.contains(normRouteQ)) -> 680

            stop.normalizedAddress.isNotEmpty() && stop.normalizedAddress.contains(normRouteQ) -> 420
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
