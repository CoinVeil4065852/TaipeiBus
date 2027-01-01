package com.example.taipeibus.map

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.example.taipeibus.shared.TaiwanMapBounds
import com.google.gson.JsonArray
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.maplibre.android.MapLibre
import org.maplibre.android.module.http.HttpRequestUtil
import org.maplibre.android.offline.OfflineManager
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Configures MapLibre Native's HTTP stack with:
 * - A dedicated 256 MB OkHttp disk cache isolated from transit API calls.
 * - Pre-network rejection (`204 No Content`) of OpenFreeMap vector tiles outside [TaiwanMapBounds].
 * - TileJSON `"bounds"` rewriting (via Gson in an application interceptor so gzip is already decoded).
 * - Aggressive 30-day immutable `Cache-Control` overrides for streamed tiles and glyphs, plus
 *   stale-cache fallback when offline.
 * - A 256 MB MapLibre ambient SQLite cache limit.
 */
object MapTileNetworkConfig {

    private const val TILE_HOST = "tiles.openfreemap.org"
    private const val TILE_CACHE_DIR_NAME = "map_tile_http_cache"
    private const val TILE_HTTP_CACHE_MAX_BYTES = 256L * 1024L * 1024L
    private const val AMBIENT_CACHE_MAX_BYTES = 256L * 1024L * 1024L
    private const val CONNECT_TIMEOUT_SEC = 15L
    private const val READ_TIMEOUT_SEC = 30L
    private const val IMMUTABLE_CACHE_HEADER = "public, max-age=2592000, immutable"
    private const val TILEJSON_CACHE_HEADER = "public, max-age=21600"

    private val PBF_TILE_PATH_REGEX = Regex(""".*/(\d+)/(\d+)/(\d+)\.pbf$""")
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    private val EMPTY_BODY = ByteArray(0)

    @Volatile
    private var initialized = false

    @Volatile
    private var tileHttpClient: OkHttpClient? = null

    fun ensureInitialized(context: Context) {
        if (initialized) return
        val appContext = context.applicationContext
        if (Looper.myLooper() != Looper.getMainLooper()) {
            Handler(Looper.getMainLooper()).post { ensureInitialized(appContext) }
            return
        }
        synchronized(this) {
            if (initialized) return
            // HttpRequestImpl.<clinit> calls MapLibre.getApplicationContext(); initialize MapLibre
            // on the main thread before touching HttpRequestUtil.
            MapLibre.getInstance(appContext)
            val cacheDir = File(appContext.cacheDir, TILE_CACHE_DIR_NAME)
            val cache = Cache(cacheDir, TILE_HTTP_CACHE_MAX_BYTES)
            val client = OkHttpClient.Builder()
                .cache(cache)
                .connectTimeout(CONNECT_TIMEOUT_SEC, TimeUnit.SECONDS)
                .readTimeout(READ_TIMEOUT_SEC, TimeUnit.SECONDS)
                .addInterceptor(taiwanBoundsAndOfflineFallbackInterceptor())
                .addNetworkInterceptor(aggressiveCacheControlInterceptor())
                .build()

            tileHttpClient = client
            HttpRequestUtil.setOkHttpClient(client)
            configureAmbientCacheOnMainThread(appContext)
            initialized = true
        }
    }

    private fun configureAmbientCacheOnMainThread(appContext: Context) {
        val action = Runnable {
            runCatching {
                OfflineManager.getInstance(appContext)
                    .setMaximumAmbientCacheSize(AMBIENT_CACHE_MAX_BYTES, null)
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action.run()
        } else {
            Handler(Looper.getMainLooper()).post(action)
        }
    }

    private fun taiwanBoundsAndOfflineFallbackInterceptor(): Interceptor = Interceptor { chain ->
        val request = chain.request()
        val url = request.url

        if (isOpenFreeMapHost(url) && !isAllowedMapTileUrl(url)) {
            return@Interceptor Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(204)
                .message("Outside Taiwan tile bounds")
                .body(EMPTY_BODY.toResponseBody(null))
                .build()
        }

        val response = try {
            chain.proceed(request)
        } catch (ioe: IOException) {
            if (isOpenFreeMapHost(url) && request.method.equals("GET", ignoreCase = true)) {
                val offlineReq = request.newBuilder()
                    .cacheControl(
                        CacheControl.Builder()
                            .onlyIfCached()
                            .maxStale(365, TimeUnit.DAYS)
                            .build(),
                    )
                    .build()
                runCatching { chain.proceed(offlineReq) }.getOrElse { throw ioe }
            } else {
                throw ioe
            }
        }

        if (isOpenFreeMapTileJsonUrl(url) && response.isSuccessful) {
            val rawBody = runCatching { response.body.string() }.getOrNull()
            if (rawBody != null) {
                val rewritten = rewriteTileJsonBoundsToTaiwan(rawBody)
                return@Interceptor response.newBuilder()
                    .removeHeader("Content-Encoding")
                    .removeHeader("Content-Length")
                    .body(rewritten.toResponseBody(JSON_MEDIA_TYPE))
                    .build()
            }
        }

        response
    }

    private fun aggressiveCacheControlInterceptor(): Interceptor = Interceptor { chain ->
        val response = chain.proceed(chain.request())
        val url = response.request.url
        if (!response.isSuccessful || response.code != 200 || !isOpenFreeMapHost(url)) {
            return@Interceptor response
        }

        val headerValue = when {
            isOpenFreeMapTileJsonUrl(url) -> TILEJSON_CACHE_HEADER
            url.encodedPath.endsWith(".pbf", ignoreCase = true) -> IMMUTABLE_CACHE_HEADER
            else -> return@Interceptor response
        }

        response.newBuilder()
            .header("Cache-Control", headerValue)
            .removeHeader("Pragma")
            .removeHeader("Expires")
            .build()
    }

    private fun isOpenFreeMapHost(url: HttpUrl): Boolean {
        return url.host.equals(TILE_HOST, ignoreCase = true)
    }

    private fun isOpenFreeMapTileJsonUrl(url: HttpUrl): Boolean {
        if (!isOpenFreeMapHost(url)) return false
        val path = url.encodedPath
        return path == "/planet" || path == "/planet/"
    }

    internal fun isAllowedMapTileUrl(url: String): Boolean {
        val parsed = runCatching { java.net.URI(url) }.getOrNull() ?: return true
        val host = parsed.host ?: return true
        if (!host.equals(TILE_HOST, ignoreCase = true)) return true
        return isAllowedOpenFreeMapPath(parsed.rawPath ?: "")
    }

    private fun isAllowedMapTileUrl(url: HttpUrl): Boolean {
        if (!isOpenFreeMapHost(url)) return true
        return isAllowedOpenFreeMapPath(url.encodedPath)
    }

    private fun isAllowedOpenFreeMapPath(path: String): Boolean {
        if (path.startsWith("/fonts/", ignoreCase = true)) return true
        if (path == "/planet" || path == "/planet/") return true
        val match = PBF_TILE_PATH_REGEX.matchEntire(path) ?: return true
        val z = match.groupValues[1].toIntOrNull() ?: return true
        val x = match.groupValues[2].toIntOrNull() ?: return true
        val y = match.groupValues[3].toIntOrNull() ?: return true
        return TaiwanMapBounds.isTileWithinTaiwan(z, x, y)
    }

    internal fun rewriteTileJsonBoundsToTaiwan(json: String): String {
        return runCatching {
            val element = JsonParser.parseString(json)
            if (!element.isJsonObject) return@runCatching json
            val obj = element.asJsonObject
            val bounds = JsonArray().apply {
                add(TaiwanMapBounds.MIN_LON)
                add(TaiwanMapBounds.MIN_LAT)
                add(TaiwanMapBounds.MAX_LON)
                add(TaiwanMapBounds.MAX_LAT)
            }
            obj.add("bounds", bounds)
            obj.toString()
        }.getOrDefault(json)
    }

    fun getStreamedCacheSizeBytes(context: Context): Long {
        val appContext = context.applicationContext
        var total = 0L
        total += directorySizeBytes(File(appContext.cacheDir, TILE_CACHE_DIR_NAME))
        listOf(appContext.filesDir, appContext.cacheDir).forEach { dir ->
            dir.listFiles()?.forEach { f ->
                if (f.isFile && f.name.startsWith("mbgl-offline.db")) {
                    total += f.length()
                }
            }
        }
        return total
    }

    suspend fun clearStreamedCache(context: Context) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        runCatching { tileHttpClient?.cache?.evictAll() }
        val cacheDir = File(appContext.cacheDir, TILE_CACHE_DIR_NAME)
        if (cacheDir.exists()) {
            cacheDir.listFiles()?.forEach { it.delete() }
        }
        withContext(Dispatchers.Main) {
            runCatching {
                OfflineManager.getInstance(appContext).clearAmbientCache(null)
            }
        }
    }

    private fun directorySizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        var sum = 0L
        dir.listFiles()?.forEach { child ->
            sum += directorySizeBytes(child)
        }
        return sum
    }
}
