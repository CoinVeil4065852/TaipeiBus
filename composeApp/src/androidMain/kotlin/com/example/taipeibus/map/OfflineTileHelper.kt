package com.example.taipeibus.map

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.example.taipeibus.data.AppSettings
import com.example.taipeibus.data.NetworkClient
import com.example.taipeibus.shared.TaiwanMapBounds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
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

object OfflineTileHelper {

    const val TAIPEI_MAIN_STATION_LAT = MapDefaults.TAIPEI_MAIN_STATION_LAT
    const val TAIPEI_MAIN_STATION_LON = MapDefaults.TAIPEI_MAIN_STATION_LON

    private const val OPENFREEMAP_PLANET_URL = "https://tiles.openfreemap.org/planet"
    private const val ASSET_STYLE_JSON = "taipei_3d_style.json"
    private const val DARK_STYLE_CACHE_FILE_NAME = "dark_style_template_v3.bin"
    private const val DARK_STYLE_CACHE_MAGIC = 0x444B5354594C5633L // "DKSTYLV3"
    private const val LEGACY_DARK_STYLE_CACHE_FILE_NAME = "dark_style_template_v2.bin"
    private const val LEGACY_BUNDLED_LOCAL_MBTILES_NAME = "taipei_osm_3d_v1.mbtiles"
    private const val LEGACY_CUSTOM_PREFIX = "taipei_osm_3d_updated_"
    private const val OFFLINE_PREFIX = "taiwan_osm_3d_offline_"
    private const val MIN_ZOOM = 0
    private const val LAND_HIGH_ZOOM_START = 11
    private const val SQLITE_BATCH_SIZE = 64

    /**
     * Explicit CacheControl for bulk `.pbf` tile downloads so they bypass and never thrash
     * the shared HTTP cache.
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

    @Volatile
    private var legacyCleanupDone: Boolean = false

    suspend fun prepare3dStyleJson(
        context: Context,
        settings: AppSettings,
        isDarkTheme: Boolean = false,
    ): Pair<String, TileBundleStatus> = withContext(Dispatchers.IO) {
        cleanupLegacyTaipeiAssetsOnce(context)

        val customName = settings.customMbtilesFileName
            ?.takeIf { it.startsWith(OFFLINE_PREFIX) }
        val customFile = customName?.let { File(context.filesDir, it) }
        val hasOfflineMap = customFile != null && customFile.exists() && customFile.length() > 1024L

        val activeTemplate = if (isDarkTheme) {
            cachedDarkStyleTemplate ?: synchronized(this@OfflineTileHelper) {
                cachedDarkStyleTemplate ?: loadOrBuildDarkStyleTemplate(context).also {
                    cachedDarkStyleTemplate = it
                }
            }
        } else {
            loadLightStyleTemplate(context)
        }

        val resolvedStyle = if (hasOfflineMap) {
            activeTemplate.replace("__MBTILES_PATH__", customFile.absolutePath)
        } else {
            activeTemplate
                .replace("mbtiles://__MBTILES_PATH__", OPENFREEMAP_PLANET_URL)
                .replace(
                    "mbtiles:\\/\\/__MBTILES_PATH__",
                    OPENFREEMAP_PLANET_URL.replace("/", "\\/")
                )
        }

        val tier = if (hasOfflineMap) {
            if (customFile.name.contains("_${OfflineMapTier.TAIWAN_FULL_3D.fileTag}_")) {
                OfflineMapTier.TAIWAN_FULL_3D
            } else {
                OfflineMapTier.TAIWAN_STANDARD
            }
        } else {
            null
        }

        val status = TileBundleStatus(
            hasOfflineMap = hasOfflineMap,
            offlineTier = tier,
            fileSizeBytes = if (hasOfflineMap) customFile.length() else 0L,
            streamedCacheBytes = MapTileNetworkConfig.getStreamedCacheSizeBytes(context),
            lastUpdatedMillis = if (hasOfflineMap) settings.lastTileUpdateEpochMillis else 0L,
        )
        resolvedStyle to status
    }

    private fun cleanupLegacyTaipeiAssetsOnce(context: Context) {
        if (legacyCleanupDone) return
        synchronized(this) {
            if (legacyCleanupDone) return
            runCatching { File(context.filesDir, LEGACY_BUNDLED_LOCAL_MBTILES_NAME).delete() }
            runCatching {
                File(
                    context.filesDir,
                    "$LEGACY_BUNDLED_LOCAL_MBTILES_NAME.tmp"
                ).delete()
            }
            runCatching { File(context.cacheDir, LEGACY_DARK_STYLE_CACHE_FILE_NAME).delete() }
            context.filesDir.listFiles()?.forEach { f ->
                if (f.name.startsWith(LEGACY_CUSTOM_PREFIX)) {
                    runCatching { f.delete() }
                }
            }
            legacyCleanupDone = true
        }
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

    /**
     * Downloads Whole-Taiwan OpenStreetMap vector tiles within [TaiwanMapBounds] from OpenFreeMap,
     * streaming downloaded blobs into SQLite in small batches to avoid OOM.
     * - z0..10: all tiles intersecting [TaiwanMapBounds].
     * - z11..[tier].maxZoom: land-focused sub-boxes in [TaiwanMapBounds.LAND_SUB_BOXES], with pure-ocean
     *   tiles filled from a single fetched ocean sample tile so zoomed-out views stay gap-free.
     */
    suspend fun downloadTaiwanOfflineTiles(
        context: Context,
        tier: OfflineMapTier,
        onProgress: (completed: Int, total: Int) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        val httpClient = NetworkClient.getClient(context)
        val tileJsonReq = Request.Builder()
            .url(OPENFREEMAP_PLANET_URL)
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

        val downloadCoords = enumerateTaiwanDownloadTiles(tier.maxZoom)
        val landSet = downloadCoords.toHashSet()
        val total = downloadCoords.size
        onProgress(0, total)

        val timestamp = System.currentTimeMillis()
        val newFileName = "${OFFLINE_PREFIX}${tier.fileTag}_$timestamp.mbtiles"
        val tmpDbFile = File(context.filesDir, "$newFileName.tmp")
        if (tmpDbFile.exists()) tmpDbFile.delete()

        var db: SQLiteDatabase? = null
        try {
            db = SQLiteDatabase.openOrCreateDatabase(tmpDbFile, null)
            db.disableWriteAheadLogging()
            db.rawQuery("PRAGMA journal_mode=OFF;", null).close()
            db.execSQL("PRAGMA synchronous=OFF;")

            db.execSQL("CREATE TABLE metadata (name text, value text);")
            db.execSQL(
                "CREATE TABLE tiles (zoom_level integer, tile_column integer, tile_row integer, tile_data blob);",
            )

            val tileStmt = db.compileStatement(
                "INSERT OR REPLACE INTO tiles (zoom_level, tile_column, tile_row, tile_data) VALUES (?, ?, ?, ?);",
            )
            val dbMutex = Mutex()
            val pendingBatch = ArrayList<DownloadedTile>(SQLITE_BATCH_SIZE)

            fun flushBatchLocked(activeDb: SQLiteDatabase, force: Boolean) {
                if (pendingBatch.isEmpty()) return
                if (!force && pendingBatch.size < SQLITE_BATCH_SIZE) return
                activeDb.beginTransaction()
                try {
                    for (tile in pendingBatch) {
                        val tmsRow = (1 shl tile.z) - 1 - tile.y
                        tileStmt.clearBindings()
                        tileStmt.bindLong(1, tile.z.toLong())
                        tileStmt.bindLong(2, tile.x.toLong())
                        tileStmt.bindLong(3, tmsRow.toLong())
                        tileStmt.bindBlob(4, tile.gzippedMvt)
                        tileStmt.executeInsert()
                    }
                    activeDb.setTransactionSuccessful()
                } finally {
                    activeDb.endTransaction()
                    pendingBatch.clear()
                }
            }

            val oceanSampleCoord = TileCoord(
                z = 13,
                x = TaiwanMapBounds.lonLatToTileXY(122.05, 23.5, 13).first,
                y = TaiwanMapBounds.lonLatToTileXY(122.05, 23.5, 13).second,
            )
            val oceanSampleBlob = runCatching {
                fetchSingleTileGzipped(httpClient, tileTemplate, oceanSampleCoord)
            }.getOrNull()

            val completedCounter = AtomicInteger(0)
            val lastProgressEmitMs = AtomicLong(0L)
            val semaphore = Semaphore(12)
            val activeDb = db

            coroutineScope {
                downloadCoords.map { coord ->
                    async {
                        semaphore.withPermit {
                            ensureActive()
                            val blob = fetchSingleTileGzipped(httpClient, tileTemplate, coord)
                            if (blob != null) {
                                dbMutex.withLock {
                                    pendingBatch.add(
                                        DownloadedTile(
                                            coord.z,
                                            coord.x,
                                            coord.y,
                                            blob
                                        )
                                    )
                                    flushBatchLocked(activeDb, force = false)
                                }
                            }
                            val done = completedCounter.incrementAndGet()
                            val now = System.currentTimeMillis()
                            val prev = lastProgressEmitMs.get()
                            if (done == total || done == 1 || (now - prev >= 60L && lastProgressEmitMs.compareAndSet(
                                    prev,
                                    now,
                                ))
                            ) {
                                onProgress(done, total)
                            }
                        }
                    }
                }.awaitAll()
            }

            dbMutex.withLock {
                flushBatchLocked(activeDb, force = true)
            }

            ensureActive()

            if (oceanSampleBlob != null && oceanSampleBlob.isNotEmpty()) {
                val oceanCoords = enumerateTaiwanOceanFillTiles(tier.maxZoom, landSet)
                var idx = 0
                while (idx < oceanCoords.size) {
                    ensureActive()
                    val end = (idx + 1000).coerceAtMost(oceanCoords.size)
                    activeDb.beginTransaction()
                    try {
                        for (i in idx until end) {
                            val c = oceanCoords[i]
                            val tmsRow = (1 shl c.z) - 1 - c.y
                            tileStmt.clearBindings()
                            tileStmt.bindLong(1, c.z.toLong())
                            tileStmt.bindLong(2, c.x.toLong())
                            tileStmt.bindLong(3, tmsRow.toLong())
                            tileStmt.bindBlob(4, oceanSampleBlob)
                            tileStmt.executeInsert()
                        }
                        activeDb.setTransactionSuccessful()
                    } finally {
                        activeDb.endTransaction()
                    }
                    idx = end
                }
            }

            tileStmt.close()

            activeDb.execSQL(
                "CREATE UNIQUE INDEX tile_index on tiles (zoom_level, tile_column, tile_row);",
            )

            activeDb.beginTransaction()
            try {
                val metaStmt =
                    activeDb.compileStatement("INSERT INTO metadata (name, value) VALUES (?, ?);")
                val metaEntries = listOf(
                    "name" to "Taiwan OpenStreetMap 3D Vector Tiles (${tier.fileTag})",
                    "type" to "baselayer",
                    "version" to "2.0",
                    "description" to "Taiwan OpenStreetMap vector tiles within Taiwan bounds (${tier.fileTag})",
                    "format" to "pbf",
                    "minzoom" to MIN_ZOOM.toString(),
                    "maxzoom" to tier.maxZoom.toString(),
                    "bounds" to TaiwanMapBounds.BOUNDS_CSV,
                    "center" to "${TaiwanMapBounds.CENTER_LON},${TaiwanMapBounds.CENTER_LAT},8",
                    "attribution" to "© OpenStreetMap contributors, OpenMapTiles, OpenFreeMap",
                    "json" to vectorLayersJson,
                )
                for ((k, v) in metaEntries) {
                    metaStmt.clearBindings()
                    metaStmt.bindString(1, k)
                    metaStmt.bindString(2, v)
                    metaStmt.executeInsert()
                }
                metaStmt.close()
                activeDb.setTransactionSuccessful()
            } finally {
                activeDb.endTransaction()
            }

            activeDb.rawQuery("PRAGMA journal_mode=DELETE;", null).close()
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
            if ((f.name.startsWith(OFFLINE_PREFIX) && f.name != newFileName) ||
                f.name.startsWith(LEGACY_CUSTOM_PREFIX) ||
                f.name == LEGACY_BUNDLED_LOCAL_MBTILES_NAME
            ) {
                f.delete()
            }
        }

        newFileName
    }

    suspend fun deleteCustomUpdatedTiles(context: Context) = withContext(Dispatchers.IO) {
        context.filesDir.listFiles()?.forEach { f ->
            if (f.name.startsWith(OFFLINE_PREFIX) ||
                f.name.startsWith(LEGACY_CUSTOM_PREFIX) ||
                f.name == LEGACY_BUNDLED_LOCAL_MBTILES_NAME
            ) {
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

    private fun enumerateTaiwanDownloadTiles(maxZoom: Int): List<TileCoord> {
        val result = LinkedHashSet<TileCoord>(2048)
        for (z in MIN_ZOOM..maxZoom) {
            if (z < LAND_HIGH_ZOOM_START) {
                val (x0, y0) = TaiwanMapBounds.lonLatToTileXY(
                    TaiwanMapBounds.MIN_LON,
                    TaiwanMapBounds.MAX_LAT,
                    z
                )
                val (x1, y1) = TaiwanMapBounds.lonLatToTileXY(
                    TaiwanMapBounds.MAX_LON,
                    TaiwanMapBounds.MIN_LAT,
                    z
                )
                for (x in minOf(x0, x1)..maxOf(x0, x1)) {
                    for (y in minOf(y0, y1)..maxOf(y0, y1)) {
                        if (TaiwanMapBounds.isTileWithinTaiwan(z, x, y)) {
                            result.add(TileCoord(z, x, y))
                        }
                    }
                }
            } else {
                for (box in TaiwanMapBounds.LAND_SUB_BOXES) {
                    val (x0, y0) = TaiwanMapBounds.lonLatToTileXY(box.minLon, box.maxLat, z)
                    val (x1, y1) = TaiwanMapBounds.lonLatToTileXY(box.maxLon, box.minLat, z)
                    for (x in minOf(x0, x1)..maxOf(x0, x1)) {
                        for (y in minOf(y0, y1)..maxOf(y0, y1)) {
                            if (TaiwanMapBounds.isTileWithinTaiwan(z, x, y)) {
                                result.add(TileCoord(z, x, y))
                            }
                        }
                    }
                }
            }
        }
        return result.toList()
    }

    private fun enumerateTaiwanOceanFillTiles(
        maxZoom: Int,
        landSet: Set<TileCoord>,
    ): List<TileCoord> {
        val out = ArrayList<TileCoord>(4096)
        for (z in LAND_HIGH_ZOOM_START..maxZoom) {
            val (x0, y0) = TaiwanMapBounds.lonLatToTileXY(
                TaiwanMapBounds.MIN_LON,
                TaiwanMapBounds.MAX_LAT,
                z
            )
            val (x1, y1) = TaiwanMapBounds.lonLatToTileXY(
                TaiwanMapBounds.MAX_LON,
                TaiwanMapBounds.MIN_LAT,
                z
            )
            for (x in minOf(x0, x1)..maxOf(x0, x1)) {
                for (y in minOf(y0, y1)..maxOf(y0, y1)) {
                    val coord = TileCoord(z, x, y)
                    if (!landSet.contains(coord) && TaiwanMapBounds.isTileWithinTaiwan(z, x, y)) {
                        out.add(coord)
                    }
                }
            }
        }
        return out
    }
}
