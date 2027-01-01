package com.example.taipeibus.data

enum class FavoriteItemType(val storageKey: String) {
    LINE("line"),
    BUS("bus"),
    STOP("stop"),
    ;

    companion object {
        fun fromStorageKey(raw: String?): FavoriteItemType? {
            return entries.firstOrNull { it.storageKey == raw }
        }
    }
}

data class FavoriteItem(
    val type: FavoriteItemType,
    val key: String,
    val label: String,
    val subtitle: String = "",
    val stopId: Int? = null,
    val clusterCode: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
) {
    val uniqueId: String
        get() = "${type.storageKey}:$key"
}

data class FavoriteGroup(
    val id: String,
    val name: String,
    val items: List<FavoriteItem> = emptyList(),
) {
    val pinnableCount: Int
        get() = items.count { it.type == FavoriteItemType.LINE || it.type == FavoriteItemType.BUS }

    fun isFullyPinned(
        pinnedLineKeys: Set<String>,
        pinnedBusIds: Set<String>,
    ): Boolean {
        if (pinnableCount == 0) return false
        return items.all { item ->
            when (item.type) {
                FavoriteItemType.LINE -> pinnedLineKeys.contains(item.key)
                FavoriteItemType.BUS -> pinnedBusIds.contains(item.key)
                FavoriteItemType.STOP -> true
            }
        }
    }
}

object FavoriteGroupsCodec {
    const val DEFAULT_GROUP_ID = "default"
    const val DEFAULT_GROUP_NAME = "常用收藏"

    fun defaultGroups(): List<FavoriteGroup> = listOf(
        FavoriteGroup(id = DEFAULT_GROUP_ID, name = DEFAULT_GROUP_NAME, items = emptyList()),
    )

    fun encode(groups: List<FavoriteGroup>): String {
        val sb = StringBuilder(groups.size * 128 + 16)
        sb.append('[')
        for (i in groups.indices) {
            if (i > 0) sb.append(',')
            val group = groups[i]
            sb.append("""{"id":""")
            appendJsonString(sb, group.id)
            sb.append(""","name":""")
            appendJsonString(sb, group.name)
            sb.append(""","items":[""")
            for (j in group.items.indices) {
                if (j > 0) sb.append(',')
                val item = group.items[j]
                sb.append("""{"type":""")
                appendJsonString(sb, item.type.storageKey)
                sb.append(""","key":""")
                appendJsonString(sb, item.key)
                sb.append(""","label":""")
                appendJsonString(sb, item.label)
                if (item.subtitle.isNotEmpty()) {
                    sb.append(""","subtitle":""")
                    appendJsonString(sb, item.subtitle)
                }
                if (item.stopId != null) {
                    sb.append(""","stopId":""").append(item.stopId)
                }
                if (!item.clusterCode.isNullOrEmpty()) {
                    sb.append(""","clusterCode":""")
                    appendJsonString(sb, item.clusterCode)
                }
                if (item.latitude != null && item.latitude.isFinite()) {
                    sb.append(""","latitude":""").append(item.latitude)
                }
                if (item.longitude != null && item.longitude.isFinite()) {
                    sb.append(""","longitude":""").append(item.longitude)
                }
                sb.append('}')
            }
            sb.append("]}")
        }
        sb.append(']')
        return sb.toString()
    }

    fun decode(raw: String): List<FavoriteGroup> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val parser = SimpleJsonParser(raw)
            val root = parser.parseValue() as? List<*> ?: return emptyList()
            val groups = ArrayList<FavoriteGroup>(root.size)
            for (entry in root) {
                val obj = entry as? Map<*, *> ?: continue
                val id = (obj["id"] as? String)?.trim().orEmpty()
                val name = (obj["name"] as? String)?.trim().orEmpty()
                if (id.isEmpty() || name.isEmpty()) continue
                val rawItems = obj["items"] as? List<*> ?: emptyList<Any?>()
                val items = ArrayList<FavoriteItem>(rawItems.size)
                for (rawItem in rawItems) {
                    val io = rawItem as? Map<*, *> ?: continue
                    val type = FavoriteItemType.fromStorageKey(io["type"] as? String) ?: continue
                    val key = (io["key"] as? String)?.trim().orEmpty()
                    val label = (io["label"] as? String)?.trim().orEmpty()
                    if (key.isEmpty() || label.isEmpty()) continue
                    val subtitle = (io["subtitle"] as? String).orEmpty()
                    val stopId = (io["stopId"] as? Number)?.toInt()
                    val clusterCode = (io["clusterCode"] as? String)?.takeIf { it.isNotEmpty() }
                    val latitude = (io["latitude"] as? Number)?.toDouble()?.takeIf { it.isFinite() }
                    val longitude =
                        (io["longitude"] as? Number)?.toDouble()?.takeIf { it.isFinite() }
                    items.add(
                        FavoriteItem(
                            type = type,
                            key = key,
                            label = label,
                            subtitle = subtitle,
                            stopId = stopId,
                            clusterCode = clusterCode,
                            latitude = latitude,
                            longitude = longitude,
                        ),
                    )
                }
                groups.add(FavoriteGroup(id = id, name = name, items = items))
            }
            groups
        }.getOrDefault(emptyList())
    }

    private fun appendJsonString(sb: StringBuilder, text: String) {
        sb.append('"')
        for (ch in text) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        val hex = ch.code.toString(16).padStart(4, '0')
                        sb.append("\\u").append(hex)
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
    }

    private class SimpleJsonParser(private val src: String) {
        private var pos = 0

        fun parseValue(): Any? {
            skipWs()
            if (pos >= src.length) return null
            return when (src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                else -> parseNumber()
            }
        }

        private fun parseObject(): Map<String, Any?> {
            pos++ // '{'
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (pos < src.length && src[pos] == '}') {
                pos++
                return map
            }
            while (pos < src.length) {
                skipWs()
                if (src[pos] != '"') error("Expected string key at $pos")
                val key = parseString()
                skipWs()
                if (pos >= src.length || src[pos] != ':') error("Expected ':' at $pos")
                pos++
                val value = parseValue()
                map[key] = value
                skipWs()
                if (pos >= src.length) break
                when (src[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }

                    else -> error("Expected ',' or '}' at $pos")
                }
            }
            error("Unterminated JSON object")
        }

        private fun parseArray(): List<Any?> {
            pos++ // '['
            val list = ArrayList<Any?>()
            skipWs()
            if (pos < src.length && src[pos] == ']') {
                pos++
                return list
            }
            while (pos < src.length) {
                list.add(parseValue())
                skipWs()
                if (pos >= src.length) break
                when (src[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }

                    else -> error("Expected ',' or ']' at $pos")
                }
            }
            error("Unterminated JSON array")
        }

        private fun parseString(): String {
            pos++ // '"'
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) error("Unterminated escape")
                        when (val esc = src[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) error("Truncated unicode escape")
                                val code = src.substring(pos, pos + 4).toInt(16)
                                sb.append(code.toChar())
                                pos += 4
                            }

                            else -> sb.append(esc)
                        }
                    }

                    else -> sb.append(ch)
                }
            }
            error("Unterminated JSON string")
        }

        private fun parseLiteral(expected: String, value: Any?): Any? {
            if (!src.startsWith(expected, pos)) error("Expected $expected at $pos")
            pos += expected.length
            return value
        }

        private fun parseNumber(): Number {
            val start = pos
            if (pos < src.length && src[pos] == '-') pos++
            while (pos < src.length && src[pos].isDigit()) pos++
            var isDouble = false
            if (pos < src.length && src[pos] == '.') {
                isDouble = true
                pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                isDouble = true
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            val token = src.substring(start, pos)
            return if (isDouble) {
                token.toDouble()
            } else {
                token.toLongOrNull() ?: token.toDouble()
            }
        }

        private fun skipWs() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }
    }
}
