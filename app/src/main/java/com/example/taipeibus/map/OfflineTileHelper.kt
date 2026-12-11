package com.example.taipeibus.map

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.example.taipeibus.data.AppSettings
import com.example.taipeibus.data.NetworkClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.GZIPOutputStream
import kotlin.math.asinh
import kotlin.math.tan

data class TileBundleStatus(
    val isCustomUpdated: Boolean,
    val fileSizeBytes: Long,
    val lastUpdatedMillis: Long,
)

object OfflineTileHelper {

    const val TAIPEI_MAIN_STATION_LAT = 25.04625
    const val TAIPEI_MAIN_STATION_LON = 121.51753

    private const val ASSET_MBTILES = "taipei.mbtiles"
    private const val ASSET_STYLE_JSON = "taipei_3d_style.json"
    private const val DARK_STYLE_CACHE_FILE_NAME = "dark_style_template_v1.bin"
    private const val DARK_STYLE_CACHE_MAGIC = 0x444B5354594C5631L // "DKSTYLV1"
    private const val BUNDLED_LOCAL_MBTILES_NAME = "taipei_osm_3d_v1.mbtiles"
    private const val CUSTOM_PREFIX = "taipei_osm_3d_updated_"

    // Greater Taipei metropolitan bounding box (matches bundled coverage)
    private const val MIN_LON = 121.36
    private const val MIN_LAT = 24.94
    private const val MAX_LON = 121.67
    private const val MAX_LAT = 25.21
    private const val MIN_ZOOM = 0
    private const val MAX_ZOOM = 14

    /**
     * Explicit CacheControl for bulk `.pbf` tile downloads so they bypass and never thrash
     * the shared 20MB disk HTTP cache.
     */
    private val TILE_BULK_CACHE_CONTROL: CacheControl = CacheControl.Builder()
        .noCache()
        .noStore()
        .build()

    private data class TileCoord(val z: Int, val x: Int, val y: Int)

    private data class DownloadedTile(
        val z: Int,
        val x: Int,
        val y: Int,
        val gzippedMvt: ByteArray,
    )

    @Volatile
    private var cachedLightStyleTemplate: String? = null

    @Volatile
    private var cachedDarkStyleTemplate: String? = null

    suspend fun prepare3dStyleJson(
        context: Context,
        settings: AppSettings,
        isDarkTheme: Boolean = false,
    ): Pair<String, TileBundleStatus> = withContext(Dispatchers.IO) {
        val customName = settings.customMbtilesFileName
        val customFile = customName?.let { File(context.filesDir, it) }

        val activeMbtilesFile = if ((customFile != null) && customFile.exists() && (customFile.length() > 1024L)) {
            customFile
        } else {
            ensureBundledMbtilesCopied(context)
        }

        val isCustom = activeMbtilesFile == customFile
        val activeTemplate = if (isDarkTheme) {
            cachedDarkStyleTemplate ?: synchronized(this@OfflineTileHelper) {
                cachedDarkStyleTemplate ?: loadOrBuildDarkStyleTemplate(context).also {
                    cachedDarkStyleTemplate = it
                }
            }
        } else {
            loadLightStyleTemplate(context)
        }
        val resolvedStyle = activeTemplate.replace("__MBTILES_PATH__", activeMbtilesFile.absolutePath)
        val status = TileBundleStatus(
            isCustomUpdated = isCustom,
            fileSizeBytes = activeMbtilesFile.length(),
            lastUpdatedMillis = if (isCustom) settings.lastTileUpdateEpochMillis else 0L,
        )
        resolvedStyle to status
    }

    private fun loadLightStyleTemplate(context: Context): String {
        return cachedLightStyleTemplate ?: synchronized(this) {
            cachedLightStyleTemplate ?: context.assets.open(ASSET_STYLE_JSON).bufferedReader().use {
                it.readText()
            }.also { cachedLightStyleTemplate = it }
        }
    }

    private fun loadOrBuildDarkStyleTemplate(context: Context): String {
        val apkFile = runCatching { File(context.packageCodePath) }.getOrNull()
        val apkLastModified = apkFile?.lastModified() ?: 0L
        val apkLength = apkFile?.length() ?: 0L
        val cacheFile = File(context.cacheDir, DARK_STYLE_CACHE_FILE_NAME)

        if (apkLength > 0L && cacheFile.exists() && cacheFile.length() > 28L) {
            val cached = runCatching {
                DataInputStream(BufferedInputStream(cacheFile.inputStream(), 16 * 1024)).use { dis ->
                    if (dis.readLong() != DARK_STYLE_CACHE_MAGIC) return@use null
                    if (dis.readLong() != apkLastModified) return@use null
                    if (dis.readLong() != apkLength) return@use null
                    val byteLen = dis.readInt()
                    if (byteLen <= 0 || byteLen > 4 * 1024 * 1024) return@use null
                    val bytes = ByteArray(byteLen)
                    dis.readFully(bytes)
                    String(bytes, StandardCharsets.UTF_8)
                }
            }.getOrNull()
            if (cached != null) return cached
        }

        val lightTemplate = loadLightStyleTemplate(context)
        val builtDark = applyDarkThemeToStyleJson(lightTemplate)

        if (apkLength > 0L) {
            runCatching {
                val tmpFile = File(context.cacheDir, "$DARK_STYLE_CACHE_FILE_NAME.tmp")
                val bytes = builtDark.toByteArray(StandardCharsets.UTF_8)
                DataOutputStream(BufferedOutputStream(tmpFile.outputStream(), 16 * 1024)).use { dos ->
                    dos.writeLong(DARK_STYLE_CACHE_MAGIC)
                    dos.writeLong(apkLastModified)
                    dos.writeLong(apkLength)
                    dos.writeInt(bytes.size)
                    dos.write(bytes)
                    dos.flush()
                }
                if (cacheFile.exists()) {
                    cacheFile.delete()
                }
                if (!tmpFile.renameTo(cacheFile)) {
                    tmpFile.copyTo(cacheFile, overwrite = true)
                    tmpFile.delete()
                }
            }
        }
        return builtDark
    }

    /**
     * Transforms the OpenMapTiles 3D vector style into a tailored night-mode transit palette
     * while preserving all offline vector tile sources, 3D building extrusions, and CJK glyphs.
     */
    internal fun applyDarkThemeToStyleJson(lightStyleJson: String): String {
        val root = JSONObject(lightStyleJson)
        root.put(
            "light",
            JSONObject()
                .put("anchor", "viewport")
                .put("color", "#a8c5e5")
                .put("intensity", 0.35),
        )

        val layers = root.optJSONArray("layers") ?: return lightStyleJson
        for (i in 0 until layers.length()) {
            val layer = layers.optJSONObject(i) ?: continue
            val id = layer.optString("id")
            val type = layer.optString("type")
            val paint = layer.optJSONObject("paint") ?: JSONObject().also {
                layer.put("paint", it)
            }

            when {
                id == "background" -> {
                    paint.put("background-color", "#10161E")
                }
                id == "water" -> {
                    paint.put("fill-color", "#15263B")
                }
                type == "line" && id.startsWith("waterway_") -> {
                    paint.put("line-color", "#1A304A")
                }
                id == "park" -> {
                    paint.put("fill-color", "#14241D")
                    paint.put("fill-outline-color", "rgba(56, 142, 92, 0.35)")
                }
                id == "park_outline" -> {
                    paint.put("line-color", "rgba(56, 142, 92, 0.28)")
                }
                id == "landcover_wood" ||
                    id == "landcover_grass" ||
                    id == "landuse_pitch" ||
                    id == "landuse_track" ||
                    id == "landuse_cemetery" -> {
                    paint.put("fill-color", "#14221C")
                }
                id == "landcover_wetland" -> {
                    paint.remove("fill-pattern")
                    paint.put("fill-color", "#142529")
                    paint.put("fill-opacity", 0.5)
                }
                id == "landuse_residential" -> {
                    paint.put("fill-color", "#141B24")
                }
                id == "landuse_hospital" -> {
                    paint.put("fill-color", "#1E1924")
                }
                id == "landuse_school" -> {
                    paint.put("fill-color", "#191E28")
                }
                id == "landcover_sand" || id == "landcover_ice" -> {
                    paint.put("fill-color", "#1A2028")
                }
                id == "aeroway_fill" -> {
                    paint.put("fill-color", "#18202A")
                }
                id == "aeroway_runway" || id == "aeroway_taxiway" -> {
                    paint.put("line-color", "#263242")
                }
                id == "road_area_pattern" -> {
                    paint.remove("fill-pattern")
                    paint.put("fill-color", "#1D2633")
                    paint.put("fill-opacity", 0.65)
                }
                type == "line" && (
                    id.startsWith("road_") ||
                        id.startsWith("tunnel_") ||
                        id.startsWith("bridge_")
                    ) -> {
                    when {
                        id.contains("transit_rail") -> paint.put("line-color", "#3898EC")
                        id.contains("rail") -> paint.put("line-color", "#334154")
                        id.endsWith("_casing") -> {
                            val isMajor = id.contains("motorway") ||
                                id.contains("trunk_primary") ||
                                id.contains("secondary_tertiary") ||
                                id.contains("link")
                            paint.put("line-color", if (isMajor) "#161F2B" else "#131A24")
                        }
                        id.contains("motorway") -> paint.put("line-color", "#455975")
                        id.contains("trunk_primary") -> paint.put("line-color", "#3A4C65")
                        id.contains("secondary_tertiary") || id.contains("_link") -> {
                            paint.put("line-color", "#2E3E53")
                        }
                        id.contains("path_pedestrian") -> paint.put("line-color", "#2A384A")
                        else -> paint.put("line-color", "#243041")
                    }
                }
                id == "building" -> {
                    paint.put("fill-color", "#1B2430")
                    paint.put("fill-outline-color", "#263344")
                }
                id == "building-3d" -> {
                    paint.put("fill-extrusion-color", "#212C3B")
                    paint.put("fill-extrusion-opacity", 0.88)
                }
                id.startsWith("boundary_") -> {
                    paint.put("line-color", "#364354")
                }
                type == "symbol" -> {
                    when {
                        id.startsWith("water") -> {
                            paint.put("text-color", "#6FA3D8")
                            paint.put("text-halo-color", "rgba(13, 19, 27, 0.92)")
                            paint.put("text-halo-width", 1.5)
                        }
                        id.startsWith("label_") -> {
                            paint.put("text-color", "#D6E1EE")
                            paint.put("text-halo-color", "#0D131B")
                            paint.put("text-halo-width", 1.6)
                        }
                        id.startsWith("highway-name") -> {
                            paint.put("text-color", "#9FB0C4")
                            paint.put("text-halo-color", "#0E141D")
                            paint.put("text-halo-width", 1.4)
                        }
                        id.startsWith("poi_") || id == "airport" -> {
                            val color = when (id) {
                                "poi_transit" -> "#64B5F6"
                                "poi_metro_entrance" -> "#4DB6AC"
                                else -> "#95A6BA"
                            }
                            paint.put("text-color", color)
                            paint.put("text-halo-color", "#0E141D")
                            paint.put("text-halo-width", 1.4)
                        }
                    }
                }
            }
        }
        return root.toString()
    }

    private fun ensureBundledMbtilesCopied(context: Context): File {
        val mbtilesFile = File(context.filesDir, BUNDLED_LOCAL_MBTILES_NAME)

        val expectedSize = try {
            context.assets.openFd(ASSET_MBTILES).use { it.length }
        } catch (_: Exception) {
            -1L
        }

        val needsCopy = !mbtilesFile.exists() ||
            mbtilesFile.length() == 0L ||
            (expectedSize > 0L && mbtilesFile.length() != expectedSize)

        if (needsCopy) {
            val tmpFile = File(context.filesDir, "$BUNDLED_LOCAL_MBTILES_NAME.tmp")
            context.assets.open(ASSET_MBTILES).use { input ->
                tmpFile.outputStream().buffered(64 * 1024).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            }
            if (mbtilesFile.exists()) {
                mbtilesFile.delete()
            }
            if (!tmpFile.renameTo(mbtilesFile)) {
                tmpFile.copyTo(mbtilesFile, overwrite = true)
                tmpFile.delete()
            }
        }
        return mbtilesFile
    }

    /**
     * Manually downloads the latest Greater Taipei OpenStreetMap 3D vector tiles from OpenFreeMap,
     * builds a brand-new versioned MBTiles SQLite archive (avoiding file lock conflicts with MapLibre's
     * open SQLite reader), and deletes superseded custom MBTiles files.
     */
    suspend fun downloadLatestTaipeiTiles(
        context: Context,
        onProgress: (completed: Int, total: Int) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        val httpClient = NetworkClient.getClient(context)
        val tileJsonReq = Request.Builder()
            .url("https://tiles.openfreemap.org/planet")
            .cacheControl(CacheControl.FORCE_NETWORK)
            .header("User-Agent", "TaipeiBusAndroid/1.0 (+https://github.com/CoinVeil4065852/TaipeiBus)")
            .build()

        val tileJsonStr = httpClient.newCall(tileJsonReq).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("無法取得圖磚伺服器資訊 (HTTP ${resp.code})")
            }
            resp.body.string()
        }

        val tileJson = JSONObject(tileJsonStr)
        val tilesArray = tileJson.getJSONArray("tiles")
        val tileTemplate = tilesArray.getString(0)
        val vectorLayersJson = JSONObject().apply {
            if (tileJson.has("vector_layers")) {
                put("vector_layers", tileJson.getJSONArray("vector_layers"))
            }
        }.toString()

        val coords = enumerateGreaterTaipeiTiles()
        val total = coords.size
        onProgress(0, total)

        val completedCounter = AtomicInteger(0)
        val lastProgressEmitMs = AtomicLong(0L)
        val semaphore = Semaphore(8)

        val downloadedTiles: List<DownloadedTile> = coroutineScope {
            coords.map { coord ->
                async {
                    semaphore.withPermit {
                        ensureActive()
                        val blob = fetchSingleTileGzipped(httpClient, tileTemplate, coord)
                        val done = completedCounter.incrementAndGet()
                        val now = System.currentTimeMillis()
                        val prev = lastProgressEmitMs.get()
                        if (done == total || done == 1 || (now - prev >= 60L && lastProgressEmitMs.compareAndSet(
                                prev,
                                now
                            ))
                        ) {
                            onProgress(done, total)
                        }
                        if (blob != null) DownloadedTile(coord.z, coord.x, coord.y, blob) else null
                    }
                }
            }.awaitAll().filterNotNull()
        }

        ensureActive()

        val timestamp = System.currentTimeMillis()
        val newFileName = "$CUSTOM_PREFIX$timestamp.mbtiles"
        val tmpDbFile = File(context.filesDir, "$newFileName.tmp")
        if (tmpDbFile.exists()) tmpDbFile.delete()

        var db: SQLiteDatabase? = null
        try {
            db = SQLiteDatabase.openOrCreateDatabase(tmpDbFile, null)
            db.disableWriteAheadLogging()
            db.rawQuery("PRAGMA journal_mode=DELETE;", null).close()

            db.execSQL("CREATE TABLE metadata (name text, value text);")
            db.execSQL(
                "CREATE TABLE tiles (zoom_level integer, tile_column integer, tile_row integer, tile_data blob);",
            )
            db.execSQL(
                "CREATE UNIQUE INDEX tile_index on tiles (zoom_level, tile_column, tile_row);",
            )

            db.beginTransaction()
            try {
                val metaStmt = db.compileStatement("INSERT INTO metadata (name, value) VALUES (?, ?);")
                val metaEntries = listOf(
                    "name" to "Taipei OpenStreetMap 3D Vector Tiles",
                    "type" to "baselayer",
                    "version" to "1.3",
                    "description" to "Updated Greater Taipei OpenStreetMap vector tiles with 3D buildings",
                    "format" to "pbf",
                    "minzoom" to MIN_ZOOM.toString(),
                    "maxzoom" to MAX_ZOOM.toString(),
                    "bounds" to "$MIN_LON,$MIN_LAT,$MAX_LON,$MAX_LAT",
                    "center" to "121.535,25.042,13",
                    "attribution" to "© OpenStreetMap contributors, OpenMapTiles, OpenFreeMap",
                    "json" to vectorLayersJson,
                )
                for ((k, v) in metaEntries) {
                    metaStmt.clearBindings()
                    metaStmt.bindString(1, k)
                    metaStmt.bindString(2, v)
                    metaStmt.executeInsert()
                }

                val tileStmt = db.compileStatement(
                    "INSERT OR REPLACE INTO tiles (zoom_level, tile_column, tile_row, tile_data) VALUES (?, ?, ?, ?);",
                )
                for (tile in downloadedTiles) {
                    val tmsRow = (1 shl tile.z) - 1 - tile.y
                    tileStmt.clearBindings()
                    tileStmt.bindLong(1, tile.z.toLong())
                    tileStmt.bindLong(2, tile.x.toLong())
                    tileStmt.bindLong(3, tmsRow.toLong())
                    tileStmt.bindBlob(4, tile.gzippedMvt)
                    tileStmt.executeInsert()
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        } catch (ce: CancellationException) {
            db?.close()
            db = null
            tmpDbFile.delete()
            File(context.filesDir, "$newFileName.tmp-journal").delete()
            throw ce
        } catch (e: Exception) {
            db?.close()
            db = null
            tmpDbFile.delete()
            File(context.filesDir, "$newFileName.tmp-journal").delete()
            throw e
        } finally {
            db?.close()
        }

        val finalDbFile = File(context.filesDir, newFileName)
        if (!tmpDbFile.renameTo(finalDbFile)) {
            tmpDbFile.copyTo(finalDbFile, overwrite = true)
            tmpDbFile.delete()
        }
        File(context.filesDir, "$newFileName.tmp-journal").delete()

        context.filesDir.listFiles()?.forEach { f ->
            if (f.name.startsWith(CUSTOM_PREFIX) && f.name != newFileName) {
                f.delete()
            }
        }

        newFileName
    }

    suspend fun deleteCustomUpdatedTiles(context: Context) = withContext(Dispatchers.IO) {
        context.filesDir.listFiles()?.forEach { f ->
            if (f.name.startsWith(CUSTOM_PREFIX)) {
                f.delete()
            }
        }
    }

    private suspend fun fetchSingleTileGzipped(
        httpClient: OkHttpClient,
        template: String,
        coord: TileCoord,
    ): ByteArray? {
        val url = template
            .replace("{z}", coord.z.toString())
            .replace("{x}", coord.x.toString())
            .replace("{y}", coord.y.toString())

        var lastError: Exception? = null
        repeat(3) {
            currentCoroutineContext().ensureActive()
            try {
                val req = Request.Builder()
                    .url(url)
                    .cacheControl(TILE_BULK_CACHE_CONTROL)
                    .header("User-Agent", "TaipeiBusAndroid/1.0 (+https://github.com/CoinVeil4065852/TaipeiBus)")
                    .header("Accept-Encoding", "gzip")
                    .build()

                httpClient.newCall(req).execute().use { resp ->
                    if (resp.code == 404 || resp.code == 204) return null
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Tile HTTP ${resp.code}")
                    }
                    val raw = resp.body.bytes()
                    if (raw.isEmpty()) return null
                    val isGzip = raw.size >= 2 &&
                        (raw[0].toInt() and 0xFF) == 0x1f &&
                        (raw[1].toInt() and 0xFF) == 0x8b
                    return if (isGzip) {
                        raw
                    } else {
                        val bos = ByteArrayOutputStream(raw.size)
                        GZIPOutputStream(bos).use { it.write(raw) }
                        bos.toByteArray()
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IllegalStateException("下載圖磚失敗 (${coord.z}/${coord.x}/${coord.y})")
    }

    private fun enumerateGreaterTaipeiTiles(): List<TileCoord> {
        val list = ArrayList<TileCoord>(512)
        for (z in MIN_ZOOM..MAX_ZOOM) {
            val (xMin, yMin) = lonLatToTileXY(MIN_LON, MAX_LAT, z)
            val (xMax, yMax) = lonLatToTileXY(MAX_LON, MIN_LAT, z)
            val pad = if (z in 5..13) 1 else 0
            val n = 1 shl z
            val x0 = (xMin - pad).coerceAtLeast(0)
            val x1 = (xMax + pad).coerceAtMost(n - 1)
            val y0 = (yMin - pad).coerceAtLeast(0)
            val y1 = (yMax + pad).coerceAtMost(n - 1)
            for (x in x0..x1) {
                for (y in y0..y1) {
                    list.add(TileCoord(z, x, y))
                }
            }
        }
        return list
    }

    private fun lonLatToTileXY(lon: Double, lat: Double, z: Int): Pair<Int, Int> {
        val n = 1 shl z
        val x = (((lon + 180.0) / 360.0) * n).toInt().coerceIn(0, n - 1)
        val latRad = Math.toRadians(lat)
        val y = (((1.0 - asinh(tan(latRad)) / Math.PI) / 2.0) * n).toInt().coerceIn(0, n - 1)
        return x to y
    }
}
