package com.example.taipeibus.shared

/**
 * Shared encoder/decoder and city display-name mapping for YouBike 2.0 `area_code` values across
 * Taiwan. Every YouBike 2.0 `area_code` is a 2-character hexadecimal byte (`"00"`..`"FF"`), so
 * mapping it via base-16 keeps proto `uint32 area_code_num` 100% wire-compatible with existing
 * `"00" -> 0` (Taipei) and `"05" -> 5` (New Taipei) records.
 */
object TaiwanYouBikeAreas {
    private val HEX_DIGITS = "0123456789ABCDEF"

    private val CITY_NAMES_TW: Map<String, String> = mapOf(
        "00" to "臺北市",
        "01" to "臺中市",
        "05" to "新北市",
        "07" to "桃園市",
        "08" to "嘉義市",
        "09" to "新竹市",
        "0A" to "苗栗縣",
        "0B" to "新竹縣",
        "10" to "新竹科學園區",
        "11" to "嘉義縣",
        "12" to "高雄市",
        "13" to "臺南市",
        "14" to "屏東縣",
        "15" to "臺東縣",
    )

    val KNOWN_AREA_CODES: Set<String> = CITY_NAMES_TW.keys

    fun encodeAreaCode(areaCode: String): Int? {
        val normalized = areaCode.trim().uppercase()
        if (normalized.isEmpty()) return null
        val parsed = normalized.toIntOrNull(16) ?: return null
        return if (parsed in 0..0xFF) parsed else null
    }

    fun decodeAreaCode(areaCodeNum: Int): String {
        val clamped = areaCodeNum.coerceIn(0, 0xFF)
        return "${HEX_DIGITS[clamped ushr 4]}${HEX_DIGITS[clamped and 0x0F]}"
    }

    fun cityNameTw(areaCode: String): String {
        val normalized = areaCode.trim().uppercase()
        if (normalized.isEmpty()) return ""
        return CITY_NAMES_TW[normalized] ?: "臺灣"
    }
}
