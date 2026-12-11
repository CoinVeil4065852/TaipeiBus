package com.example.taipeibus.data

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

data class MetroGeoJsonBundle(
    val linesGeoJson: String,
    val structuresGeoJson: String,
    val stationsGeoJson: String,
    val exitsGeoJson: String,
    val exitBadges: Set<String> = emptySet(),
)

data class RawMetroRoute(
    val name: String,
    val colorHex: String,
    val segments: List<List<Pair<Double, Double>>>,
)

data class RawMetroStation(
    val name: String,
    val lon: Double,
    val lat: Double,
)

data class RawMetroExit(
    val fullName: String,
    val badge: String,
    val lon: Double,
    val lat: Double,
)

object MetroGeoJsonBuilder {
    private const val METERS_PER_DEG_LAT = 110_750.0
    private const val METERS_PER_DEG_LON_TAIPEI = 100_650.0
    private const val DEG_TO_RAD = PI / 180.0

    fun resolveMetroLineColorHex(routeName: String): String {
        return when {
            routeName.contains("新北投") -> "#FD92A3"
            routeName.contains("淡水") || routeName.contains("信義") -> "#E3002C"
            routeName.contains("板橋") || routeName.contains("南港") || routeName.contains("土城") -> "#0070BD"
            routeName.contains("碧潭") -> "#CFDB00"
            routeName.contains("松山") || routeName.contains("新店") || routeName.contains("小南門") -> "#008659"
            routeName.contains("中和") || routeName.contains("新莊") || routeName.contains("蘆洲") -> "#F8B61C"
            routeName.contains("木柵") || routeName.contains("內湖") || routeName.contains("文湖") -> "#C48C31"
            routeName.contains("環狀") -> "#FFDB00"
            routeName.contains("機場") -> "#8246AF"
            else -> "#0070BD"
        }
    }

    fun normalizeExitBadge(rawBadge: String, fullName: String): String {
        val cleaned = rawBadge.trim().removePrefix("出口").trim()
        if (cleaned.isNotEmpty() && cleaned != "0") {
            return cleaned
        }
        val suffix = fullName.substringAfter("出口", "").trim()
        if (suffix.isNotEmpty() && suffix != "0") {
            return suffix
        }
        return "出"
    }

    fun buildBundle(
        routes: List<RawMetroRoute>,
        stations: List<RawMetroStation>,
        exits: List<RawMetroExit>,
    ): MetroGeoJsonBundle {
        val uniqueStations = LinkedHashMap<String, RawMetroStation>(stations.size)
        for (st in stations) {
            val normKey = normalizeStationKey(st.name)
            if (!uniqueStations.containsKey(normKey)) {
                val displayName = if (st.name.endsWith("站") || st.name.endsWith(")")) {
                    st.name
                } else {
                    "${st.name}站"
                }
                uniqueStations[normKey] = st.copy(name = displayName)
            }
        }
        val dedupedStations = uniqueStations.values.toList()

        val linesJson = buildLinesGeoJson(routes)
        val stationsAndStructures = buildStationsAndStructuresGeoJson(
            stations = dedupedStations,
            routes = routes,
            exits = exits,
        )
        val exitsJson = buildExitsGeoJson(exits)
        val exitBadges = exits.mapTo(LinkedHashSet()) { it.badge }

        return MetroGeoJsonBundle(
            linesGeoJson = linesJson,
            structuresGeoJson = stationsAndStructures.second,
            stationsGeoJson = stationsAndStructures.first,
            exitsGeoJson = exitsJson,
            exitBadges = exitBadges,
        )
    }

    private fun normalizeStationKey(rawName: String): String {
        return rawName.trim()
            .replace('臺', '台')
            .replace("101/世貿", "101")
            .replace("世貿101", "101")
            .replace("市公所", "區公所")
            .replace("先嗇站", "先嗇宮站")
            .removeSuffix("站")
    }

    private fun extractExitStationKey(exitFullName: String): String {
        val beforeExit = exitFullName.substringBefore("出口").trim()
        return normalizeStationKey(beforeExit)
    }

    private fun buildLinesGeoJson(routes: List<RawMetroRoute>): String {
        val sb = StringBuilder(routes.size * 1024 + 64)
        sb.append("{\"type\":\"FeatureCollection\",\"features\":[")
        var firstFeature = true
        for (route in routes) {
            for (seg in route.segments) {
                if (seg.size < 2) continue
                if (!firstFeature) sb.append(',')
                firstFeature = false
                sb.append("{\"type\":\"Feature\",\"geometry\":{\"type\":\"LineString\",\"coordinates\":[")
                for (i in seg.indices) {
                    if (i > 0) sb.append(',')
                    val (lon, lat) = seg[i]
                    sb.append('[').appendCoord(lon).append(',').appendCoord(lat).append(']')
                }
                sb.append("]},\"properties\":{\"name\":\"")
                sb.appendEscaped(route.name)
                sb.append("\",\"color\":\"").append(route.colorHex).append("\"}}")
            }
        }
        sb.append("]}")
        return sb.toString()
    }

    private fun buildStationsAndStructuresGeoJson(
        stations: List<RawMetroStation>,
        routes: List<RawMetroRoute>,
        exits: List<RawMetroExit>,
    ): Pair<String, String> {
        val exitsByStationKey = HashMap<String, MutableList<RawMetroExit>>(128)
        for (ex in exits) {
            val key = extractExitStationKey(ex.fullName)
            if (key.isNotEmpty()) {
                exitsByStationKey.getOrPut(key) { ArrayList(6) }.add(ex)
            }
        }

        val stationsSb = StringBuilder(stations.size * 180 + 64)
        stationsSb.append("{\"type\":\"FeatureCollection\",\"features\":[")

        val structuresSb = StringBuilder(stations.size * 620 + 64)
        structuresSb.append("{\"type\":\"FeatureCollection\",\"features\":[")
        var firstStructure = true

        for (idx in stations.indices) {
            val st = stations[idx]
            val stKey = normalizeStationKey(st.name)
            val (lineColor, tangentUnit) = findNearestLineColorAndTangent(st.lon, st.lat, routes)

            if (idx > 0) stationsSb.append(',')
            stationsSb.append("{\"type\":\"Feature\",\"geometry\":{\"type\":\"Point\",\"coordinates\":[")
                .appendCoord(st.lon).append(',').appendCoord(st.lat)
                .append("]},\"properties\":{\"name\":\"")
                .appendEscaped(st.name)
                .append("\",\"color\":\"").append(lineColor).append("\"}}")

            val matchedExits = exitsByStationKey[stKey]
                .orEmpty()
                .filter { ex ->
                    val dxM = (ex.lon - st.lon) * METERS_PER_DEG_LON_TAIPEI
                    val dyM = (ex.lat - st.lat) * METERS_PER_DEG_LAT
                    hypot(dxM, dyM) <= 380.0
                }

            for (ex in matchedExits) {
                val corridorPoly = buildBufferedCorridorPolygon(
                    lon1 = st.lon,
                    lat1 = st.lat,
                    lon2 = ex.lon,
                    lat2 = ex.lat,
                    halfWidthMeters = 4.2,
                )
                if (corridorPoly != null) {
                    if (!firstStructure) structuresSb.append(',')
                    firstStructure = false
                    appendPolygonFeature(
                        sb = structuresSb,
                        ring = corridorPoly,
                        kind = "corridor",
                        colorHex = lineColor,
                        name = st.name,
                    )
                }
            }

            val (ux, uy) = tangentUnit
            val vx = -uy
            val vy = ux
            var minAlong = -46.0
            var maxAlong = 46.0
            var minAcross = -13.5
            var maxAcross = 13.5

            for (ex in matchedExits) {
                val dxM = (ex.lon - st.lon) * METERS_PER_DEG_LON_TAIPEI
                val dyM = (ex.lat - st.lat) * METERS_PER_DEG_LAT
                val projAlong = dxM * ux + dyM * uy
                val projAcross = dxM * vx + dyM * vy
                minAlong = min(minAlong, (projAlong * 0.55).coerceAtLeast(-95.0))
                maxAlong = max(maxAlong, (projAlong * 0.55).coerceAtMost(95.0))
                minAcross = min(minAcross, (projAcross * 0.38).coerceAtLeast(-24.0))
                maxAcross = max(maxAcross, (projAcross * 0.38).coerceAtMost(24.0))
            }

            val concourseRing = buildOrientedBoxRing(
                centerLon = st.lon,
                centerLat = st.lat,
                ux = ux,
                uy = uy,
                vx = vx,
                vy = vy,
                minAlong = minAlong,
                maxAlong = maxAlong,
                minAcross = minAcross,
                maxAcross = maxAcross,
            )
            if (!firstStructure) structuresSb.append(',')
            firstStructure = false
            appendPolygonFeature(
                sb = structuresSb,
                ring = concourseRing,
                kind = "concourse",
                colorHex = lineColor,
                name = st.name,
            )
        }

        stationsSb.append("]}")
        structuresSb.append("]}")
        return stationsSb.toString() to structuresSb.toString()
    }

    private fun findNearestLineColorAndTangent(
        lon: Double,
        lat: Double,
        routes: List<RawMetroRoute>,
    ): Pair<String, Pair<Double, Double>> {
        var bestDistSq = Double.MAX_VALUE
        var bestColor = "#0070BD"
        var bestUx = 1.0
        var bestUy = 0.0

        for (route in routes) {
            for (seg in route.segments) {
                for (i in 0 until seg.size - 1) {
                    val (x1, y1) = seg[i]
                    val (x2, y2) = seg[i + 1]
                    val dx = (x2 - x1) * METERS_PER_DEG_LON_TAIPEI
                    val dy = (y2 - y1) * METERS_PER_DEG_LAT
                    val lenSq = dx * dx + dy * dy
                    val px = (lon - x1) * METERS_PER_DEG_LON_TAIPEI
                    val py = (lat - y1) * METERS_PER_DEG_LAT
                    val t =
                        if (lenSq > 1e-3) ((px * dx + py * dy) / lenSq).coerceIn(0.0, 1.0) else 0.0
                    val cx = t * dx
                    val cy = t * dy
                    val distSq = (px - cx) * (px - cx) + (py - cy) * (py - cy)
                    if (distSq < bestDistSq) {
                        bestDistSq = distSq
                        bestColor = route.colorHex
                        val len = hypot(dx, dy)
                        if (len > 0.5) {
                            bestUx = dx / len
                            bestUy = dy / len
                        }
                    }
                }
            }
        }
        return bestColor to (bestUx to bestUy)
    }

    private fun buildBufferedCorridorPolygon(
        lon1: Double,
        lat1: Double,
        lon2: Double,
        lat2: Double,
        halfWidthMeters: Double,
    ): List<Pair<Double, Double>>? {
        val dxM = (lon2 - lon1) * METERS_PER_DEG_LON_TAIPEI
        val dyM = (lat2 - lat1) * METERS_PER_DEG_LAT
        val len = hypot(dxM, dyM)
        if (len < 6.0) return null
        val ux = dxM / len
        val uy = dyM / len
        val nx = -uy * halfWidthMeters
        val ny = ux * halfWidthMeters

        fun offsetPt(
            baseLon: Double,
            baseLat: Double,
            offXM: Double,
            offYM: Double,
        ): Pair<Double, Double> {
            return (baseLon + offXM / METERS_PER_DEG_LON_TAIPEI) to (baseLat + offYM / METERS_PER_DEG_LAT)
        }

        val p1 = offsetPt(lon1, lat1, nx, ny)
        val p2 = offsetPt(lon2, lat2, nx, ny)
        val p3 = offsetPt(lon2, lat2, -nx, -ny)
        val p4 = offsetPt(lon1, lat1, -nx, -ny)
        return listOf(p1, p2, p3, p4, p1)
    }

    private fun buildOrientedBoxRing(
        centerLon: Double,
        centerLat: Double,
        ux: Double,
        uy: Double,
        vx: Double,
        vy: Double,
        minAlong: Double,
        maxAlong: Double,
        minAcross: Double,
        maxAcross: Double,
    ): List<Pair<Double, Double>> {
        fun corner(along: Double, across: Double): Pair<Double, Double> {
            val eastM = along * ux + across * vx
            val northM = along * uy + across * vy
            val metersPerLon = 111_320.0 * cos(centerLat * DEG_TO_RAD)
            return (centerLon + eastM / metersPerLon) to (centerLat + northM / METERS_PER_DEG_LAT)
        }

        val c1 = corner(minAlong, minAcross)
        val c2 = corner(maxAlong, minAcross)
        val c3 = corner(maxAlong, maxAcross)
        val c4 = corner(minAlong, maxAcross)
        return listOf(c1, c2, c3, c4, c1)
    }

    private fun appendPolygonFeature(
        sb: StringBuilder,
        ring: List<Pair<Double, Double>>,
        kind: String,
        colorHex: String,
        name: String,
    ) {
        sb.append("{\"type\":\"Feature\",\"geometry\":{\"type\":\"Polygon\",\"coordinates\":[[")
        for (i in ring.indices) {
            if (i > 0) sb.append(',')
            val (lon, lat) = ring[i]
            sb.append('[').appendCoord(lon).append(',').appendCoord(lat).append(']')
        }
        sb.append("]]},\"properties\":{\"kind\":\"").append(kind)
            .append("\",\"color\":\"").append(colorHex)
            .append("\",\"name\":\"")
        sb.appendEscaped(name)
        sb.append("\"}}")
    }

    private fun buildExitsGeoJson(exits: List<RawMetroExit>): String {
        val sb = StringBuilder(exits.size * 180 + 64)
        sb.append("{\"type\":\"FeatureCollection\",\"features\":[")
        for (i in exits.indices) {
            if (i > 0) sb.append(',')
            val ex = exits[i]
            sb.append("{\"type\":\"Feature\",\"geometry\":{\"type\":\"Point\",\"coordinates\":[")
                .appendCoord(ex.lon).append(',').appendCoord(ex.lat)
                .append("]},\"properties\":{\"badge\":\"")
            sb.appendEscaped(ex.badge)
            sb.append("\",\"name\":\"")
            sb.appendEscaped(ex.fullName)
            sb.append("\"}}")
        }
        sb.append("]}")
        return sb.toString()
    }

    fun appendFixed5(sb: StringBuilder, value: Double) {
        if (!value.isFinite()) {
            sb.append("0.00000")
            return
        }
        var scaled = (value * 100_000.0).roundToLong()
        if (scaled < 0L) {
            sb.append('-')
            scaled = -scaled
        }
        val intPart = scaled / 100_000L
        val fracPart = scaled % 100_000L
        sb.append(intPart).append('.')
        when {
            fracPart < 10L -> sb.append("0000")
            fracPart < 100L -> sb.append("000")
            fracPart < 1_000L -> sb.append("00")
            fracPart < 10_000L -> sb.append('0')
        }
        sb.append(fracPart)
    }

    private fun StringBuilder.appendCoord(value: Double): StringBuilder {
        appendFixed5(this, value)
        return this
    }

    private fun StringBuilder.appendEscaped(raw: String): StringBuilder {
        for (ch in raw) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(ch)
            }
        }
        return this
    }
}
