package com.example.taipeibus.map

import com.example.taipeibus.data.BusInfo
import com.example.taipeibus.data.BusStop
import com.example.taipeibus.data.MapBusStopCluster
import com.example.taipeibus.data.SelectedStopGroupOverlay
import com.example.taipeibus.data.StopEtaInfo
import com.example.taipeibus.data.TaggedRoutePolyline
import com.example.taipeibus.data.YouBikeStation
import com.example.taipeibus.platform.PlatformLock
import com.example.taipeibus.platform.withPlatformLock
import kotlin.math.roundToLong

object GeoJsonSerializer {

    const val EMPTY_FEATURE_COLLECTION_JSON = """{"type":"FeatureCollection","features":[]}"""

    private val builderLock = PlatformLock()
    private val sharedBusGeoJsonBuilder = StringBuilder(262_144)
    private val sharedHighlightedGeoJsonBuilder = StringBuilder(16_384)

    const val PROP_BUS_ID = "busId"
    const val PROP_ROUTE_NAME = "routeName"
    const val PROP_AZIMUTH = "azimuth"
    const val PROP_TIER = "tier"

    const val PROP_LINE_KEY = "lineKey"
    const val PROP_GO_BACK = "goBack"

    const val TIER_OTHER = 0
    const val TIER_SAME_LINE_OPPOSITE = 1
    const val TIER_SAME_LINE = 2
    const val TIER_PINNED = 3
    const val TIER_SELECTED = 4

    const val PROP_STOP_ID = "stopId"
    const val PROP_STOP_NAME = "stopName"
    const val PROP_STOP_CLUSTER_CODE = "clusterCode"
    const val PROP_STOP_ICON = "stopIcon"
    const val PROP_STOP_LABEL = "stopLabel"
    const val PROP_STOP_SELECTED = "stopSelected"

    const val PROP_YB_NO = "stationNo"
    const val PROP_YB_ICON = "ybIcon"
    const val PROP_YB_ORD = "ybOrd"
    const val PROP_YB_SPC = "ybSpc"
    const val PROP_YB_ELC = "ybElc"
    const val PROP_YB_HAS_ELC = "ybHasElc"
    const val PROP_YB_SELECTED = "ybSelected"

    fun appendFixed6(sb: StringBuilder, value: Double) {
        if (!value.isFinite()) {
            sb.append("0.0")
            return
        }
        var scaled = (value * 1_000_000.0).roundToLong()
        if (scaled < 0L) {
            sb.append('-')
            scaled = -scaled
        }
        val intPart = scaled / 1_000_000L
        val fracPart = scaled % 1_000_000L
        sb.append(intPart).append('.')
        when {
            fracPart < 10L -> sb.append("00000")
            fracPart < 100L -> sb.append("0000")
            fracPart < 1_000L -> sb.append("000")
            fracPart < 10_000L -> sb.append("00")
            fracPart < 100_000L -> sb.append('0')
        }
        sb.append(fracPart)
    }

    fun appendFixed1(sb: StringBuilder, value: Float) {
        if (!value.isFinite()) {
            sb.append("0.0")
            return
        }
        var scaled = (value * 10f).roundToLong()
        if (scaled < 0L) {
            sb.append('-')
            scaled = -scaled
        }
        sb.append(scaled / 10L).append('.').append(scaled % 10L)
    }

    fun appendJsonEscaped(sb: StringBuilder, text: String) {
        for (i in 0 until text.length) {
            when (val ch = text[i]) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> sb.append(ch)
            }
        }
    }

    fun buildSplitBusesGeoJsonFromSnapshot(
        buses: List<BusInfo>,
        tracks: Map<String, BusPoseTrack>,
        selectedBusId: String?,
        followingBusId: String?,
        selectedLineKey: String?,
        activeGoBack: String? = null,
        activeStopLineKeys: Set<String> = emptySet(),
        activeStopLineDirections: Set<Pair<String, String>> = emptySet(),
        pinnedBusIds: Set<String>,
        pinnedLineKeys: Set<String> = emptySet(),
        includeOtherBuses: Boolean = true,
        onlySelectedLine: Boolean = false,
        viewport: CameraViewport? = null,
    ): Pair<String, String> {
        if (buses.isEmpty()) {
            return EMPTY_FEATURE_COLLECTION_JSON to EMPTY_FEATURE_COLLECTION_JSON
        }
        return withPlatformLock(builderLock) {
            val otherSb = sharedBusGeoJsonBuilder
            val highSb = sharedHighlightedGeoJsonBuilder
            otherSb.setLength(0)
            highSb.setLength(0)
            otherSb.append("""{"type":"FeatureCollection","features":[""")
            highSb.append("""{"type":"FeatureCollection","features":[""")

            var hasOther = false
            var hasHigh = false

            for (i in buses.indices) {
                val bus = buses[i]
                val isSelected = bus.busId == selectedBusId
                val isFollowed = bus.busId == followingBusId
                val isPinnedBus = pinnedBusIds.contains(bus.busId)
                val isPinnedLine = pinnedLineKeys.contains(bus.lineKey)
                val isSameLine = (selectedLineKey != null && bus.lineKey == selectedLineKey) ||
                    activeStopLineKeys.contains(bus.lineKey)

                if (onlySelectedLine && !isSelected && !isSameLine && !isPinnedBus && !isPinnedLine) {
                    continue
                }

                val tier = resolveBusTier(
                    bus = bus,
                    isSelected = isSelected,
                    isPinnedBus = isPinnedBus,
                    isPinnedLine = isPinnedLine,
                    isSameLine = isSameLine,
                    activeGoBack = activeGoBack,
                    activeStopLineDirections = activeStopLineDirections,
                )

                if (tier == TIER_OTHER && !includeOtherBuses) {
                    continue
                }

                val track = tracks[bus.busId]
                val lon = track?.currentLon ?: bus.longitude
                val lat = track?.currentLat ?: bus.latitude
                val azimuth = track?.currentAzimuth ?: bus.azimuth

                if (tier == TIER_OTHER) {
                    if (!isFollowed && viewport != null && !viewport.containsWithOverscan(lat, lon)) {
                        continue
                    }
                    if (hasOther) otherSb.append(',')
                    hasOther = true
                    appendBusFeatureJson(otherSb, bus, lon, lat, azimuth, TIER_OTHER)
                } else {
                    if (hasHigh) highSb.append(',')
                    hasHigh = true
                    appendBusFeatureJson(highSb, bus, lon, lat, azimuth, tier)
                }
            }
            otherSb.append("]}")
            highSb.append("]}")
            val otherJson = if (hasOther) otherSb.toString() else EMPTY_FEATURE_COLLECTION_JSON
            val highJson = if (hasHigh) highSb.toString() else EMPTY_FEATURE_COLLECTION_JSON
            otherJson to highJson
        }
    }

    private fun resolveBusTier(
        bus: BusInfo,
        isSelected: Boolean,
        isPinnedBus: Boolean,
        isPinnedLine: Boolean,
        isSameLine: Boolean,
        activeGoBack: String?,
        activeStopLineDirections: Set<Pair<String, String>> = emptySet(),
    ): Int {
        return when {
            isSelected -> TIER_SELECTED
            isPinnedBus -> TIER_PINNED
            isSameLine -> {
                if (activeStopLineDirections.isNotEmpty()) {
                    if (activeStopLineDirections.contains(bus.lineKey to bus.goBack)) {
                        TIER_SAME_LINE
                    } else {
                        TIER_SAME_LINE_OPPOSITE
                    }
                } else if (activeGoBack != null && (activeGoBack == "0" || activeGoBack == "1") && bus.goBack != activeGoBack) {
                    TIER_SAME_LINE_OPPOSITE
                } else {
                    TIER_SAME_LINE
                }
            }

            isPinnedLine -> TIER_PINNED
            else -> TIER_OTHER
        }
    }

    fun buildBusesGeoJsonString(
        buses: List<BusInfo>,
        poses: Map<String, RenderedBusPose>,
        selectedBusId: String?,
        selectedLineKey: String?,
        activeGoBack: String? = null,
        pinnedBusIds: Set<String>,
        pinnedLineKeys: Set<String> = emptySet(),
        onlySelectedLine: Boolean = false,
        includeOtherBuses: Boolean = true,
        followingBusId: String? = null,
        viewport: CameraViewport? = null,
    ): String {
        if (buses.isEmpty()) return EMPTY_FEATURE_COLLECTION_JSON
        val sb = StringBuilder(buses.size * 120 + 64)
        sb.append("""{"type":"FeatureCollection","features":[""")
        var hasWritten = false
        for (i in buses.indices) {
            val bus = buses[i]
            val isSelected = bus.busId == selectedBusId
            val isFollowed = bus.busId == followingBusId
            val isPinnedBus = pinnedBusIds.contains(bus.busId)
            val isPinnedLine = pinnedLineKeys.contains(bus.lineKey)
            val isSameLine = selectedLineKey != null && bus.lineKey == selectedLineKey
            if (onlySelectedLine && !isSelected && !isSameLine && !isPinnedBus && !isPinnedLine) {
                continue
            }
            val pose = poses[bus.busId]
            val lon = pose?.longitude ?: bus.longitude
            val lat = pose?.latitude ?: bus.latitude
            val azimuth = pose?.azimuth ?: bus.azimuth

            val alwaysInclude =
                isSelected || isFollowed || isPinnedBus || isPinnedLine || isSameLine
            if (!alwaysInclude && viewport != null && !viewport.containsWithOverscan(lat, lon)) {
                continue
            }

            val tier = resolveBusTier(
                bus = bus,
                isSelected = isSelected,
                isPinnedBus = isPinnedBus,
                isPinnedLine = isPinnedLine,
                isSameLine = isSameLine,
                activeGoBack = activeGoBack,
            )

            if (tier == TIER_OTHER && !includeOtherBuses) {
                continue
            }

            if (hasWritten) sb.append(',')
            hasWritten = true
            appendBusFeatureJson(sb, bus, lon, lat, azimuth, tier)
        }
        sb.append("]}")
        return sb.toString()
    }

    private fun appendBusFeatureJson(
        sb: StringBuilder,
        bus: BusInfo,
        lon: Double,
        lat: Double,
        azimuth: Float,
        tier: Int,
    ) {
        sb.append("""{"type":"Feature","geometry":{"type":"Point","coordinates":[""")
        appendFixed6(sb, lon)
        sb.append(',')
        appendFixed6(sb, lat)
        sb.append("""]},"properties":{"busId":"""")
        appendJsonEscaped(sb, bus.busId)
        sb.append("""","routeName":"""")
        appendJsonEscaped(sb, bus.routeName)
        sb.append("""","azimuth":""")
        appendFixed1(sb, azimuth)
        sb.append(""","tier":""")
        sb.append(tier)
        sb.append("}}")
    }

    fun buildRouteLineGeoJsonString(
        lines: List<List<GeoPoint>>,
        lineKey: String? = null,
        goBack: String? = null,
        stopId: Int? = null,
    ): String {
        if (lines.isEmpty()) return EMPTY_FEATURE_COLLECTION_JSON
        val sb = StringBuilder(4096)
        sb.append("""{"type":"FeatureCollection","features":[""")
        var writtenLines = 0
        for (i in lines.indices) {
            val segment = lines[i]
            if (segment.size < 2) continue
            if (writtenLines > 0) sb.append(',')
            writtenLines++
            appendLineSegmentFeature(
                sb = sb,
                segment = segment,
                lineKey = lineKey,
                goBack = goBack,
                stopId = stopId,
            )
        }
        sb.append("]}")
        return if (writtenLines > 0) sb.toString() else EMPTY_FEATURE_COLLECTION_JSON
    }

    fun buildTaggedRouteLinesGeoJsonString(
        polylines: List<TaggedRoutePolyline>,
    ): String {
        if (polylines.isEmpty()) return EMPTY_FEATURE_COLLECTION_JSON
        val sb = StringBuilder(polylines.size * 512 + 64)
        sb.append("""{"type":"FeatureCollection","features":[""")
        var writtenLines = 0
        for (i in polylines.indices) {
            val item = polylines[i]
            if (item.points.size < 2) continue
            if (writtenLines > 0) sb.append(',')
            writtenLines++
            appendLineSegmentFeature(
                sb = sb,
                segment = item.points,
                lineKey = item.lineKey,
                goBack = item.goBack,
                stopId = item.stopId,
                routeName = item.routeName,
            )
        }
        sb.append("]}")
        return if (writtenLines > 0) sb.toString() else EMPTY_FEATURE_COLLECTION_JSON
    }

    fun buildMultiRoutesLineGeoJsonString(
        routesByLineKey: Map<String, List<List<GeoPoint>>>,
    ): String {
        if (routesByLineKey.isEmpty()) return EMPTY_FEATURE_COLLECTION_JSON
        val sb = StringBuilder(8192)
        sb.append("""{"type":"FeatureCollection","features":[""")
        var writtenLines = 0
        for ((lineKey, lines) in routesByLineKey) {
            for (i in lines.indices) {
                val segment = lines[i]
                if (segment.size < 2) continue
                if (writtenLines > 0) sb.append(',')
                writtenLines++
                appendLineSegmentFeature(sb, segment, lineKey)
            }
        }
        sb.append("]}")
        return if (writtenLines > 0) sb.toString() else EMPTY_FEATURE_COLLECTION_JSON
    }

    private fun appendLineSegmentFeature(
        sb: StringBuilder,
        segment: List<GeoPoint>,
        lineKey: String?,
        goBack: String? = null,
        stopId: Int? = null,
        routeName: String? = null,
    ) {
        sb.append("""{"type":"Feature","geometry":{"type":"LineString","coordinates":[""")
        for (j in segment.indices) {
            if (j > 0) sb.append(',')
            val pt = segment[j]
            sb.append('[')
            appendFixed6(sb, pt.longitude())
            sb.append(',')
            appendFixed6(sb, pt.latitude())
            sb.append(']')
        }
        sb.append("""]},"properties":{""")
        var hasProp = false
        if (!lineKey.isNullOrBlank()) {
            sb.append(""""lineKey":"""")
            appendJsonEscaped(sb, lineKey)
            sb.append('"')
            hasProp = true
        }
        if (!goBack.isNullOrBlank()) {
            if (hasProp) sb.append(',')
            sb.append(""""goBack":"""")
            appendJsonEscaped(sb, goBack)
            sb.append('"')
            hasProp = true
        }
        if (stopId != null && stopId > 0) {
            if (hasProp) sb.append(',')
            sb.append(""""stopId":""").append(stopId)
            hasProp = true
        }
        if (!routeName.isNullOrBlank()) {
            if (hasProp) sb.append(',')
            sb.append(""""routeName":"""")
            appendJsonEscaped(sb, routeName)
            sb.append('"')
        }
        sb.append("}}")
    }

    fun buildStopsGeoJsonString(
        stops: List<BusStop>,
        etas: Map<Int, StopEtaInfo>,
        selectedStopId: Int?,
        shortEtaLabelProvider: (StopEtaInfo) -> String = { "" },
    ): String {
        if (stops.isEmpty()) return EMPTY_FEATURE_COLLECTION_JSON
        val sb = StringBuilder(stops.size * 140 + 64)
        sb.append("""{"type":"FeatureCollection","features":[""")
        for (i in stops.indices) {
            val stop = stops[i]
            val eta = etas[stop.id]
            val shortMapEta = eta?.let(shortEtaLabelProvider).orEmpty()
            val isSelected = if (stop.id == selectedStopId) 1 else 0
            val iconId = if (isSelected == 1) {
                MarkerImageIds.IMAGE_STATION_SELECTED
            } else {
                MarkerImageIds.IMAGE_STATION
            }

            if (i > 0) sb.append(',')
            sb.append("""{"type":"Feature","geometry":{"type":"Point","coordinates":[""")
            appendFixed6(sb, stop.longitude)
            sb.append(',')
            appendFixed6(sb, stop.latitude)
            sb.append("""]},"properties":{"stopId":""")
            sb.append(stop.id)
            sb.append(""","stopIcon":"""")
            appendJsonEscaped(sb, iconId)
            sb.append("""","stopLabel":"""")
            sb.append(stop.seqNo).append(". ")
            appendJsonEscaped(sb, stop.nameZh)
            if (shortMapEta.isNotBlank()) {
                sb.append(" · ")
                appendJsonEscaped(sb, shortMapEta)
            }
            sb.append("""","stopSelected":""")
            sb.append(isSelected)
            sb.append("}}")
        }
        sb.append("]}")
        return sb.toString()
    }

    fun buildStopClustersGeoJsonString(
        overlay: SelectedStopGroupOverlay,
    ): String {
        val clusters = overlay.clusters
        if (clusters.isEmpty()) return EMPTY_FEATURE_COLLECTION_JSON
        val sb = StringBuilder(clusters.size * 160 + 64)
        sb.append("""{"type":"FeatureCollection","features":[""")
        val multiClusters = clusters.size > 1
        for (i in clusters.indices) {
            val cluster = clusters[i]
            val isSelected = cluster.code == overlay.selectedClusterCode
            val iconId = MarkerImageIds.stopClusterImageId(cluster.code, isSelected)
            val repStopId = cluster.stopIds.firstOrNull() ?: 0

            if (i > 0) sb.append(',')
            sb.append("""{"type":"Feature","geometry":{"type":"Point","coordinates":[""")
            appendFixed6(sb, cluster.longitude)
            sb.append(',')
            appendFixed6(sb, cluster.latitude)
            sb.append("""]},"properties":{"stopId":""")
            sb.append(repStopId)
            sb.append(""","clusterCode":"""")
            appendJsonEscaped(sb, cluster.code)
            sb.append("""","stopIcon":"""")
            appendJsonEscaped(sb, iconId)
            sb.append("""","stopLabel":"""")
            if (multiClusters) {
                appendJsonEscaped(sb, "${cluster.code} · ${cluster.nameZh}")
            } else {
                appendJsonEscaped(sb, cluster.nameZh)
            }
            sb.append("""","stopSelected":""")
            sb.append(if (isSelected) 1 else 0)
            sb.append("}}")
        }
        sb.append("]}")
        return sb.toString()
    }

    fun buildOppositeStopsGeoJsonString(
        stops: List<BusStop>,
    ): String {
        if (stops.isEmpty()) return EMPTY_FEATURE_COLLECTION_JSON
        val sb = StringBuilder(stops.size * 64 + 64)
        sb.append("""{"type":"FeatureCollection","features":[""")
        for (i in stops.indices) {
            val stop = stops[i]
            if (i > 0) sb.append(',')
            sb.append("""{"type":"Feature","geometry":{"type":"Point","coordinates":[""")
            appendFixed6(sb, stop.longitude)
            sb.append(',')
            appendFixed6(sb, stop.latitude)
            sb.append("""]},"properties":{"stopId":""")
            sb.append(stop.id)
            sb.append("}}")
        }
        sb.append("]}")
        return sb.toString()
    }

    fun buildYouBikeGeoJsonString(
        stations: List<YouBikeStation>,
        selectedStationNo: String?,
        isDarkTheme: Boolean = false,
    ): String {
        return buildYouBikeGeoJsonForViewport(
            stations = stations,
            selectedStationNo = selectedStationNo,
            isDarkTheme = isDarkTheme,
            viewport = null,
        ).first
    }

    fun buildYouBikeGeoJsonForViewport(
        stations: List<YouBikeStation>,
        selectedStationNo: String?,
        isDarkTheme: Boolean = false,
        viewport: CameraViewport? = null,
    ): Pair<String, List<YouBikeStation>> {
        if (stations.isEmpty()) return EMPTY_FEATURE_COLLECTION_JSON to emptyList()
        val onlySelected = viewport != null && viewport.zoom < CameraViewport.YOUBIKE_MIN_RENDER_ZOOM
        if (onlySelected && selectedStationNo.isNullOrBlank()) {
            return EMPTY_FEATURE_COLLECTION_JSON to emptyList()
        }

        val rendered = ArrayList<YouBikeStation>(minOf(stations.size, 256))
        val sb = StringBuilder(minOf(stations.size, 256) * 200 + 64)
        sb.append("""{"type":"FeatureCollection","features":[""")
        var written = 0
        for (i in stations.indices) {
            val st = stations[i]
            val isSel = st.stationNo == selectedStationNo
            if (onlySelected && !isSel) continue
            if (!isSel && viewport != null && !viewport.containsWithYouBikeOverscan(st.latitude, st.longitude)) {
                continue
            }
            rendered.add(st)
            val elcCount = if (st.isActive) st.electricBikes.coerceIn(0, 99) else 0
            if (written > 0) sb.append(',')
            written++
            sb.append("""{"type":"Feature","geometry":{"type":"Point","coordinates":[""")
            appendFixed6(sb, st.longitude)
            sb.append(',')
            appendFixed6(sb, st.latitude)
            sb.append("""]},"properties":{"stationNo":"""")
            appendJsonEscaped(sb, st.stationNo)
            sb.append("""","ybIcon":"""")
            appendJsonEscaped(sb, st.templateImageId(selected = isSel, isDarkTheme = isDarkTheme))
            sb.append("""","ybOrd":"""")
            if (st.isActive) sb.append(st.ordinaryBikes.coerceIn(0, 99)) else sb.append('-')
            sb.append("""","ybSpc":"""")
            if (st.isActive) sb.append(st.emptySpaces.coerceIn(0, 99)) else sb.append('-')
            sb.append("""","ybElc":"""")
            sb.append(elcCount)
            sb.append("""","ybHasElc":""")
            sb.append(if (elcCount > 0) 1 else 0)
            sb.append(""","ybSelected":""")
            sb.append(if (isSel) 1 else 0)
            sb.append("}}")
        }
        sb.append("]}")
        return if (written > 0) {
            sb.toString() to rendered
        } else {
            EMPTY_FEATURE_COLLECTION_JSON to emptyList()
        }
    }

    fun buildAllBusStopsGeoJsonForViewport(
        clusters: List<MapBusStopCluster>,
        excludeStopNameZh: String? = null,
        viewport: CameraViewport? = null,
    ): String {
        if (clusters.isEmpty()) return EMPTY_FEATURE_COLLECTION_JSON
        if (viewport != null && viewport.zoom < CameraViewport.BUS_STOPS_MIN_RENDER_ZOOM) {
            return EMPTY_FEATURE_COLLECTION_JSON
        }
        val sb = StringBuilder(minOf(clusters.size, 256) * 160 + 64)
        sb.append("""{"type":"FeatureCollection","features":[""")
        var written = 0
        for (i in clusters.indices) {
            val cluster = clusters[i]
            if (!excludeStopNameZh.isNullOrEmpty() && cluster.stopNameZh == excludeStopNameZh) {
                continue
            }
            if (viewport != null && !viewport.containsWithBusStopsOverscan(
                    cluster.latitude,
                    cluster.longitude
                )
            ) {
                continue
            }
            val iconId = if (cluster.hasMultipleClusters) {
                MarkerImageIds.stopClusterImageId(cluster.clusterCode, selected = false)
            } else {
                MarkerImageIds.IMAGE_STATION
            }
            if (written > 0) sb.append(',')
            written++
            sb.append("""{"type":"Feature","geometry":{"type":"Point","coordinates":[""")
            appendFixed6(sb, cluster.longitude)
            sb.append(',')
            appendFixed6(sb, cluster.latitude)
            sb.append("""]},"properties":{"stopId":""")
            sb.append(cluster.representativeStopId)
            sb.append(""","stopName":"""")
            appendJsonEscaped(sb, cluster.stopNameZh)
            sb.append("""","clusterCode":"""")
            appendJsonEscaped(sb, cluster.clusterCode)
            sb.append("""","stopIcon":"""")
            appendJsonEscaped(sb, iconId)
            sb.append("""","stopLabel":"""")
            if (cluster.hasMultipleClusters) {
                appendJsonEscaped(sb, "${cluster.clusterCode} · ${cluster.stopNameZh}")
            } else {
                appendJsonEscaped(sb, cluster.stopNameZh)
            }
            sb.append(""""}}""")
        }
        sb.append("]}")
        return if (written > 0) sb.toString() else EMPTY_FEATURE_COLLECTION_JSON
    }
}
