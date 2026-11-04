package com.example.taipeibus.data.util

import org.maplibre.geojson.Point

object WktParser {

    /**
     * Parses WKT `LINESTRING (...)` and `MULTILINESTRING ((...), (...))` strings into
     * lists of MapLibre GeoJSON [Point] polylines without regex or split allocations.
     */
    fun parseWktLines(wkt: String): List<List<Point>> {
        val trimmed = wkt.trim()
        val firstParen = trimmed.indexOf('(')
        val lastParen = trimmed.lastIndexOf(')')
        if (firstParen < 0 || lastParen <= firstParen) return emptyList()

        val body = trimmed.substring(firstParen + 1, lastParen).trim()
        if (body.isEmpty()) return emptyList()

        return if (body.startsWith("(")) {
            val segments = ArrayList<List<Point>>()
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

    private fun parseCoordinateList(seq: String): List<Point> {
        val points = ArrayList<Point>(128)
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
                    if (lon != null && lat != null) {
                        points.add(Point.fromLngLat(lon, lat))
                    }
                }
            }
            idx = if (comma < 0) len else comma + 1
        }
        return points
    }
}
