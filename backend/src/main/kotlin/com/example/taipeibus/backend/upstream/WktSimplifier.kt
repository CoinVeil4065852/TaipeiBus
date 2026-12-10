package com.example.taipeibus.backend.upstream

import com.example.taipeibus.proto.v1.EncodedPolyline
import com.example.taipeibus.shared.CoordPacker
import kotlin.math.hypot

data class LatLon(val lat: Double, val lon: Double)

object WktSimplifier {

    /**
     * Default Douglas-Peucker tolerance in degrees (~4.4 meters at Taipei latitude).
     * Eliminates dense redundant vertices while keeping curves crisp on street-level zoom.
     */
    const val DEFAULT_EPSILON_DEG = 0.00004

    fun parseWktLines(wkt: String): List<List<LatLon>> {
        val trimmed = wkt.trim()
        val firstParen = trimmed.indexOf('(')
        val lastParen = trimmed.lastIndexOf(')')
        if (firstParen < 0 || lastParen <= firstParen) return emptyList()

        val body = trimmed.substring(firstParen + 1, lastParen).trim()
        if (body.isEmpty()) return emptyList()

        return if (body.startsWith("(")) {
            val segments = ArrayList<List<LatLon>>()
            var depth = 0
            var segStart = -1
            for (i in body.indices) {
                when (body[i]) {
                    '(' -> {
                        if (depth == 0) segStart = i + 1
                        depth++
                    }
                    ')' -> {
                        depth--
                        if (depth == 0 && segStart >= 0) {
                            val pts = parseCoordinateList(body.substring(segStart, i))
                            if (pts.size >= 2) segments.add(pts)
                            segStart = -1
                        }
                    }
                }
            }
            segments
        } else {
            val pts = parseCoordinateList(body)
            if (pts.size >= 2) listOf(pts) else emptyList()
        }
    }

    fun simplify(
        points: List<LatLon>,
        epsilon: Double = DEFAULT_EPSILON_DEG,
    ): List<LatLon> {
        if (points.size <= 2 || epsilon <= 0.0) return points
        val keep = BooleanArray(points.size)
        keep[0] = true
        keep[points.size - 1] = true

        // Iterative Douglas-Peucker to avoid stack overflow on very long polylines
        val stack = ArrayDeque<Pair<Int, Int>>()
        stack.addLast(0 to points.size - 1)
        while (stack.isNotEmpty()) {
            val (start, end) = stack.removeLast()
            if (end - start <= 1) continue
            val a = points[start]
            val b = points[end]
            var maxDist = -1.0
            var maxIdx = -1
            for (i in (start + 1) until end) {
                val d = perpendicularDistance(points[i], a, b)
                if (d > maxDist) {
                    maxDist = d
                    maxIdx = i
                }
            }
            if (maxDist > epsilon && maxIdx != -1) {
                keep[maxIdx] = true
                stack.addLast(start to maxIdx)
                stack.addLast(maxIdx to end)
            }
        }

        val out = ArrayList<LatLon>(points.size)
        for (i in points.indices) {
            if (keep[i]) out.add(points[i])
        }
        return out
    }

    fun parseSimplifyAndEncode(
        wkt: String,
        epsilon: Double = DEFAULT_EPSILON_DEG,
    ): List<EncodedPolyline> {
        val rawLines = parseWktLines(wkt)
        if (rawLines.isEmpty()) return emptyList()
        val encoded = ArrayList<EncodedPolyline>(rawLines.size)
        for (line in rawLines) {
            val simplified = simplify(line, epsilon)
            if (simplified.size >= 2) {
                encoded.add(
                    CoordPacker.encodePolyline(simplified.map { it.lat to it.lon }),
                )
            }
        }
        return encoded
    }

    private fun perpendicularDistance(p: LatLon, a: LatLon, b: LatLon): Double {
        val dx = b.lon - a.lon
        val dy = b.lat - a.lat
        if (dx == 0.0 && dy == 0.0) {
            return hypot(p.lon - a.lon, p.lat - a.lat)
        }
        val t = (((p.lon - a.lon) * dx) + ((p.lat - a.lat) * dy)) / (dx * dx + dy * dy)
        val clampedT = t.coerceIn(0.0, 1.0)
        val projLon = a.lon + clampedT * dx
        val projLat = a.lat + clampedT * dy
        return hypot(p.lon - projLon, p.lat - projLat)
    }

    private fun parseCoordinateList(seq: String): List<LatLon> {
        val points = ArrayList<LatLon>(128)
        var idx = 0
        val len = seq.length
        while (idx < len) {
            val comma = seq.indexOf(',', idx)
            val tokenEnd = if (comma < 0) len else comma
            var s = idx
            while (s < tokenEnd && seq[s].isWhitespace()) s++
            var e = tokenEnd
            while (e > s && seq[e - 1].isWhitespace()) e--
            if (e > s) {
                var mid = s
                while (mid < e && !seq[mid].isWhitespace()) mid++
                if (mid < e) {
                    val lonStr = seq.substring(s, mid)
                    var latStart = mid
                    while (latStart < e && seq[latStart].isWhitespace()) latStart++
                    val latStr = seq.substring(latStart, e)
                    val lon = lonStr.toDoubleOrNull()
                    val lat = latStr.toDoubleOrNull()
                    if (lon != null && lat != null && lon.isFinite() && lat.isFinite()) {
                        points.add(LatLon(lat = lat, lon = lon))
                    }
                }
            }
            idx = if (comma < 0) len else comma + 1
        }
        return points
    }
}
