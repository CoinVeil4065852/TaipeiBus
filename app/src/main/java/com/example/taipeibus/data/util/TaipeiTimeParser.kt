package com.example.taipeibus.data.util

import com.example.taipeibus.shared.TaipeiTimeUtils

object TaipeiTimeParser {

    fun parseTaipeiDataTimeMillis(raw: String): Long? =
        TaipeiTimeUtils.parseTaipeiDataTimeMillis(raw)

    fun formatTaipeiDataTime(epochMillis: Long): String =
        TaipeiTimeUtils.formatTaipeiDataTime(epochMillis)
}
