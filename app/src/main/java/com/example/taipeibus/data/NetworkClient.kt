package com.example.taipeibus.data

import android.content.Context
import okhttp3.Cache
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Singleton providing a single shared [OkHttpClient] across the application,
 * configured with a 20MB disk HTTP cache in `context.cacheDir/http_cache`,
 * a 15-second connect timeout, and a 25-second read timeout.
 */
object NetworkClient {

    private const val DISK_CACHE_MAX_BYTES = 20L * 1024L * 1024L // 20 MB
    private const val CONNECT_TIMEOUT_SEC = 15L
    private const val READ_TIMEOUT_SEC = 45L

    @Volatile
    private var cachedClient: OkHttpClient? = null

    @Volatile
    private var hasDiskCache: Boolean = false

    fun getClient(context: Context? = null): OkHttpClient {
        val current = cachedClient
        if (current != null && (hasDiskCache || context == null)) {
            return current
        }
        return synchronized(this) {
            val again = cachedClient
            if (again != null && (hasDiskCache || context == null)) {
                return@synchronized again
            }
            val builder = (again?.newBuilder() ?: OkHttpClient.Builder())
                .connectTimeout(CONNECT_TIMEOUT_SEC, TimeUnit.SECONDS)
                .readTimeout(READ_TIMEOUT_SEC, TimeUnit.SECONDS)

            if (context != null) {
                val cacheDir = File(context.applicationContext.cacheDir, "http_cache")
                builder.cache(Cache(cacheDir, DISK_CACHE_MAX_BYTES))
                hasDiskCache = true
            }

            builder.build().also { cachedClient = it }
        }
    }
}
