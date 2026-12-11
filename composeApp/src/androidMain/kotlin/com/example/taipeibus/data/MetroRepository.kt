package com.example.taipeibus.data

import android.content.Context
import com.example.taipeibus.data.util.nextDoubleSafe
import com.example.taipeibus.data.util.nextStringSafe
import com.example.taipeibus.platform.PlatformMetroDataSource
import com.google.gson.stream.JsonReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.nio.charset.StandardCharsets

class AndroidMetroDataSource(context: Context) : PlatformMetroDataSource {
    private val appContext = context.applicationContext

    override suspend fun loadMetroBundle(): MetroGeoJsonBundle {
        return MetroRepository.loadMetroBundle(appContext)
    }
}

/**
 * Loads Taipei Metro lines, stations, numbered exits, and zoomed-in station concourse/corridor
 * structure footprints from the bundled `taipei_metro.json` asset, caching the serialized
 * GeoJSON bundle on disk (`cacheDir`) keyed by the installed APK fingerprint.
 */
object MetroRepository {

    private const val ASSET_FILE_NAME = "taipei_metro.json"
    private const val DISK_CACHE_FILE_NAME = "metro_geojson_bundle_v1.bin"
    private const val CACHE_MAGIC = 0x4D4554524F5F5631L // "METRO_V1"
    private const val MAX_CACHE_STRING_BYTES = 16 * 1024 * 1024

    private val loadMutex = Mutex()

    @Volatile
    private var cachedBundle: MetroGeoJsonBundle? = null

    suspend fun loadMetroBundle(context: Context): MetroGeoJsonBundle =
        withContext(Dispatchers.IO) {
            cachedBundle?.let { return@withContext it }
            loadMutex.withLock {
                cachedBundle?.let { return@withLock it }
                val appContext = context.applicationContext
                val apkFile = runCatching { File(appContext.packageCodePath) }.getOrNull()
                val apkLastModified = apkFile?.lastModified() ?: 0L
                val apkLength = apkFile?.length() ?: 0L
                val cacheFile = File(appContext.cacheDir, DISK_CACHE_FILE_NAME)

                if (apkLength > 0L && cacheFile.exists() && cacheFile.length() > 24L) {
                    val diskLoaded = runCatching {
                        BufferedInputStream(cacheFile.inputStream(), 32 * 1024).use { input ->
                            deserializeBundle(input, apkLastModified, apkLength)
                        }
                    }.getOrNull()
                    if (diskLoaded != null) {
                        cachedBundle = diskLoaded
                        return@withLock diskLoaded
                    }
                }

                val built = withContext(Dispatchers.Default) {
                    parseAndBuildMetroBundle(appContext)
                }

                if (apkLength > 0L) {
                    runCatching {
                        val tmpFile = File(appContext.cacheDir, "$DISK_CACHE_FILE_NAME.tmp")
                        BufferedOutputStream(tmpFile.outputStream(), 32 * 1024).use { output ->
                            serializeBundle(output, built, apkLastModified, apkLength)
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

                cachedBundle = built
                built
            }
        }

    private fun parseAndBuildMetroBundle(appContext: Context): MetroGeoJsonBundle {
        val routes = ArrayList<RawMetroRoute>(24)
        val stations = ArrayList<RawMetroStation>(140)
        val exits = ArrayList<RawMetroExit>(400)

        appContext.assets.open(ASSET_FILE_NAME).use { input ->
            JsonReader(InputStreamReader(input, StandardCharsets.UTF_8)).use { reader ->
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "routes" -> {
                            reader.beginArray()
                            while (reader.hasNext()) {
                                var name = ""
                                val segs = ArrayList<List<Pair<Double, Double>>>()
                                reader.beginObject()
                                while (reader.hasNext()) {
                                    when (reader.nextName()) {
                                        "n" -> name = reader.nextStringSafe()
                                        "l" -> {
                                            reader.beginArray()
                                            while (reader.hasNext()) {
                                                val pts = ArrayList<Pair<Double, Double>>()
                                                reader.beginArray()
                                                while (reader.hasNext()) {
                                                    reader.beginArray()
                                                    val lon = reader.nextDoubleSafe()
                                                    val lat = reader.nextDoubleSafe()
                                                    while (reader.hasNext()) reader.skipValue()
                                                    reader.endArray()
                                                    if (!lon.isNaN() && !lat.isNaN()) {
                                                        pts.add(lon to lat)
                                                    }
                                                }
                                                reader.endArray()
                                                if (pts.size >= 2) segs.add(pts)
                                            }
                                            reader.endArray()
                                        }

                                        else -> reader.skipValue()
                                    }
                                }
                                reader.endObject()
                                if (segs.isNotEmpty()) {
                                    routes.add(
                                        RawMetroRoute(
                                            name = name,
                                            colorHex = MetroGeoJsonBuilder.resolveMetroLineColorHex(name),
                                            segments = segs,
                                        ),
                                    )
                                }
                            }
                            reader.endArray()
                        }

                        "stations" -> {
                            reader.beginArray()
                            while (reader.hasNext()) {
                                var name = ""
                                var lon = Double.NaN
                                var lat = Double.NaN
                                reader.beginObject()
                                while (reader.hasNext()) {
                                    when (reader.nextName()) {
                                        "n" -> name = reader.nextStringSafe()
                                        "c" -> {
                                            reader.beginArray()
                                            lon = reader.nextDoubleSafe()
                                            lat = reader.nextDoubleSafe()
                                            while (reader.hasNext()) reader.skipValue()
                                            reader.endArray()
                                        }

                                        else -> reader.skipValue()
                                    }
                                }
                                reader.endObject()
                                if (name.isNotBlank() && !lon.isNaN() && !lat.isNaN()) {
                                    stations.add(
                                        RawMetroStation(
                                            name = name,
                                            lon = lon,
                                            lat = lat,
                                        ),
                                    )
                                }
                            }
                            reader.endArray()
                        }

                        "exits" -> {
                            reader.beginArray()
                            while (reader.hasNext()) {
                                var name = ""
                                var rawBadge = ""
                                var lon = Double.NaN
                                var lat = Double.NaN
                                reader.beginObject()
                                while (reader.hasNext()) {
                                    when (reader.nextName()) {
                                        "n" -> name = reader.nextStringSafe()
                                        "b" -> rawBadge = reader.nextStringSafe()
                                        "c" -> {
                                            reader.beginArray()
                                            lon = reader.nextDoubleSafe()
                                            lat = reader.nextDoubleSafe()
                                            while (reader.hasNext()) reader.skipValue()
                                            reader.endArray()
                                        }

                                        else -> reader.skipValue()
                                    }
                                }
                                reader.endObject()
                                if (!lon.isNaN() && !lat.isNaN()) {
                                    exits.add(
                                        RawMetroExit(
                                            fullName = name,
                                            badge = MetroGeoJsonBuilder.normalizeExitBadge(rawBadge, name),
                                            lon = lon,
                                            lat = lat,
                                        ),
                                    )
                                }
                            }
                            reader.endArray()
                        }

                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
            }
        }

        return MetroGeoJsonBuilder.buildBundle(
            routes = routes,
            stations = stations,
            exits = exits,
        )
    }

    internal fun serializeBundle(
        output: OutputStream,
        bundle: MetroGeoJsonBundle,
        apkLastModified: Long,
        apkLength: Long,
    ) {
        val dos = DataOutputStream(output)
        dos.writeLong(CACHE_MAGIC)
        dos.writeLong(apkLastModified)
        dos.writeLong(apkLength)
        writeLargeUtf8(dos, bundle.linesGeoJson)
        writeLargeUtf8(dos, bundle.structuresGeoJson)
        writeLargeUtf8(dos, bundle.stationsGeoJson)
        writeLargeUtf8(dos, bundle.exitsGeoJson)
        dos.writeInt(bundle.exitBadges.size)
        for (badge in bundle.exitBadges) {
            writeLargeUtf8(dos, badge)
        }
        dos.flush()
    }

    internal fun deserializeBundle(
        input: InputStream,
        expectedApkLastModified: Long,
        expectedApkLength: Long,
    ): MetroGeoJsonBundle? {
        val dis = DataInputStream(input)
        if (dis.readLong() != CACHE_MAGIC) return null
        if (dis.readLong() != expectedApkLastModified) return null
        if (dis.readLong() != expectedApkLength) return null
        val linesGeoJson = readLargeUtf8(dis) ?: return null
        val structuresGeoJson = readLargeUtf8(dis) ?: return null
        val stationsGeoJson = readLargeUtf8(dis) ?: return null
        val exitsGeoJson = readLargeUtf8(dis) ?: return null
        val badgeCount = dis.readInt()
        if (badgeCount < 0 || badgeCount > 10_000) return null
        val badges = LinkedHashSet<String>(badgeCount)
        repeat(badgeCount) {
            val badge = readLargeUtf8(dis) ?: return null
            badges.add(badge)
        }
        return MetroGeoJsonBundle(
            linesGeoJson = linesGeoJson,
            structuresGeoJson = structuresGeoJson,
            stationsGeoJson = stationsGeoJson,
            exitsGeoJson = exitsGeoJson,
            exitBadges = badges,
        )
    }

    private fun writeLargeUtf8(dos: DataOutputStream, value: String) {
        val bytes = value.toByteArray(StandardCharsets.UTF_8)
        dos.writeInt(bytes.size)
        dos.write(bytes)
    }

    private fun readLargeUtf8(dis: DataInputStream): String? {
        val len = dis.readInt()
        if (len < 0 || len > MAX_CACHE_STRING_BYTES) return null
        val bytes = ByteArray(len)
        dis.readFully(bytes)
        return String(bytes, StandardCharsets.UTF_8)
    }
}
