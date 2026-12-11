package com.example.taipeibus.map

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.example.taipeibus.map.GeoJsonSerializer.appendFixed6
import com.example.taipeibus.map.GeoJsonSerializer.appendJsonEscaped
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPInputStream
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sinh

/**
 * Extracts and builds a rich GeoJSON FeatureCollection for the Greater Taipei Metro network
 * directly from the active offline OpenMapTiles `.mbtiles` database (at zoom 14), combined
 * with official Taipei Metro / New Taipei Metro / Taoyuan Airport MRT line colors and topology:
 *
 * - `featureType == "line"` & `"backbone"`: Colored metro lines visible at all zoom levels (no zoom threshold).
 * - `featureType == "structure"`: Metro station structure footprints (platforms, concourse & exit hull) visible when zoomed in.
 * - `featureType == "corridor"`: Underground/indoor station concourse walkways & passages visible when zoomed in.
 * - `featureType == "station"`: Metro station nodes with line code badges and station names.
 * - `featureType == "exit"`: Metro station exits (`subway_entrance`) with exit numbers/codes when zoomed in.
 */
object MetroGeoJsonGenerator {

    private const val CACHE_FILE_PREFIX = "taipei_metro_overlay_v2_"

    @Volatile
    private var cachedMemoryGeoJson: String? = null

    @Volatile
    private var cachedMbtilesKey: String? = null

    private data class LineSpec(
        val code: String,
        val displayCode: String,
        val nameZh: String,
        val colorHex: String,
        val stations: List<String>,
    )

    private val METRO_LINES: List<LineSpec> = listOf(
        LineSpec(
            code = "R",
            displayCode = "R",
            nameZh = "淡水信義線",
            colorHex = "#E3002C",
            stations = listOf(
                "象山", "台北101/世貿", "信義安和", "大安", "大安森林公園", "東門",
                "中正紀念堂", "台大醫院", "台北車站", "中山", "雙連", "民權西路",
                "圓山", "劍潭", "士林", "芝山", "明德", "石牌", "唭哩岸", "奇岩",
                "北投", "復興崗", "忠義", "關渡", "竹圍", "紅樹林", "淡水",
            ),
        ),
        LineSpec(
            code = "R22A",
            displayCode = "R",
            nameZh = "新北投支線",
            colorHex = "#FD92A3",
            stations = listOf("北投", "新北投"),
        ),
        LineSpec(
            code = "BL",
            displayCode = "BL",
            nameZh = "板南線",
            colorHex = "#0070BD",
            stations = listOf(
                "頂埔", "永寧", "土城", "海山", "亞東醫院", "府中", "板橋", "新埔",
                "江子翠", "龍山寺", "西門", "台北車站", "善導寺", "忠孝新生",
                "忠孝復興", "忠孝敦化", "國父紀念館", "市政府", "永春", "後山埤",
                "昆陽", "南港", "南港展覽館",
            ),
        ),
        LineSpec(
            code = "G",
            displayCode = "G",
            nameZh = "松山新店線",
            colorHex = "#008659",
            stations = listOf(
                "新店", "新店區公所", "七張", "大坪林", "景美", "萬隆", "公館",
                "台電大樓", "古亭", "中正紀念堂", "小南門", "西門", "北門", "中山",
                "松江南京", "南京復興", "台北小巨蛋", "南京三民", "松山",
            ),
        ),
        LineSpec(
            code = "G03A",
            displayCode = "G",
            nameZh = "小碧潭支線",
            colorHex = "#CF71AF",
            stations = listOf("七張", "小碧潭"),
        ),
        LineSpec(
            code = "O_MAIN",
            displayCode = "O",
            nameZh = "中和新蘆線",
            colorHex = "#F8B61C",
            stations = listOf(
                "南勢角", "景安", "永安市場", "頂溪", "古亭", "東門", "忠孝新生",
                "松江南京", "行天宮", "中山國小", "民權西路", "大橋頭", "台北橋",
                "菜寮", "三重", "先嗇宮", "頭前庄", "新莊", "輔大", "丹鳳", "迴龍",
            ),
        ),
        LineSpec(
            code = "O_LUZHOU",
            displayCode = "O",
            nameZh = "中和新蘆線",
            colorHex = "#F8B61C",
            stations = listOf("大橋頭", "三重國小", "三和國中", "徐匯中學", "三民高中", "蘆洲"),
        ),
        LineSpec(
            code = "BR",
            displayCode = "BR",
            nameZh = "文湖線",
            colorHex = "#C48C31",
            stations = listOf(
                "動物園", "木柵", "萬芳社區", "萬芳醫院", "辛亥", "麟光", "六張犁",
                "科技大樓", "大安", "忠孝復興", "南京復興", "中山國中", "松山機場",
                "大直", "劍南路", "西湖", "港墘", "文德", "內湖", "大湖公園", "葫洲",
                "東湖", "南港軟體園區", "南港展覽館",
            ),
        ),
        LineSpec(
            code = "Y",
            displayCode = "Y",
            nameZh = "環狀線",
            colorHex = "#FFDB00",
            stations = listOf(
                "大坪林", "十四張", "秀朗橋", "景平", "景安", "中和", "橋和",
                "中原", "板新", "板橋", "新埔民生", "頭前庄", "幸福", "新北產業園區",
            ),
        ),
        LineSpec(
            code = "A",
            displayCode = "A",
            nameZh = "機場捷運",
            colorHex = "#8246AF",
            stations = listOf(
                "台北車站", "三重", "新北產業園區", "新莊副都心", "泰山",
                "泰山貴和", "體育大學", "長庚醫院", "林口",
            ),
        ),
        LineSpec(
            code = "LB",
            displayCode = "LB",
            nameZh = "三鶯線",
            colorHex = "#79BCE8",
            stations = listOf(
                "頂埔", "媽祖田", "長壽山", "橫溪", "龍埔", "三峽", "臺北大學",
                "鶯歌車站", "陶瓷老街", "國華", "永吉公園", "鶯桃福德",
            ),
        ),
        LineSpec(
            code = "K",
            displayCode = "K",
            nameZh = "安坑輕軌",
            colorHex = "#C39B47",
            stations = listOf(
                "十四張", "新和國小", "陽光運動公園", "安康", "景文科大",
                "耕莘安康院區", "台北小城", "玫瑰中國城", "雙城",
            ),
        ),
        LineSpec(
            code = "V",
            displayCode = "V",
            nameZh = "淡海輕軌",
            colorHex = "#E5554F",
            stations = listOf(
                "紅樹林", "竿蓁林", "淡金鄧公", "淡江大學", "淡金北新", "新市一路",
                "淡水行政中心", "濱海義山", "濱海沙崙", "淡海新市鎮", "崁頂",
            ),
        ),
        LineSpec(
            code = "V_FISHERMAN",
            displayCode = "V",
            nameZh = "淡海輕軌",
            colorHex = "#E5554F",
            stations = listOf("濱海沙崙", "台北海洋大學", "沙崙", "漁人碼頭"),
        ),
    )

    private data class LonLat(val lon: Double, val lat: Double)

    private data class RawExit(
        val point: LonLat,
        val fullName: String,
        val shortLabel: String,
    )

    private data class LineSegmentRef(
        val spec: LineSpec,
        val p1: LonLat,
        val p2: LonLat,
    )

    suspend fun getOrCreateMetroGeoJson(
        context: Context,
        mbtilesFile: File,
    ): String = withContext(Dispatchers.IO) {
        val key = "${mbtilesFile.name}_${mbtilesFile.length()}"
        val mem = cachedMemoryGeoJson
        if (mem != null && cachedMbtilesKey == key) {
            return@withContext mem
        }

        val cacheFile = File(context.cacheDir, "$CACHE_FILE_PREFIX$key.geojson")
        if (cacheFile.exists() && cacheFile.length() > 512L) {
            val loaded = runCatching { cacheFile.readText() }.getOrNull()
            if (!loaded.isNullOrBlank()) {
                cachedMbtilesKey = key
                cachedMemoryGeoJson = loaded
                return@withContext loaded
            }
        }

        val generated = runCatching {
            buildMetroGeoJsonFromMbtiles(mbtilesFile)
        }.getOrElse {
            GeoJsonSerializer.EMPTY_FEATURE_COLLECTION_JSON
        }

        if (generated != GeoJsonSerializer.EMPTY_FEATURE_COLLECTION_JSON) {
            runCatching {
                cacheFile.writeText(generated)
            }
            cachedMbtilesKey = key
            cachedMemoryGeoJson = generated
        }
        generated
    }

    private fun buildMetroGeoJsonFromMbtiles(mbtilesFile: File): String {
        if (!mbtilesFile.exists()) return GeoJsonSerializer.EMPTY_FEATURE_COLLECTION_JSON

        val stationPointsByName = HashMap<String, MutableList<LonLat>>(256)
        val rawExits = ArrayList<RawExit>(1400)
        val transitTracks = ArrayList<List<LonLat>>(512)
        val undergroundCorridors = ArrayList<List<LonLat>>(1024)

        val db = SQLiteDatabase.openDatabase(
            mbtilesFile.absolutePath,
            null,
            SQLiteDatabase.OPEN_READONLY,
        )
        try {
            db.rawQuery(
                "SELECT tile_column, tile_row, tile_data FROM tiles WHERE zoom_level = 14",
                null,
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val x = cursor.getInt(0)
                    val ty = cursor.getInt(1)
                    val blob = cursor.getBlob(2) ?: continue
                    val rawMvt = gunzipIfNeeded(blob)
                    parseZoom14Tile(
                        rawMvt = rawMvt,
                        x = x,
                        ty = ty,
                        stationPointsByName = stationPointsByName,
                        rawExits = rawExits,
                        transitTracks = transitTracks,
                        undergroundCorridors = undergroundCorridors,
                    )
                }
            }
        } finally {
            db.close()
        }

        // Compute average coordinate for each station name
        val stationCoords = HashMap<String, LonLat>(stationPointsByName.size)
        for ((name, pts) in stationPointsByName) {
            var sumLon = 0.0
            var sumLat = 0.0
            for (i in pts.indices) {
                sumLon += pts[i].lon
                sumLat += pts[i].lat
            }
            stationCoords[name] = LonLat(sumLon / pts.size, sumLat / pts.size)
        }

        // Map each known metro station to the lines serving it
        val stationLinesMap = HashMap<String, MutableList<LineSpec>>(160)
        val allMetroStationNames = LinkedHashSet<String>(160)
        for (spec in METRO_LINES) {
            for (stName in spec.stations) {
                allMetroStationNames.add(stName)
                val list = stationLinesMap.getOrPut(stName) { ArrayList(3) }
                if (list.none { it.displayCode == spec.displayCode }) {
                    list.add(spec)
                }
            }
        }

        // Build station-to-station reference segments for track line classification
        val refSegments = ArrayList<LineSegmentRef>(200)
        for (spec in METRO_LINES) {
            val stList = spec.stations
            for (i in 0 until stList.size - 1) {
                val p1 = stationCoords[stList[i]] ?: continue
                val p2 = stationCoords[stList[i + 1]] ?: continue
                refSegments.add(LineSegmentRef(spec, p1, p2))
            }
        }

        // Deduplicate exits
        val uniqueExits = ArrayList<RawExit>(rawExits.size)
        val seenExitKeys = HashSet<Long>(rawExits.size * 2)
        for (i in rawExits.indices) {
            val ex = rawExits[i]
            val qLon = (ex.point.lon * 100_000.0).roundToInt().toLong()
            val qLat = (ex.point.lat * 100_000.0).roundToInt().toLong()
            val key = (qLon shl 32) xor (qLat and 0xFFFFFFFFL)
            if (seenExitKeys.add(key)) {
                uniqueExits.add(ex)
            }
        }

        val sb = StringBuilder(384 * 1024)
        sb.append("""{"type":"FeatureCollection","features":[""")
        var written = 0

        fun beginFeature() {
            if (written > 0) sb.append(',')
            written++
        }

        // 1. Continuous backbone polylines per metro route (ensures seamless colored lines at all zooms)
        for (spec in METRO_LINES) {
            val pts = ArrayList<LonLat>(spec.stations.size)
            for (stName in spec.stations) {
                val pt = stationCoords[stName]
                if (pt != null) pts.add(pt)
            }
            if (pts.size >= 2) {
                beginFeature()
                appendLineStringFeature(
                    sb = sb,
                    points = pts,
                    featureType = "backbone",
                    lineCode = spec.displayCode,
                    lineName = spec.nameZh,
                    color = spec.colorHex,
                )
            }
        }

        // 2. Detailed vector-tile track segments classified into official metro line colors
        val seenTracks = HashSet<Long>(transitTracks.size * 2)
        for (i in transitTracks.indices) {
            val track = transitTracks[i]
            if (track.size < 2) continue
            val first = track.first()
            val last = track.last()
            val trackKey = ((first.lon * 100_000).roundToInt().toLong() shl 42) xor
                ((first.lat * 100_000).roundToInt().toLong() shl 21) xor
                ((last.lon * 100_000).roundToInt().toLong() xor track.size.toLong())
            if (!seenTracks.add(trackKey)) continue

            val mid = track[track.size / 2]
            var bestSpec = METRO_LINES[0]
            var bestScore = Double.MAX_VALUE
            for (j in refSegments.indices) {
                val seg = refSegments[j]
                val dMid = distPointToSegKm(mid, seg.p1, seg.p2)
                val dStart = distPointToSegKm(first, seg.p1, seg.p2)
                val dEnd = distPointToSegKm(last, seg.p1, seg.p2)
                val score = (dMid * 2.0 + dStart + dEnd) * 0.25
                if (score < bestScore) {
                    bestScore = score
                    bestSpec = seg.spec
                }
            }
            if (bestScore <= 1.8) {
                beginFeature()
                appendLineStringFeature(
                    sb = sb,
                    points = track,
                    featureType = "line",
                    lineCode = bestSpec.displayCode,
                    lineName = bestSpec.nameZh,
                    color = bestSpec.colorHex,
                )
            }
        }

        // 3. Metro Station Structure Polygons (station concourse, platforms & exit hull)
        for (stName in allMetroStationNames) {
            val center = stationCoords[stName] ?: continue
            val primarySpec = stationLinesMap[stName]?.firstOrNull() ?: METRO_LINES[0]
            val clusterPts = ArrayList<LonLat>(32)
            clusterPts.add(center)

            for (i in uniqueExits.indices) {
                val exPt = uniqueExits[i].point
                if (distKm(center, exPt) <= 0.23) {
                    clusterPts.add(exPt)
                }
            }
            for (i in undergroundCorridors.indices) {
                val corr = undergroundCorridors[i]
                for (j in corr.indices) {
                    val pt = corr[j]
                    if (distKm(center, pt) <= 0.21) {
                        clusterPts.add(pt)
                    }
                }
            }
            for (i in transitTracks.indices) {
                val tr = transitTracks[i]
                for (j in tr.indices) {
                    val pt = tr[j]
                    if (distKm(center, pt) <= 0.085) {
                        clusterPts.add(pt)
                    }
                }
            }

            val hullRing = buildBufferedConvexHull(clusterPts, padLon = 0.00023, padLat = 0.00021)
            if (hullRing.size >= 4) {
                beginFeature()
                sb.append("""{"type":"Feature","geometry":{"type":"Polygon","coordinates":[[""")
                for (i in hullRing.indices) {
                    if (i > 0) sb.append(',')
                    sb.append('[')
                    appendFixed6(sb, hullRing[i].lon)
                    sb.append(',')
                    appendFixed6(sb, hullRing[i].lat)
                    sb.append(']')
                }
                sb.append("""]]},"properties":{"featureType":"structure","name":"""")
                appendJsonEscaped(sb, stName)
                sb.append("""","lineCode":"""")
                appendJsonEscaped(sb, primarySpec.displayCode)
                sb.append("""","color":"""")
                appendJsonEscaped(sb, primarySpec.colorHex)
                sb.append("""","stationLabel":"捷運""")
                appendJsonEscaped(sb, stName)
                sb.append("""站"}}""")
            }
        }

        // 4. Underground Station Corridors / Walkways
        for (i in undergroundCorridors.indices) {
            val corr = undergroundCorridors[i]
            if (corr.size < 2) continue
            val mid = corr[corr.size / 2]
            var nearestStation: String? = null
            var nearestDist = Double.MAX_VALUE
            for (stName in allMetroStationNames) {
                val sc = stationCoords[stName] ?: continue
                val d = distKm(mid, sc)
                if (d < nearestDist) {
                    nearestDist = d
                    nearestStation = stName
                }
            }
            if (nearestStation != null && nearestDist <= 0.30) {
                val spec = stationLinesMap[nearestStation]?.firstOrNull() ?: METRO_LINES[0]
                beginFeature()
                appendLineStringFeature(
                    sb = sb,
                    points = corr,
                    featureType = "corridor",
                    lineCode = spec.displayCode,
                    lineName = nearestStation,
                    color = spec.colorHex,
                )
            }
        }

        // 5. Metro Station Points
        for (stName in allMetroStationNames) {
            val center = stationCoords[stName] ?: continue
            val specs = stationLinesMap[stName].orEmpty()
            val primarySpec = specs.firstOrNull() ?: METRO_LINES[0]
            val badgeCode = specs.joinToString("/") { it.displayCode }.ifBlank { primarySpec.displayCode }
            beginFeature()
            sb.append("""{"type":"Feature","geometry":{"type":"Point","coordinates":[""")
            appendFixed6(sb, center.lon)
            sb.append(',')
            appendFixed6(sb, center.lat)
            sb.append("""]},"properties":{"featureType":"station","name":"""")
            appendJsonEscaped(sb, stName)
            sb.append("""","stationTitle":"捷運""")
            appendJsonEscaped(sb, stName)
            sb.append("""站 (""")
            appendJsonEscaped(sb, badgeCode)
            sb.append(""")","lineCode":"""")
            appendJsonEscaped(sb, badgeCode)
            sb.append("""","color":"""")
            appendJsonEscaped(sb, primarySpec.colorHex)
            sb.append(""""}}""")
        }

        // 6. Metro Exits (`subway_entrance`)
        for (i in uniqueExits.indices) {
            val ex = uniqueExits[i]
            var nearestStation: String? = null
            var nearestDist = Double.MAX_VALUE
            for (stName in allMetroStationNames) {
                val sc = stationCoords[stName] ?: continue
                val d = distKm(ex.point, sc)
                if (d < nearestDist) {
                    nearestDist = d
                    nearestStation = stName
                }
            }
            val primarySpec = nearestStation?.let { stationLinesMap[it]?.firstOrNull() } ?: METRO_LINES[0]
            beginFeature()
            sb.append("""{"type":"Feature","geometry":{"type":"Point","coordinates":[""")
            appendFixed6(sb, ex.point.lon)
            sb.append(',')
            appendFixed6(sb, ex.point.lat)
            sb.append("""]},"properties":{"featureType":"exit","exitLabel":"""")
            appendJsonEscaped(sb, ex.shortLabel)
            sb.append("""","fullName":"""")
            appendJsonEscaped(sb, ex.fullName)
            sb.append("""","color":"""")
            appendJsonEscaped(sb, primarySpec.colorHex)
            sb.append(""""}}""")
        }

        sb.append("]}")
        return sb.toString()
    }

    private fun appendLineStringFeature(
        sb: StringBuilder,
        points: List<LonLat>,
        featureType: String,
        lineCode: String,
        lineName: String,
        color: String,
    ) {
        sb.append("""{"type":"Feature","geometry":{"type":"LineString","coordinates":[""")
        for (i in points.indices) {
            if (i > 0) sb.append(',')
            sb.append('[')
            appendFixed6(sb, points[i].lon)
            sb.append(',')
            appendFixed6(sb, points[i].lat)
            sb.append(']')
        }
        sb.append("""]},"properties":{"featureType":"""")
        appendJsonEscaped(sb, featureType)
        sb.append("""","lineCode":"""")
        appendJsonEscaped(sb, lineCode)
        sb.append("""","lineName":"""")
        appendJsonEscaped(sb, lineName)
        sb.append("""","color":"""")
        appendJsonEscaped(sb, color)
        sb.append(""""}}""")
    }

    private fun distKm(a: LonLat, b: LonLat): Double {
        return hypot((a.lon - b.lon) * 100.7, (a.lat - b.lat) * 111.0)
    }

    private fun distPointToSegKm(p: LonLat, a: LonLat, b: LonLat): Double {
        val dx = (b.lon - a.lon) * 100.7
        val dy = (b.lat - a.lat) * 111.0
        val px = (p.lon - a.lon) * 100.7
        val py = (p.lat - a.lat) * 111.0
        val lenSq = dx * dx + dy * dy
        if (lenSq <= 1e-12) return hypot(px, py)
        val t = ((px * dx + py * dy) / lenSq).coerceIn(0.0, 1.0)
        return hypot(px - t * dx, py - t * dy)
    }

    private fun buildBufferedConvexHull(
        points: List<LonLat>,
        padLon: Double,
        padLat: Double,
    ): List<LonLat> {
        val expanded = ArrayList<LonLat>(points.size * 8)
        for (i in points.indices) {
            val pt = points[i]
            for (k in 0 until 8) {
                val angle = k * (Math.PI / 4.0)
                expanded.add(
                    LonLat(
                        lon = pt.lon + cos(angle) * padLon,
                        lat = pt.lat + sin(angle) * padLat,
                    ),
                )
            }
        }
        expanded.sortWith(compareBy<LonLat> { it.lon }.thenBy { it.lat })
        if (expanded.size < 3) return emptyList()

        fun cross(o: LonLat, a: LonLat, b: LonLat): Double {
            return (a.lon - o.lon) * (b.lat - o.lat) - (a.lat - o.lat) * (b.lon - o.lon)
        }

        val lower = ArrayList<LonLat>(expanded.size)
        for (p in expanded) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower[lower.size - 1], p) <= 0.0) {
                lower.removeAt(lower.size - 1)
            }
            lower.add(p)
        }
        val upper = ArrayList<LonLat>(expanded.size)
        for (i in expanded.indices.reversed()) {
            val p = expanded[i]
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper[upper.size - 1], p) <= 0.0) {
                upper.removeAt(upper.size - 1)
            }
            upper.add(p)
        }
        val hull = ArrayList<LonLat>(lower.size + upper.size)
        for (i in 0 until lower.size - 1) hull.add(lower[i])
        for (i in 0 until upper.size - 1) hull.add(upper[i])
        if (hull.isNotEmpty()) {
            hull.add(hull[0])
        }
        return hull
    }

    private fun gunzipIfNeeded(bytes: ByteArray): ByteArray {
        if (bytes.size >= 2 &&
            (bytes[0].toInt() and 0xFF) == 0x1f &&
            (bytes[1].toInt() and 0xFF) == 0x8b
        ) {
            return GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }
        }
        return bytes
    }

    private fun parseZoom14Tile(
        rawMvt: ByteArray,
        x: Int,
        ty: Int,
        stationPointsByName: MutableMap<String, MutableList<LonLat>>,
        rawExits: MutableList<RawExit>,
        transitTracks: MutableList<List<LonLat>>,
        undergroundCorridors: MutableList<List<LonLat>>,
    ) {
        var pos = 0
        val end = rawMvt.size
        while (pos < end) {
            val tagPair = readVarint(rawMvt, pos)
            val tag = tagPair.first.toInt()
            pos = tagPair.second
            val fieldNum = tag ushr 3
            val wireType = tag and 7
            if (fieldNum == 3 && wireType == 2) {
                val lenPair = readVarint(rawMvt, pos)
                val len = lenPair.first.toInt()
                pos = lenPair.second
                parseMvtLayer(
                    buf = rawMvt,
                    start = pos,
                    end = pos + len,
                    x = x,
                    ty = ty,
                    stationPointsByName = stationPointsByName,
                    rawExits = rawExits,
                    transitTracks = transitTracks,
                    undergroundCorridors = undergroundCorridors,
                )
                pos += len
            } else {
                pos = skipField(rawMvt, pos, wireType)
            }
        }
    }

    private fun parseMvtLayer(
        buf: ByteArray,
        start: Int,
        end: Int,
        x: Int,
        ty: Int,
        stationPointsByName: MutableMap<String, MutableList<LonLat>>,
        rawExits: MutableList<RawExit>,
        transitTracks: MutableList<List<LonLat>>,
        undergroundCorridors: MutableList<List<LonLat>>,
    ) {
        var layerName = ""
        var extent = 4096
        val featureRanges = ArrayList<IntArray>(64)
        val keys = ArrayList<String>(32)
        val values = ArrayList<Any?>(64)

        var pos = start
        while (pos < end) {
            val tagPair = readVarint(buf, pos)
            val tag = tagPair.first.toInt()
            pos = tagPair.second
            val fieldNum = tag ushr 3
            val wireType = tag and 7

            when {
                fieldNum == 1 && wireType == 2 -> {
                    val lenPair = readVarint(buf, pos)
                    val len = lenPair.first.toInt()
                    pos = lenPair.second
                    layerName = String(buf, pos, len, StandardCharsets.UTF_8)
                    pos += len
                    if (layerName != "poi" && layerName != "transportation") return
                }
                fieldNum == 2 && wireType == 2 -> {
                    val lenPair = readVarint(buf, pos)
                    val len = lenPair.first.toInt()
                    pos = lenPair.second
                    featureRanges.add(intArrayOf(pos, pos + len))
                    pos += len
                }
                fieldNum == 3 && wireType == 2 -> {
                    val lenPair = readVarint(buf, pos)
                    val len = lenPair.first.toInt()
                    pos = lenPair.second
                    keys.add(String(buf, pos, len, StandardCharsets.UTF_8))
                    pos += len
                }
                fieldNum == 4 && wireType == 2 -> {
                    val lenPair = readVarint(buf, pos)
                    val len = lenPair.first.toInt()
                    pos = lenPair.second
                    values.add(parseMvtValue(buf, pos, pos + len))
                    pos += len
                }
                fieldNum == 5 && wireType == 0 -> {
                    val valPair = readVarint(buf, pos)
                    extent = valPair.first.toInt()
                    pos = valPair.second
                }
                else -> {
                    pos = skipField(buf, pos, wireType)
                }
            }
        }

        if (layerName != "poi" && layerName != "transportation") return

        for (i in featureRanges.indices) {
            val range = featureRanges[i]
            parseMvtFeature(
                buf = buf,
                start = range[0],
                end = range[1],
                layerName = layerName,
                extent = extent,
                x = x,
                ty = ty,
                keys = keys,
                values = values,
                stationPointsByName = stationPointsByName,
                rawExits = rawExits,
                transitTracks = transitTracks,
                undergroundCorridors = undergroundCorridors,
            )
        }
    }

    private fun parseMvtFeature(
        buf: ByteArray,
        start: Int,
        end: Int,
        layerName: String,
        extent: Int,
        x: Int,
        ty: Int,
        keys: List<String>,
        values: List<Any?>,
        stationPointsByName: MutableMap<String, MutableList<LonLat>>,
        rawExits: MutableList<RawExit>,
        transitTracks: MutableList<List<LonLat>>,
        undergroundCorridors: MutableList<List<LonLat>>,
    ) {
        var tagsStart = -1
        var tagsEnd = -1
        var geomStart = -1
        var geomEnd = -1

        var pos = start
        while (pos < end) {
            val tagPair = readVarint(buf, pos)
            val tag = tagPair.first.toInt()
            pos = tagPair.second
            val fieldNum = tag ushr 3
            val wireType = tag and 7
            when {
                fieldNum == 2 && wireType == 2 -> {
                    val lenPair = readVarint(buf, pos)
                    val len = lenPair.first.toInt()
                    pos = lenPair.second
                    tagsStart = pos
                    tagsEnd = pos + len
                    pos += len
                }
                fieldNum == 4 && wireType == 2 -> {
                    val lenPair = readVarint(buf, pos)
                    val len = lenPair.first.toInt()
                    pos = lenPair.second
                    geomStart = pos
                    geomEnd = pos + len
                    pos += len
                }
                else -> {
                    pos = skipField(buf, pos, wireType)
                }
            }
        }

        if (tagsStart < 0 || geomStart < 0) return

        var fClass = ""
        var fSubclass = ""
        var nameZh = ""
        var nameDefault = ""
        var indoor = 0L
        var level = 0L
        var layer = 0L

        var tPos = tagsStart
        while (tPos < tagsEnd) {
            val kPair = readVarint(buf, tPos)
            val kIdx = kPair.first.toInt()
            tPos = kPair.second
            if (tPos >= tagsEnd) break
            val vPair = readVarint(buf, tPos)
            val vIdx = vPair.first.toInt()
            tPos = vPair.second

            if (kIdx in keys.indices && vIdx in values.indices) {
                val k = keys[kIdx]
                val v = values[vIdx]
                when (k) {
                    "class" -> fClass = v as? String ?: ""
                    "subclass" -> fSubclass = v as? String ?: ""
                    "name:zh" -> nameZh = v as? String ?: ""
                    "name" -> nameDefault = v as? String ?: ""
                    "indoor" -> indoor = (v as? Number)?.toLong() ?: 0L
                    "level" -> level = (v as? Number)?.toLong() ?: 0L
                    "layer" -> layer = (v as? Number)?.toLong() ?: 0L
                }
            }
        }

        if (layerName == "poi") {
            if (fSubclass != "station" && fSubclass != "subway_entrance") return
            val rings = decodeGeometry(buf, geomStart, geomEnd, x, ty, extent)
            val pt = rings.firstOrNull()?.firstOrNull() ?: return
            val rawName = nameZh.ifBlank { nameDefault }.trim()
            if (fSubclass == "station") {
                if (rawName.isNotBlank()) {
                    stationPointsByName.getOrPut(rawName) { ArrayList(2) }.add(pt)
                }
            } else if (fSubclass == "subway_entrance") {
                val shortLabel = extractShortExitLabel(rawName)
                rawExits.add(
                    RawExit(
                        point = pt,
                        fullName = rawName.ifBlank { "捷運出入口" },
                        shortLabel = shortLabel,
                    ),
                )
            }
        } else if (layerName == "transportation") {
            val isTransit = fClass == "transit"
            val isUndergroundPath = fClass == "path" && (indoor == 1L || level < 0L || layer < 0L)
            if (!isTransit && !isUndergroundPath) return
            val rings = decodeGeometry(buf, geomStart, geomEnd, x, ty, extent)
            for (i in rings.indices) {
                val ring = rings[i]
                if (ring.size >= 2) {
                    if (isTransit) {
                        transitTracks.add(ring)
                    } else {
                        undergroundCorridors.add(ring)
                    }
                }
            }
        }
    }

    private val EXIT_REGEX = Regex("""(?:出口|Exit)\s*([A-Za-z0-9]+)""", RegexOption.IGNORE_CASE)
    private val CODE_ONLY_REGEX = Regex("""^[A-Za-z]?\d+[A-Za-z]?$""")
    private val EMBEDDED_CODE_REGEX = Regex("""\b([MZYRJK]\d+|\d+[A-Z]?)\b""")

    private fun extractShortExitLabel(rawName: String): String {
        if (rawName.isBlank()) return "出口"
        val m1 = EXIT_REGEX.find(rawName)
        if (m1 != null) return m1.groupValues[1].uppercase()
        if (CODE_ONLY_REGEX.matches(rawName)) return rawName.uppercase()
        val m2 = EMBEDDED_CODE_REGEX.find(rawName)
        if (m2 != null) return m2.groupValues[1].uppercase()
        return "出口"
    }

    private fun decodeGeometry(
        buf: ByteArray,
        start: Int,
        end: Int,
        x: Int,
        ty: Int,
        extent: Int,
    ): List<List<LonLat>> {
        val z = 14
        val n = (1 shl z).toDouble()
        val yOsm = ((1 shl z) - 1 - ty).toDouble()
        val extD = extent.toDouble()

        fun toLonLat(px: Int, py: Int): LonLat {
            val lon = (x + px / extD) / n * 360.0 - 180.0
            val latRad = atan(sinh(Math.PI * (1.0 - 2.0 * (yOsm + py / extD) / n)))
            return LonLat(lon = lon, lat = Math.toDegrees(latRad))
        }

        val rings = ArrayList<List<LonLat>>(2)
        var currentRing = ArrayList<LonLat>(8)
        var cx = 0
        var cy = 0
        var pos = start

        while (pos < end) {
            val cmdPair = readVarint(buf, pos)
            val cmdInt = cmdPair.first.toInt()
            pos = cmdPair.second
            val cmd = cmdInt and 0x7
            val count = cmdInt ushr 3

            when (cmd) {
                1 -> {
                    if (currentRing.isNotEmpty()) {
                        rings.add(currentRing)
                        currentRing = ArrayList(8)
                    }
                    for (i in 0 until count) {
                        if (pos >= end) break
                        val dxPair = readVarint(buf, pos)
                        pos = dxPair.second
                        val dyPair = readVarint(buf, pos)
                        pos = dyPair.second
                        cx += zigzagDecode(dxPair.first).toInt()
                        cy += zigzagDecode(dyPair.first).toInt()
                        currentRing.add(toLonLat(cx, cy))
                    }
                }
                2 -> {
                    for (i in 0 until count) {
                        if (pos >= end) break
                        val dxPair = readVarint(buf, pos)
                        pos = dxPair.second
                        val dyPair = readVarint(buf, pos)
                        pos = dyPair.second
                        cx += zigzagDecode(dxPair.first).toInt()
                        cy += zigzagDecode(dyPair.first).toInt()
                        currentRing.add(toLonLat(cx, cy))
                    }
                }
                7 -> {
                    if (currentRing.isNotEmpty()) {
                        currentRing.add(currentRing[0])
                        rings.add(currentRing)
                        currentRing = ArrayList(8)
                    }
                }
            }
        }
        if (currentRing.isNotEmpty()) {
            rings.add(currentRing)
        }
        return rings
    }

    private fun parseMvtValue(buf: ByteArray, start: Int, end: Int): Any? {
        var pos = start
        while (pos < end) {
            val tagPair = readVarint(buf, pos)
            val tag = tagPair.first.toInt()
            pos = tagPair.second
            val fieldNum = tag ushr 3
            val wireType = tag and 7
            return when {
                fieldNum == 1 && wireType == 2 -> {
                    val lenPair = readVarint(buf, pos)
                    val len = lenPair.first.toInt()
                    String(buf, lenPair.second, len, StandardCharsets.UTF_8)
                }
                fieldNum == 2 && wireType == 5 -> {
                    ByteBuffer.wrap(buf, pos, 4).order(ByteOrder.LITTLE_ENDIAN).float
                }
                fieldNum == 3 && wireType == 1 -> {
                    ByteBuffer.wrap(buf, pos, 8).order(ByteOrder.LITTLE_ENDIAN).double
                }
                fieldNum == 4 && wireType == 0 -> readVarint(buf, pos).first
                fieldNum == 5 && wireType == 0 -> readVarint(buf, pos).first
                fieldNum == 6 && wireType == 0 -> zigzagDecode(readVarint(buf, pos).first)
                fieldNum == 7 && wireType == 0 -> readVarint(buf, pos).first != 0L
                else -> {
                    pos = skipField(buf, pos, wireType)
                    continue
                }
            }
        }
        return null
    }

    private fun readVarint(buf: ByteArray, startPos: Int): Pair<Long, Int> {
        var res = 0L
        var shift = 0
        var pos = startPos
        while (pos < buf.size) {
            val b = buf[pos].toLong() and 0xFFL
            pos++
            res = res or ((b and 0x7FL) shl shift)
            if ((b and 0x80L) == 0L) {
                return res to pos
            }
            shift += 7
        }
        return res to pos
    }

    private fun zigzagDecode(n: Long): Long {
        return (n ushr 1) xor -(n and 1L)
    }

    private fun skipField(buf: ByteArray, pos: Int, wireType: Int): Int {
        return when (wireType) {
            0 -> readVarint(buf, pos).second
            1 -> min(buf.size, pos + 8)
            2 -> {
                val lenPair = readVarint(buf, pos)
                min(buf.size, lenPair.second + lenPair.first.toInt())
            }
            5 -> min(buf.size, pos + 4)
            else -> buf.size
        }
    }
}
