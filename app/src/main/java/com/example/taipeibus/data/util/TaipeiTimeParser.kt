package com.example.taipeibus.data.util

object TaipeiTimeParser {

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
