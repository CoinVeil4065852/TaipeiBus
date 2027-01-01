package com.example.taipeibus.domain

import com.example.taipeibus.data.BusInfo
import com.example.taipeibus.data.BusLineSearchResult
import com.example.taipeibus.data.BusRouteMeta
import com.example.taipeibus.data.BusSearchResults
import com.example.taipeibus.data.BusStopSearchResult
import com.example.taipeibus.data.PassingStopCandidate
import com.example.taipeibus.data.RouteActiveCountInfo
import com.example.taipeibus.data.SearchFilterTab
import com.example.taipeibus.shared.TaipeiTrunkRouteAliases
import kotlin.concurrent.Volatile

object BusSearchEngine {

    @Volatile
    private var cachedRoutesRef: List<BusRouteMeta>? = null

    @Volatile
    private var cachedRoutesByKey: Map<String, BusRouteMeta> = emptyMap()

    @Volatile
    private var cachedRoutesById: Map<Int, BusRouteMeta> = emptyMap()

    private fun resolveRoutesIndex(
        allRoutes: List<BusRouteMeta>,
    ): Pair<Map<String, BusRouteMeta>, Map<Int, BusRouteMeta>> {
        if (allRoutes.isEmpty()) return emptyMap<String, BusRouteMeta>() to emptyMap()
        if (allRoutes === cachedRoutesRef) {
            return cachedRoutesByKey to cachedRoutesById
        }
        val byKey = HashMap<String, BusRouteMeta>(allRoutes.size * 4 / 3 + 1)
        val byId = HashMap<Int, BusRouteMeta>(allRoutes.size * 4 / 3 + 1)
        for (i in allRoutes.indices) {
            val meta = allRoutes[i]
            val key = meta.keyString
            if (!byKey.containsKey(key)) {
                byKey[key] = meta
                byId[meta.id] = meta
            }
        }
        cachedRoutesByKey = byKey
        cachedRoutesById = byId
        cachedRoutesRef = allRoutes
        return byKey to byId
    }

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
        val mainRouteId: Int?,
        val routeName: String,
        val departureZh: String,
        val destinationZh: String,
        val providerName: String,
        val isLinePinned: Boolean,
        val score: Int = 0,
    ) {
        var activeBusCount: Int = 0
        var goCount: Int = 0
        var backCount: Int = 0
        var sampleGoBusId: String? = null
        var sampleBackBusId: String? = null
        var sampleAnyBusId: String? = null
        var pinnedCount: Int = 0

        fun addLiveBus(bus: BusInfo, isPinnedBus: Boolean) {
            activeBusCount++
            if (sampleAnyBusId == null) sampleAnyBusId = bus.busId
            if (bus.goBack == "0") {
                goCount++
                if (sampleGoBusId == null) sampleGoBusId = bus.busId
            } else if (bus.goBack == "1") {
                backCount++
                if (sampleBackBusId == null) sampleBackBusId = bus.busId
            }
            if (isPinnedBus) {
                pinnedCount++
            }
        }

        fun mergeCitywideCount(countInfo: RouteActiveCountInfo) {
            if (countInfo.goCount > goCount) {
                goCount = countInfo.goCount
            }
            if (countInfo.backCount > backCount) {
                backCount = countInfo.backCount
            }
            if (countInfo.totalCount > activeBusCount) {
                activeBusCount = countInfo.totalCount
            }
        }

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
                formerRouteNumber = TaipeiTrunkRouteAliases.displayFormerRouteLabel(
                    normalizeRouteQuery(routeName),
                ),
            )
        }
    }

    private class ScoredItem<T>(
        val item: T,
        val score: Int,
    )

    private fun createGroupFromMeta(
        meta: BusRouteMeta,
        pinnedLineKeys: Set<String>,
        score: Int = 0,
    ): MutableLineGroup {
        val key = meta.keyString
        return MutableLineGroup(
            lineKey = key,
            mainRouteId = meta.id,
            routeName = meta.nameZh,
            departureZh = meta.departureZh,
            destinationZh = meta.destinationZh,
            providerName = meta.providerName,
            isLinePinned = pinnedLineKeys.contains(key),
            score = score,
        )
    }

    private fun createGroupFromBus(
        bus: BusInfo,
        pinnedLineKeys: Set<String>,
        score: Int = 0,
    ): MutableLineGroup {
        val key = bus.lineKey
        return MutableLineGroup(
            lineKey = key,
            mainRouteId = bus.mainRouteId,
            routeName = bus.routeName,
            departureZh = bus.departureZh,
            destinationZh = bus.destinationZh,
            providerName = bus.providerName,
            isLinePinned = pinnedLineKeys.contains(key),
            score = score,
        )
    }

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
        } else if (isBlankQuery) {
            val (routesByKey, routesById) = resolveRoutesIndex(allRoutes)
            val estimatedActive = minOf(
                allRoutes.size + 64,
                maxOf(32, routeActiveCounts.size + pinnedLineKeys.size + 32),
            )
            val groupsByKey = HashMap<String, MutableLineGroup>(estimatedActive * 4 / 3 + 1)

            if (pinnedLineKeys.isNotEmpty()) {
                for (key in pinnedLineKeys) {
                    val meta = routesByKey[key] ?: continue
                    groupsByKey[key] = createGroupFromMeta(meta, pinnedLineKeys)
                }
            }

            for (i in liveBuses.indices) {
                val bus = liveBuses[i]
                val key = bus.lineKey
                val group = groupsByKey.getOrPut(key) {
                    val meta = routesByKey[key]
                    if (meta != null) {
                        createGroupFromMeta(meta, pinnedLineKeys)
                    } else {
                        createGroupFromBus(bus, pinnedLineKeys)
                    }
                }
                group.addLiveBus(bus, pinnedBusIds.contains(bus.busId))
            }

            if (routeActiveCounts.isNotEmpty()) {
                for ((mainRouteId, countInfo) in routeActiveCounts) {
                    val meta = routesById[mainRouteId]
                    val key = meta?.keyString ?: mainRouteId.toString()
                    var group = groupsByKey[key]
                    if (group == null) {
                        if (meta == null ||
                            (countInfo.totalCount <= 0 && countInfo.goCount <= 0 && countInfo.backCount <= 0)
                        ) {
                            continue
                        }
                        group = createGroupFromMeta(meta, pinnedLineKeys)
                        groupsByKey[key] = group
                    }
                    group.mergeCitywideCount(countInfo)
                }
            }

            val candidates = ArrayList<MutableLineGroup>(groupsByKey.size)
            for (g in groupsByKey.values) {
                if (g.activeBusCount > 0 || g.pinnedCount > 0 || g.isLinePinned) {
                    candidates.add(g)
                }
            }
            candidates.sortWith { a, b ->
                var cmp = (b.isLinePinned || b.pinnedCount > 0)
                    .compareTo(a.isLinePinned || a.pinnedCount > 0)
                if (cmp != 0) return@sortWith cmp
                cmp = b.activeBusCount.compareTo(a.activeBusCount)
                if (cmp != 0) return@sortWith cmp
                cmp = a.routeName.length.compareTo(b.routeName.length)
                if (cmp != 0) return@sortWith cmp
                a.routeName.compareTo(b.routeName)
            }
            val limit = candidates.size.coerceAtMost(maxLines)
            val out = ArrayList<BusLineSearchResult>(limit)
            for (i in 0 until limit) {
                out.add(candidates[i].toResult())
            }
            out
        } else {
            val (routesByKey, _) = resolveRoutesIndex(allRoutes)
            val matchedGroupsByKey = HashMap<String, MutableLineGroup>(64)

            for (i in allRoutes.indices) {
                val meta = allRoutes[i]
                val key = meta.keyString
                if (routesByKey[key] !== meta) continue
                val s = scoreRouteMeta(meta, normRouteQ)
                if (s > 0) {
                    matchedGroupsByKey[key] = createGroupFromMeta(meta, pinnedLineKeys, score = s)
                }
            }

            var rejectedDynamicKeys: HashSet<String>? = null
            for (i in liveBuses.indices) {
                val bus = liveBuses[i]
                val key = bus.lineKey
                var group = matchedGroupsByKey[key]
                if (group == null && !routesByKey.containsKey(key)) {
                    if (rejectedDynamicKeys?.contains(key) == true) continue
                    val s = scoreDynamicBusLine(bus, normRouteQ)
                    if (s > 0) {
                        group = createGroupFromBus(bus, pinnedLineKeys, score = s)
                        matchedGroupsByKey[key] = group
                    } else {
                        val rejected = rejectedDynamicKeys ?: HashSet<String>().also {
                            rejectedDynamicKeys = it
                        }
                        rejected.add(key)
                    }
                }
                if (group != null) {
                    group.addLiveBus(bus, pinnedBusIds.contains(bus.busId))
                }
            }

            if (matchedGroupsByKey.isNotEmpty() && routeActiveCounts.isNotEmpty()) {
                for (group in matchedGroupsByKey.values) {
                    val routeId = group.mainRouteId ?: continue
                    val countInfo = routeActiveCounts[routeId] ?: continue
                    group.mergeCitywideCount(countInfo)
                }
            }

            val scored = ArrayList<MutableLineGroup>(matchedGroupsByKey.values)
            scored.sortWith { a, b ->
                var cmp = b.score.compareTo(a.score)
                if (cmp != 0) return@sortWith cmp
                cmp = (b.isLinePinned || b.pinnedCount > 0)
                    .compareTo(a.isLinePinned || a.pinnedCount > 0)
                if (cmp != 0) return@sortWith cmp
                cmp = b.activeBusCount.compareTo(a.activeBusCount)
                if (cmp != 0) return@sortWith cmp
                cmp = a.routeName.length.compareTo(b.routeName.length)
                if (cmp != 0) return@sortWith cmp
                a.routeName.compareTo(b.routeName)
            }
            val limit = scored.size.coerceAtMost(maxLines)
            val out = ArrayList<BusLineSearchResult>(limit)
            for (i in 0 until limit) {
                out.add(scored[i].toResult())
            }
            out
        }

        val matchedStops: List<BusStopSearchResult> = if (!includeStops || allStops.isEmpty()) {
            emptyList()
        } else if (isBlankQuery) {
            val limit = if (tab == SearchFilterTab.ALL) 12 else maxStops
            if (isSortedByStopPopularity(allStops)) {
                if (allStops.size <= limit) allStops else allStops.subList(0, limit)
            } else {
                allStops
                    .sortedWith(
                        compareByDescending<BusStopSearchResult> { it.routeCount }
                            .thenBy { it.stopNameZh.length }
                            .thenBy { it.stopNameZh },
                    )
                    .take(limit)
            }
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
                    allowRouteMatch = tab == SearchFilterTab.PLATES,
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

    private fun isSortedByStopPopularity(stops: List<BusStopSearchResult>): Boolean {
        for (i in 0 until stops.size - 1) {
            val a = stops[i]
            val b = stops[i + 1]
            if (a.routeCount < b.routeCount) return false
            if (a.routeCount == b.routeCount) {
                if (a.stopNameZh.length > b.stopNameZh.length) return false
                if (a.stopNameZh.length == b.stopNameZh.length && a.stopNameZh > b.stopNameZh) {
                    return false
                }
            }
        }
        return true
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

    private fun scoreRouteMeta(meta: BusRouteMeta, normRouteQ: String): Int {
        if (normRouteQ.isEmpty()) return 0
        val normName = meta.normalizedNameZh
        val normSub = meta.normalizedSubName
        val normEn = meta.normalizedNameEn
        val directScore = when {
            normName == normRouteQ ||
                (normSub.isNotEmpty() && normSub == normRouteQ) ||
                (normEn.isNotEmpty() && normEn == normRouteQ) -> 1000

            normName.startsWith(normRouteQ) ||
                (normSub.isNotEmpty() && normSub.startsWith(normRouteQ)) ||
                (normEn.isNotEmpty() && normEn.startsWith(normRouteQ)) -> 850

            normName.contains(normRouteQ) ||
                (normSub.isNotEmpty() && normSub.contains(normRouteQ)) ||
                (normEn.isNotEmpty() && normEn.contains(normRouteQ)) -> 680

            meta.normalizedEndpoints.contains(normRouteQ) -> 450
            else -> 0
        }
        return maxOf(directScore, TaipeiTrunkRouteAliases.bestAliasMatchScore(normName, normRouteQ))
    }

    private fun scoreDynamicBusLine(bus: BusInfo, normRouteQ: String): Int {
        if (normRouteQ.isEmpty()) return 0
        val normName = bus.normalizedRouteName
        val normSub = normalizeRouteQuery(bus.subRouteName)
        val directScore = when {
            normName == normRouteQ || (normSub.isNotEmpty() && normSub == normRouteQ) -> 1000
            normName.startsWith(normRouteQ) || (normSub.isNotEmpty() && normSub.startsWith(normRouteQ)) -> 850
            normName.contains(normRouteQ) || (normSub.isNotEmpty() && normSub.contains(normRouteQ)) -> 680
            normalizeRouteQuery("${bus.departureZh}${bus.destinationZh}${bus.providerName}")
                .contains(normRouteQ) -> 450
            else -> 0
        }
        return maxOf(directScore, TaipeiTrunkRouteAliases.bestAliasMatchScore(normName, normRouteQ))
    }

    private fun scoreStopResult(stop: BusStopSearchResult, normRouteQ: String): Int {
        if (normRouteQ.isEmpty()) return 0
        return when {
            stop.normalizedNameZh == normRouteQ ||
                (stop.normalizedNameEn.isNotEmpty() && stop.normalizedNameEn == normRouteQ) -> 1000

            stop.normalizedNameZh.startsWith(normRouteQ) ||
                (stop.normalizedNameEn.isNotEmpty() && stop.normalizedNameEn.startsWith(normRouteQ)) -> 850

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
        if (allowRouteMatch && normRouteQ.isNotEmpty() &&
            TaipeiTrunkRouteAliases.matchesExactRouteOrAlias(bus.normalizedRouteName, normRouteQ)
        ) {
            return 520
        }
        return 0
    }
}
