package com.example.taipeibus.shared

import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.atan
import kotlin.math.sinh
import kotlin.math.tan

/**
 * Single source of truth for Taiwan geographic bounds (main island + Penghu, Kinmen, Matsu,
 * Lanyu, Green Island, and Xiaoliuqiu), shared across `:backend`, `:composeApp` Android, and
 * `:composeApp` WasmJS.
 */
object TaiwanMapBounds {
    const val MIN_LAT = 21.80
    const val MAX_LAT = 26.45
    const val MIN_LON = 118.15
    const val MAX_LON = 122.15

    const val MIN_ZOOM = 6.5
    const val MAX_ZOOM = 20.0

    const val CENTER_LAT = 23.69
    const val CENTER_LON = 120.97

    const val BOUNDS_CSV = "$MIN_LON,$MIN_LAT,$MAX_LON,$MAX_LAT"
    const val TAIWAN_BOUNDS_JSON_ARRAY = "[$MIN_LON, $MIN_LAT, $MAX_LON, $MAX_LAT]"

    data class GeoBox(
        val minLon: Double,
        val minLat: Double,
        val maxLon: Double,
        val maxLat: Double,
    )

    /**
     * Land-focused sub-boxes strictly contained within [MIN_LON]..[MAX_LON] and [MIN_LAT]..[MAX_LAT]
     * used for high-zoom offline vector tile downloads to avoid fetching thousands of empty ocean tiles.
     */
    val LAND_SUB_BOXES: List<GeoBox> = listOf(
        // North (Keelung / Taipei / New Taipei / Taoyuan / Hsinchu / Yilan)
        GeoBox(minLon = 120.80, minLat = 24.55, maxLon = 122.05, maxLat = 25.32),
        // Central + Hualien (Miaoli / Taichung / Changhua / Nantou / Yunlin / Hualien)
        GeoBox(minLon = 120.20, minLat = 23.60, maxLon = 121.85, maxLat = 24.55),
        // South + Taitung (Chiayi / Tainan / Kaohsiung / Pingtung N / Taitung)
        GeoBox(minLon = 120.00, minLat = 22.45, maxLon = 121.65, maxLat = 23.60),
        // Hengchun + Xiaoliuqiu + Lanyu + Green Island
        GeoBox(minLon = 120.30, minLat = 21.88, maxLon = 121.65, maxLat = 22.45),
        // Penghu
        GeoBox(minLon = 119.30, minLat = 23.18, maxLon = 119.72, maxLat = 23.82),
        // Kinmen
        GeoBox(minLon = 118.20, minLat = 24.38, maxLon = 118.52, maxLat = 24.54),
        // Matsu
        GeoBox(minLon = 119.88, minLat = 25.92, maxLon = 120.55, maxLat = 26.40),
    )

    fun contains(lat: Double, lon: Double): Boolean {
        return lat in MIN_LAT..MAX_LAT && lon in MIN_LON..MAX_LON
    }

    fun lonLatToTileXY(lon: Double, lat: Double, z: Int): Pair<Int, Int> {
        val n = 1 shl z
        val x = (((lon + 180.0) / 360.0) * n).toInt().coerceIn(0, n - 1)
        val latRad = lat * PI / 180.0
        val y = (((1.0 - asinh(tan(latRad)) / PI) / 2.0) * n).toInt().coerceIn(0, n - 1)
        return x to y
    }

    fun tileXToLon(x: Int, z: Int): Double {
        val n = (1 shl z).toDouble()
        return x.toDouble() / n * 360.0 - 180.0
    }

    fun tileYToLat(y: Int, z: Int): Double {
        val n = (1 shl z).toDouble()
        val merc = PI * (1.0 - 2.0 * y.toDouble() / n)
        return atan(sinh(merc)) * 180.0 / PI
    }

    fun isTileWithinTaiwan(z: Int, x: Int, y: Int): Boolean {
        if (z !in 0..22) return false
        val n = 1 shl z
        if (x !in 0 until n || y !in 0 until n) return false
        val tileMinLon = tileXToLon(x, z)
        val tileMaxLon = tileXToLon(x + 1, z)
        val tileMaxLat = tileYToLat(y, z)
        val tileMinLat = tileYToLat(y + 1, z)
        return tileMaxLon >= MIN_LON &&
                tileMinLon <= MAX_LON &&
                tileMaxLat >= MIN_LAT &&
                tileMinLat <= MAX_LAT
    }

    fun isTileInLandSubBoxes(z: Int, x: Int, y: Int): Boolean {
        if (z !in 0..22) return false
        val n = 1 shl z
        if (x !in 0 until n || y !in 0 until n) return false
        val tileMinLon = tileXToLon(x, z)
        val tileMaxLon = tileXToLon(x + 1, z)
        val tileMaxLat = tileYToLat(y, z)
        val tileMinLat = tileYToLat(y + 1, z)
        return LAND_SUB_BOXES.any { box ->
            tileMaxLon >= box.minLon &&
                    tileMinLon <= box.maxLon &&
                    tileMaxLat >= box.minLat &&
                    tileMinLat <= box.maxLat
        }
    }
}
