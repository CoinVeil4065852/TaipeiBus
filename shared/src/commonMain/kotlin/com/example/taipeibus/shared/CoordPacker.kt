package com.example.taipeibus.shared

import com.example.taipeibus.proto.v1.EncodedPolyline
import kotlin.math.roundToInt

/**
 * Pure-Kotlin coordinate packing, delta polyline encoding/decoding, and Asia/Taipei
 * timestamp parsing/formatting shared between `:backend` and `:app`.
 */
object CoordPacker {

    const val COORD_SCALE = 1_000_000.0
    const val INV_COORD_SCALE = 1e-6

    fun toE6(coord: Double): Int = (coord * COORD_SCALE).roundToInt()

    fun fromE6(e6: Int): Double = e6 * INV_COORD_SCALE

    fun encodePolyline(latLonPairs: List<Pair<Double, Double>>): EncodedPolyline {
        if (latLonPairs.isEmpty()) return EncodedPolyline()
        val dLat = ArrayList<Int>(latLonPairs.size)
        val dLon = ArrayList<Int>(latLonPairs.size)
        var prevLat = 0
        var prevLon = 0
        for (i in latLonPairs.indices) {
            val (lat, lon) = latLonPairs[i]
            val latE6 = toE6(lat)
            val lonE6 = toE6(lon)
            if (i == 0) {
                dLat.add(latE6)
                dLon.add(lonE6)
            } else {
                dLat.add(latE6 - prevLat)
                dLon.add(lonE6 - prevLon)
            }
            prevLat = latE6
            prevLon = lonE6
        }
        return EncodedPolyline(
            delta_lat_e6 = dLat,
            delta_lon_e6 = dLon,
        )
    }

    inline fun <T> decodePolyline(
        polyline: EncodedPolyline,
        factory: (lat: Double, lon: Double) -> T,
    ): List<T> {
        val dLat = polyline.delta_lat_e6
        val dLon = polyline.delta_lon_e6
        val size = minOf(dLat.size, dLon.size)
        if (size == 0) return emptyList()
        val out = ArrayList<T>(size)
        var latE6 = 0
        var lonE6 = 0
        for (i in 0 until size) {
            latE6 += dLat[i]
            lonE6 += dLon[i]
            out.add(factory(fromE6(latE6), fromE6(lonE6)))
        }
        return out
    }
}

object TaipeiTimeUtils {

    private const val TAIPEI_UTC_OFFSET_MS = 8L * 3600_000L

    /**
     * Parses Data.Taipei timestamp strings ("yyyy-MM-dd HH:mm:ss" or "yyyy/MM/dd HH:mm:ss")
     * in Asia/Taipei (UTC+08:00) into epoch milliseconds without SimpleDateFormat allocations.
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

    /**
     * Formats an epoch-millisecond timestamp into "yyyy-MM-dd HH:mm:ss" in Asia/Taipei (UTC+08:00).
     */
    fun formatTaipeiDataTime(epochMillis: Long): String {
        val localSeconds = (epochMillis + TAIPEI_UTC_OFFSET_MS).floorDiv(1000L)
        val days = localSeconds.floorDiv(86_400L)
        val secOfDay = localSeconds.mod(86_400L).toInt()
        val hour = secOfDay / 3600
        val minute = (secOfDay % 3600) / 60
        val second = secOfDay % 60
        val (year, month, day) = civilFromDays(days)
        val sb = StringBuilder(19)
        appendPadded(sb, year, 4)
        sb.append('-')
        appendPadded(sb, month, 2)
        sb.append('-')
        appendPadded(sb, day, 2)
        sb.append(' ')
        appendPadded(sb, hour, 2)
        sb.append(':')
        appendPadded(sb, minute, 2)
        sb.append(':')
        appendPadded(sb, second, 2)
        return sb.toString()
    }

    /**
     * Returns the UTC epoch-millisecond timestamp for 00:00:00 of the Asia/Taipei (UTC+08:00)
     * calendar day containing [epochMillis].
     */
    fun taipeiDayStartMillis(epochMillis: Long): Long {
        val localMs = epochMillis + TAIPEI_UTC_OFFSET_MS
        val dayIndex = localMs.floorDiv(86_400_000L)
        return dayIndex * 86_400_000L - TAIPEI_UTC_OFFSET_MS
    }

    /**
     * Formats an epoch-millisecond timestamp into "MM/DD" in Asia/Taipei (UTC+08:00).
     */
    fun formatTaipeiMonthDay(epochMillis: Long): String {
        val localSeconds = (epochMillis + TAIPEI_UTC_OFFSET_MS).floorDiv(1000L)
        val days = localSeconds.floorDiv(86_400L)
        val (_, month, day) = civilFromDays(days)
        val sb = StringBuilder(5)
        appendPadded(sb, month, 2)
        sb.append('/')
        appendPadded(sb, day, 2)
        return sb.toString()
    }

    /**
     * Formats an epoch-millisecond timestamp into "MM/DD HH:mm:ss" in Asia/Taipei (UTC+08:00).
     */
    fun formatTaipeiMonthDayTime(epochMillis: Long): String {
        val localSeconds = (epochMillis + TAIPEI_UTC_OFFSET_MS).floorDiv(1000L)
        val days = localSeconds.floorDiv(86_400L)
        val secOfDay = localSeconds.mod(86_400L).toInt()
        val hour = secOfDay / 3600
        val minute = (secOfDay % 3600) / 60
        val second = secOfDay % 60
        val (_, month, day) = civilFromDays(days)
        val sb = StringBuilder(14)
        appendPadded(sb, month, 2)
        sb.append('/')
        appendPadded(sb, day, 2)
        sb.append(' ')
        appendPadded(sb, hour, 2)
        sb.append(':')
        appendPadded(sb, minute, 2)
        sb.append(':')
        appendPadded(sb, second, 2)
        return sb.toString()
    }

    /**
     * Normalizes a Taiwan bus license plate for case/separator-insensitive matching.
     */
    fun normalizePlate(raw: String): String {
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

    private fun appendPadded(sb: StringBuilder, value: Int, width: Int) {
        val s = value.toString()
        for (i in s.length until width) sb.append('0')
        sb.append(s)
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

    private fun civilFromDays(zIn: Long): Triple<Int, Int, Int> {
        val z = zIn + 719468L
        val era = if (z >= 0) z / 146097L else (z - 146096L) / 146097L
        val doe = z - era * 146097L
        val yoe = (doe - doe / 1460L + doe / 36524L - doe / 146096L) / 365L
        val y = yoe + era * 400L
        val doy = doe - (365L * yoe + yoe / 4L - yoe / 100L)
        val mp = (5L * doy + 2L) / 153L
        val d = (doy - (153L * mp + 2L) / 5L + 1L).toInt()
        val m = (mp + if (mp < 10L) 3L else -9L).toInt()
        val finalYear = (y + if (m <= 2) 1L else 0L).toInt()
        return Triple(finalYear, m, d)
    }
}
