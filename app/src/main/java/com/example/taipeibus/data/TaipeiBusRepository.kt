package com.example.taipeibus.data

import android.content.Context
import com.example.taipeibus.BuildConfig
import com.example.taipeibus.proto.v1.BatchRouteShapesResponse
import com.example.taipeibus.proto.v1.BusSearchResponse
import com.example.taipeibus.proto.v1.RouteShapeResponse
import com.example.taipeibus.proto.v1.StaticBundle
import com.example.taipeibus.proto.v1.YouBikeStaticCatalog
import com.example.taipeibus.shared.CoordPacker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.maplibre.geojson.Point
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class CachedLiveSnapshot(
    val buses: List<BusInfo>,
    val routeActiveCounts: Map<Int, RouteActiveCountInfo>,
    val busUpdateTime: String,
    val totalActiveBuses: Int,
)

class TaipeiBusRepository(
    context: Context,
    private val baseUrl: String = BuildConfig.BACKEND_BASE_URL,
    private val apiKey: String = BuildConfig.BACKEND_API_KEY,
) {
    private val appContext = context.applicationContext
    private val legacyCacheDir = File(appContext.cacheDir, "taipei_bus_backend")
    private val localDb = TaipeiBusLocalCacheDb(appContext)
    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val client: OkHttpClient = NetworkClient.getClient(appContext)
    private val staticMutex = Mutex()
    private val youBikeCatalogMutex = Mutex()
    private val shapeFetchMutex = Mutex()
    private val livePersistMutex = Mutex()
    private val revalidatingShapeIds = ConcurrentHashMap.newKeySet<Int>()

    @Volatile
    private var routesById: Map<Int, BusRouteMeta> = emptyMap()

    @Volatile
    private var routesByPathAttr: Map<Int, BusRouteMeta> = emptyMap()

    @Volatile
    private var uniqueRoutesList: List<BusRouteMeta> = emptyList()

    @Volatile
    private var uniqueStopsList: List<BusStopSearchResult> = emptyList()

    @Volatile
    private var stopsByRoute: Map<Int, List<BusStop>> = emptyMap()

    @Volatile
    private var stopById: Map<Int, BusStop> = emptyMap()

    @Volatile
    private var stopsByNameZh: Map<String, List<BusStop>> = emptyMap()

    @Volatile
    private var staticBundleLoadedAtMs: Long = 0L

    @Volatile
    private var youBikeCatalogLoadedAtMs: Long = 0L

    @Volatile
    private var hasYouBikeStaticCatalog: Boolean = false

    private val shapesByRouteId = ConcurrentHashMap<Int, List<DecodedRouteShape>>(64)
    private val shapesBySubRouteId = ConcurrentHashMap<Int, List<DecodedRouteShape>>(64)

    fun getCachedRoutes(): List<BusRouteMeta> = uniqueRoutesList

    fun getCachedRoutesById(): Map<Int, BusRouteMeta> = routesById

    fun getCachedRoutesByPathAttr(): Map<Int, BusRouteMeta> = routesByPathAttr

    fun getCachedStops(): List<BusStopSearchResult> = uniqueStopsList

    fun hasCachedYouBikeCatalog(): Boolean = hasYouBikeStaticCatalog

    fun close() {
        repoScope.cancel()
        runCatching { localDb.close() }
    }

    /**
     * Hydrates the static route + stop catalog directly from persistent SQLite storage on cold
     * start with zero network wait. Also migrates legacy `cacheDir/static_bundle.pb` once if found.
     */
    suspend fun hydrateStaticBundleFromDisk(): Boolean = withContext(Dispatchers.IO) {
        if (uniqueRoutesList.isNotEmpty()) return@withContext true
        val record = runCatching { localDb.getBlob(TaipeiBusLocalCacheDb.KEY_STATIC_BUNDLE) }.getOrNull()
        if (record != null && record.bytes.isNotEmpty()) {
            val ok = runCatching {
                applyStaticBundle(StaticBundle.ADAPTER.decode(record.bytes))
            }.isSuccess
            if (ok) {
                return@withContext true
            }
        }
        val legacyBundle = File(legacyCacheDir, "static_bundle.pb")
        if (legacyBundle.isFile && legacyBundle.length() > 0L) {
            return@withContext runCatching {
                val bytes = legacyBundle.readBytes()
                val etag = File(legacyCacheDir, "static_bundle.etag")
                    .takeIf { it.isFile }?.readText()?.trim().orEmpty()
                applyStaticBundle(StaticBundle.ADAPTER.decode(bytes))
                localDb.putBlob(
                    key = TaipeiBusLocalCacheDb.KEY_STATIC_BUNDLE,
                    bytes = bytes,
                    etag = etag,
                    updatedAtMs = legacyBundle.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis(),
                )
                true
            }.getOrDefault(false)
        }
        false
    }

    suspend fun loadCachedYouBikeStations(): List<YouBikeStation> = withContext(Dispatchers.IO) {
        val list = runCatching { localDb.loadAllYouBikeStations() }.getOrDefault(emptyList())
        if (list.isNotEmpty()) {
            hasYouBikeStaticCatalog = true
        }
        list
    }

    suspend fun loadCachedLiveSnapshot(): CachedLiveSnapshot = withContext(Dispatchers.IO) {
        val meta = runCatching { localDb.loadLiveMetadata() }.getOrDefault(CachedLiveMetadata("", 0))
        val buses = runCatching { localDb.loadCachedBuses(routesById, routesByPathAttr) }.getOrDefault(emptyList())
        val counts = runCatching { localDb.loadRouteActiveCounts() }.getOrDefault(emptyMap())
        CachedLiveSnapshot(
            buses = buses,
            routeActiveCounts = counts,
            busUpdateTime = meta.busUpdateTime,
            totalActiveBuses = meta.totalActiveBuses,
        )
    }

    suspend fun persistLiveStateSnapshot(
        buses: List<BusInfo>,
        youBikeStations: List<YouBikeStation>,
        routeActiveCounts: Map<Int, RouteActiveCountInfo>,
        busUpdateTime: String,
        totalActiveBuses: Int,
        persistBuses: Boolean,
        persistYouBike: Boolean,
        persistCounts: Boolean,
    ) = withContext(Dispatchers.IO) {
        livePersistMutex.withLock {
            val now = System.currentTimeMillis()
            if (persistBuses && buses.isNotEmpty()) {
                runCatching { localDb.replaceCachedBuses(buses, now) }
            }
            if (persistYouBike && youBikeStations.isNotEmpty()) {
                runCatching { localDb.upsertYouBikeStationsBatch(youBikeStations, now) }
            }
            if (persistCounts && routeActiveCounts.isNotEmpty()) {
                runCatching { localDb.replaceRouteActiveCounts(routeActiveCounts) }
            }
            if (busUpdateTime.isNotBlank() || totalActiveBuses > 0) {
                runCatching { localDb.saveLiveMetadata(busUpdateTime, totalActiveBuses) }
            }
        }
    }

    /**
     * Incrementally persists only dirty buses, YouBike stations, and route active counts
     * inside [livePersistMutex] to guarantee ordered writes and eliminate full-table rewrites.
     */
    suspend fun persistIncrementalLiveState(
        fullBusReplace: Boolean,
        fullBuses: List<BusInfo>,
        busUpserts: List<BusInfo>,
        busRemovedIds: Collection<String>,
        fullYouBikeReplace: Boolean,
        fullYouBikeStations: List<YouBikeStation>,
        youBikeFullUpserts: List<YouBikeStation>,
        youBikeAvailabilityUpserts: List<YouBikeStation>,
        youBikeRemovedNos: Collection<String>,
        fullRouteCountsReplace: Boolean,
        fullRouteActiveCounts: Map<Int, RouteActiveCountInfo>,
        routeCountUpserts: List<RouteActiveCountInfo>,
        routeCountRemovedIds: Collection<Int>,
        busUpdateTime: String,
        totalActiveBuses: Int,
        persistMetadata: Boolean,
    ) = withContext(Dispatchers.IO) {
        livePersistMutex.withLock {
            val now = System.currentTimeMillis()
            if (fullBusReplace) {
                if (fullBuses.isNotEmpty()) {
                    runCatching { localDb.replaceCachedBuses(fullBuses, now) }
                }
            } else if (busUpserts.isNotEmpty() || busRemovedIds.isNotEmpty()) {
                runCatching { localDb.applyIncrementalBusChanges(busUpserts, busRemovedIds, now) }
            }

            if (fullYouBikeReplace) {
                if (fullYouBikeStations.isNotEmpty()) {
                    runCatching { localDb.upsertYouBikeStationsBatch(fullYouBikeStations, now) }
                }
            } else if (
                youBikeFullUpserts.isNotEmpty() ||
                youBikeAvailabilityUpserts.isNotEmpty() ||
                youBikeRemovedNos.isNotEmpty()
            ) {
                runCatching {
                    localDb.applyIncrementalYouBikeChanges(
                        fullUpserts = youBikeFullUpserts,
                        availabilityUpserts = youBikeAvailabilityUpserts,
                        removedStationNos = youBikeRemovedNos,
                        nowMs = now,
                    )
                }
            }

            if (fullRouteCountsReplace) {
                if (fullRouteActiveCounts.isNotEmpty()) {
                    runCatching { localDb.replaceRouteActiveCounts(fullRouteActiveCounts) }
                }
            } else if (routeCountUpserts.isNotEmpty() || routeCountRemovedIds.isNotEmpty()) {
                runCatching {
                    localDb.applyIncrementalRouteActiveCountChanges(
                        upserts = routeCountUpserts,
                        removedRouteIds = routeCountRemovedIds,
                    )
                }
            }

            if (persistMetadata && (busUpdateTime.isNotBlank() || totalActiveBuses > 0)) {
                runCatching { localDb.saveLiveMetadata(busUpdateTime, totalActiveBuses) }
            }
        }
    }

    /**
     * Ensures the compact Protobuf [StaticBundle] is loaded into memory and revalidated.
     * Persists in non-evictable SQLite (`kv_blobs`) with `If-None-Match` (`304 Not Modified`)
     * and stale-while-revalidate offline fallback.
     */
    suspend fun ensureStaticBundleLoaded(forceRefresh: Boolean = false) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!forceRefresh &&
            uniqueRoutesList.isNotEmpty() &&
            (now - staticBundleLoadedAtMs) < STATIC_REFRESH_INTERVAL_MS
        ) {
            return@withContext
        }

        staticMutex.withLock {
            val lockedNow = System.currentTimeMillis()
            if (!forceRefresh &&
                uniqueRoutesList.isNotEmpty() &&
                (lockedNow - staticBundleLoadedAtMs) < STATIC_REFRESH_INTERVAL_MS
            ) {
                return@withLock
            }

            // First hydrate immediately from SQLite if memory is empty
            if (uniqueRoutesList.isEmpty()) {
                hydrateStaticBundleFromDisk()
            }

            val cachedRecord = runCatching {
                localDb.getBlob(TaipeiBusLocalCacheDb.KEY_STATIC_BUNDLE)
            }.getOrNull()

            if (!forceRefresh &&
                cachedRecord != null &&
                uniqueRoutesList.isNotEmpty() &&
                (lockedNow - cachedRecord.updatedAtMs) < STATIC_REFRESH_INTERVAL_MS
            ) {
                staticBundleLoadedAtMs = cachedRecord.updatedAtMs
                return@withLock
            }

            val reqBuilder = newRequestBuilder("$baseUrl/v1/static/bundle")
            val savedEtag = cachedRecord?.etag.orEmpty()
            if (savedEtag.isNotBlank() && cachedRecord != null && cachedRecord.bytes.isNotEmpty()) {
                reqBuilder.header("If-None-Match", savedEtag)
            }

            try {
                client.newCall(reqBuilder.build()).execute().use { response ->
                    when {
                        response.code == 304 -> {
                            val ts = System.currentTimeMillis()
                            if (uniqueRoutesList.isEmpty() && cachedRecord != null) {
                                applyStaticBundle(StaticBundle.ADAPTER.decode(cachedRecord.bytes))
                            }
                            runCatching {
                                localDb.touchBlobTimestamp(TaipeiBusLocalCacheDb.KEY_STATIC_BUNDLE, ts)
                            }
                            staticBundleLoadedAtMs = ts
                        }

                        response.isSuccessful -> {
                            val bytes = response.body.bytes()
                            val decoded = StaticBundle.ADAPTER.decode(bytes)
                            applyStaticBundle(decoded)
                            val newEtag = response.header("ETag")?.trim().orEmpty()
                            val ts = System.currentTimeMillis()
                            runCatching {
                                localDb.putBlob(
                                    key = TaipeiBusLocalCacheDb.KEY_STATIC_BUNDLE,
                                    bytes = bytes,
                                    etag = newEtag,
                                    updatedAtMs = ts,
                                )
                            }
                            staticBundleLoadedAtMs = ts
                        }

                        else -> {
                            if (uniqueRoutesList.isEmpty()) {
                                throw IllegalStateException("Static bundle HTTP ${response.code}")
                            }
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                if (uniqueRoutesList.isEmpty()) {
                    throw e
                }
            }
        }
    }

    /**
     * Syncs the full ~2,800-station Taipei + New Taipei [YouBikeStaticCatalog] (~100 KB)
     * with `ETag` / `304 Not Modified` into the local SQLite `youbike_stations` table,
     * preserving previously-known live bike/dock availability counts.
     */
    suspend fun ensureYouBikeStaticCatalogLoaded(forceRefresh: Boolean = false): List<YouBikeStation> =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            if (!forceRefresh &&
                hasYouBikeStaticCatalog &&
                (now - youBikeCatalogLoadedAtMs) < YOUBIKE_CATALOG_REFRESH_INTERVAL_MS
            ) {
                return@withContext localDb.loadAllYouBikeStations()
            }

            youBikeCatalogMutex.withLock {
                val lockedNow = System.currentTimeMillis()
                if (!forceRefresh &&
                    hasYouBikeStaticCatalog &&
                    (lockedNow - youBikeCatalogLoadedAtMs) < YOUBIKE_CATALOG_REFRESH_INTERVAL_MS
                ) {
                    return@withLock localDb.loadAllYouBikeStations()
                }

                val cachedBlob = runCatching {
                    localDb.getBlob(TaipeiBusLocalCacheDb.KEY_YOUBIKE_CATALOG)
                }.getOrNull()

                if (!forceRefresh &&
                    cachedBlob != null &&
                    (lockedNow - cachedBlob.updatedAtMs) < YOUBIKE_CATALOG_REFRESH_INTERVAL_MS
                ) {
                    val existing = localDb.loadAllYouBikeStations()
                    if (existing.isNotEmpty()) {
                        hasYouBikeStaticCatalog = true
                        youBikeCatalogLoadedAtMs = cachedBlob.updatedAtMs
                        return@withLock existing
                    }
                }

                val reqBuilder = newRequestBuilder("$baseUrl/v1/static/youbike")
                val savedEtag = cachedBlob?.etag.orEmpty()
                if (savedEtag.isNotBlank() && cachedBlob != null && cachedBlob.bytes.isNotEmpty()) {
                    reqBuilder.header("If-None-Match", savedEtag)
                }

                try {
                    client.newCall(reqBuilder.build()).execute().use { response ->
                        when {
                            response.code == 304 -> {
                                val ts = System.currentTimeMillis()
                                runCatching {
                                    localDb.touchBlobTimestamp(TaipeiBusLocalCacheDb.KEY_YOUBIKE_CATALOG, ts)
                                }
                                var stations = localDb.loadAllYouBikeStations()
                                if (stations.isEmpty() && cachedBlob != null && cachedBlob.bytes.isNotEmpty()) {
                                    val decoded = YouBikeStaticCatalog.ADAPTER.decode(cachedBlob.bytes)
                                    stations = localDb.upsertYouBikeStaticCatalog(decoded, ts)
                                }
                                if (stations.isNotEmpty()) {
                                    hasYouBikeStaticCatalog = true
                                    youBikeCatalogLoadedAtMs = ts
                                }
                                stations
                            }

                            response.isSuccessful -> {
                                val bytes = response.body.bytes()
                                val decoded = YouBikeStaticCatalog.ADAPTER.decode(bytes)
                                val newEtag = response.header("ETag")?.trim().orEmpty()
                                val ts = System.currentTimeMillis()
                                runCatching {
                                    localDb.putBlob(
                                        key = TaipeiBusLocalCacheDb.KEY_YOUBIKE_CATALOG,
                                        bytes = bytes,
                                        etag = newEtag,
                                        updatedAtMs = ts,
                                    )
                                }
                                val merged = localDb.upsertYouBikeStaticCatalog(decoded, ts)
                                if (merged.isNotEmpty()) {
                                    hasYouBikeStaticCatalog = true
                                    youBikeCatalogLoadedAtMs = ts
                                }
                                merged
                            }

                            else -> {
                                localDb.loadAllYouBikeStations().also {
                                    if (it.isNotEmpty()) hasYouBikeStaticCatalog = true
                                }
                            }
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Exception) {
                    localDb.loadAllYouBikeStations().also {
                        if (it.isNotEmpty()) hasYouBikeStaticCatalog = true
                    }
                }
            }
        }

    suspend fun ensureRoutesLoaded() = ensureStaticBundleLoaded()

    suspend fun ensureStopsCatalogLoaded(): List<BusStopSearchResult> {
        ensureStaticBundleLoaded()
        return uniqueStopsList
    }

    /**
     * Queries the backend's complete in-memory live bus store by license plate (and optionally
     * route name when on the Plates tab, or blank query for top active buses) so search matches
     * the pre-server full-city behavior even when the map viewport is zoomed into one neighborhood.
     */
    suspend fun searchRemoteBusesByPlate(
        query: String,
        allowRouteMatch: Boolean = false,
        limit: Int = 60,
    ): List<BusInfo> =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            runCatching { ensureStaticBundleLoaded() }

            val urlBuilder = "$baseUrl/v1/search/buses".toHttpUrl().newBuilder()
                .addQueryParameter("q", trimmed)
                .addQueryParameter("limit", limit.toString())
            if (allowRouteMatch) {
                urlBuilder.addQueryParameter("allowRoute", "1")
            }
            val req = newRequestBuilder(urlBuilder.build().toString()).build()

            client.newCall(req).execute().use { response ->
                if (!response.isSuccessful) return@withContext emptyList()
                val decoded = BusSearchResponse.ADAPTER.decode(response.body.bytes())
                val byId = routesById
                val byPath = routesByPathAttr
                decoded.buses.map { ProtoMappers.toBusInfo(it, byId, byPath) }
            }
        }

    suspend fun getStopGroupOverlay(
        targetStopId: Int,
        fallbackStopNameZh: String? = null,
    ): SelectedStopGroupOverlay? = withContext(Dispatchers.IO) {
        ensureStaticBundleLoaded()
        val byId = routesById
        val byPath = routesByPathAttr
        val stopsIndex = stopsByRoute

        val targetStop = stopById[targetStopId]
        val resolvedNameZh = targetStop?.nameZh?.takeIf { it.isNotBlank() }
            ?: fallbackStopNameZh?.takeIf { it.isNotBlank() }
            ?: return@withContext null

        val matchingStops = stopsByNameZh[resolvedNameZh].orEmpty()
        if (matchingStops.isEmpty()) return@withContext null

        // Pre-fetch shapes for all routes serving this stop name in a single batch HTTP request
        val routeIdsToFetch = LinkedHashSet<Int>()
        for (st in matchingStops) {
            val meta = byId[st.routeId] ?: byPath[st.routeId]
            routeIdsToFetch.add(meta?.id ?: st.routeId)
        }
        ensureShapesLoadedBatch(routeIdsToFetch)

        // Group same-name stops into physical pole clusters within ~24m (0.00022 deg)
        val clusterRadiusSq = 0.00022 * 0.00022
        val rawClusters = ArrayList<MutableList<BusStop>>(4)
        for (i in matchingStops.indices) {
            val stop = matchingStops[i]
            var assigned: MutableList<BusStop>? = null
            for (j in rawClusters.indices) {
                val group = rawClusters[j]
                val rep = group[0]
                if (sqDist(stop.longitude, stop.latitude, rep.longitude, rep.latitude) <= clusterRadiusSq) {
                    assigned = group
                    break
                }
            }
            if (assigned != null) {
                assigned.add(stop)
            } else {
                rawClusters.add(mutableListOf(stop))
            }
        }

        // Sort clusters geographically (north-to-south, west-to-east) for stable A, B, C codes
        rawClusters.sortWith { a, b ->
            val aLat = a.sumOf { it.latitude } / a.size
            val bLat = b.sumOf { it.latitude } / b.size
            val latCmp = bLat.compareTo(aLat)
            if (latCmp != 0) {
                latCmp
            } else {
                val aLon = a.sumOf { it.longitude } / a.size
                val bLon = b.sumOf { it.longitude } / b.size
                aLon.compareTo(bLon)
            }
        }

        var selectedClusterCode = "A"
        val builtClusters = ArrayList<StopLocationCluster>(rawClusters.size)

        for (clusterIdx in rawClusters.indices) {
            val group = rawClusters[clusterIdx]
            val code = indexToClusterCode(clusterIdx)
            val avgLat = group.sumOf { it.latitude } / group.size
            val avgLon = group.sumOf { it.longitude } / group.size
            val stopIds = HashSet<Int>(group.size * 4 / 3 + 1)
            val routeEntriesByKey = LinkedHashMap<String, StopRouteEntry>()
            val routeLinesByLineKey = LinkedHashMap<String, List<List<Point>>>()
            val servingRouteLines = ArrayList<TaggedRoutePolyline>()
            val routeLookupContextByLineKey = LinkedHashMap<String, Triple<Int, Int, String>>()
            var address = ""

            for (i in group.indices) {
                val st = group[i]
                stopIds.add(st.id)
                if (st.id == targetStopId) {
                    selectedClusterCode = code
                }
                if (address.isBlank() && st.address.isNotBlank()) {
                    address = st.address
                }

                val meta = byId[st.routeId] ?: byPath[st.routeId]
                val mainRouteId = meta?.id ?: st.routeId
                val pathAttrId = meta?.pathAttributeId ?: st.routeId
                val lineKey = mainRouteId.toString()
                val routeName = meta?.nameZh?.takeIf { it.isNotBlank() } ?: lineKey
                val dedupKey = "${mainRouteId}_${st.goBack}"

                if (!routeEntriesByKey.containsKey(dedupKey)) {
                    val allRouteStops = stopsIndex[mainRouteId]
                        ?: stopsIndex[st.routeId]
                        ?: emptyList()
                    val candidateShapes = selectDirectionalShapes(
                        mainRouteId = mainRouteId,
                        pathAttrId = pathAttrId,
                        targetGoBack = st.goBack,
                    )
                    val (directionalStops, lines) = resolveDirectionStopsAndLines(
                        allRouteStops = allRouteStops,
                        candidateShapes = candidateShapes,
                        targetGoBack = st.goBack,
                        fallbackToAll = true,
                    )

                    val currentIdx = directionalStops.indexOfFirst { it.id == st.id }
                        .takeIf { it >= 0 }
                        ?: directionalStops.indexOfFirst { it.nameZh == resolvedNameZh }
                    val subsequentOffsets = LinkedHashMap<String, Int>()
                    if (currentIdx >= 0) {
                        for (idx in (currentIdx + 1) until directionalStops.size) {
                            val passName = directionalStops[idx].nameZh
                            if (passName.isNotBlank() && passName != resolvedNameZh) {
                                subsequentOffsets.putIfAbsent(passName, idx - currentIdx)
                            }
                        }
                    }
                    val passingNames = LinkedHashSet<String>(directionalStops.size + allRouteStops.size)
                    for (idx in directionalStops.indices) {
                        val passName = directionalStops[idx].nameZh
                        if (passName.isNotBlank() && passName != resolvedNameZh) {
                            passingNames.add(passName)
                        }
                    }
                    for (idx in allRouteStops.indices) {
                        val passName = allRouteStops[idx].nameZh
                        if (passName.isNotBlank() && passName != resolvedNameZh) {
                            passingNames.add(passName)
                        }
                    }

                    routeEntriesByKey[dedupKey] = StopRouteEntry(
                        lineKey = lineKey,
                        mainRouteId = mainRouteId,
                        routeName = routeName,
                        goBack = st.goBack,
                        departureZh = meta?.departureZh.orEmpty(),
                        destinationZh = meta?.destinationZh.orEmpty(),
                        providerName = meta?.providerName.orEmpty(),
                        stopId = st.id,
                        seqNo = st.seqNo,
                        passingStopNames = passingNames,
                        subsequentStopOffsets = subsequentOffsets,
                    )
                    routeLookupContextByLineKey.putIfAbsent(
                        lineKey,
                        Triple(mainRouteId, pathAttrId, routeName),
                    )

                    if (lines.isNotEmpty()) {
                        val existingLines = routeLinesByLineKey[lineKey].orEmpty()
                        routeLinesByLineKey[lineKey] = existingLines + lines
                        for (pts in lines) {
                            if (pts.size >= 2) {
                                servingRouteLines.add(
                                    TaggedRoutePolyline(
                                        lineKey = lineKey,
                                        mainRouteId = mainRouteId,
                                        routeName = routeName,
                                        goBack = st.goBack,
                                        stopId = st.id,
                                        points = pts,
                                    ),
                                )
                            }
                        }
                    }
                }
            }

            val servingDirectionsSet = routeEntriesByKey.values
                .mapTo(HashSet()) { it.lineKey to it.goBack }
            val oppositeRouteLines = ArrayList<TaggedRoutePolyline>()
            for ((lineKey, ctx) in routeLookupContextByLineKey) {
                val (mainRouteId, pathAttrId, routeName) = ctx
                for (oppGoBack in listOf("0", "1")) {
                    if ((lineKey to oppGoBack) in servingDirectionsSet) continue
                    val allRouteStops = stopsIndex[mainRouteId].orEmpty()
                    val candidateShapes = selectDirectionalShapes(
                        mainRouteId = mainRouteId,
                        pathAttrId = pathAttrId,
                        targetGoBack = oppGoBack,
                    )
                    val (_, oppLines) = resolveDirectionStopsAndLines(
                        allRouteStops = allRouteStops,
                        candidateShapes = candidateShapes,
                        targetGoBack = oppGoBack,
                        fallbackToAll = false,
                    )
                    for (pts in oppLines) {
                        if (pts.size >= 2) {
                            oppositeRouteLines.add(
                                TaggedRoutePolyline(
                                    lineKey = lineKey,
                                    mainRouteId = mainRouteId,
                                    routeName = routeName,
                                    goBack = oppGoBack,
                                    stopId = null,
                                    points = pts,
                                ),
                            )
                        }
                    }
                }
            }

            val sortedRoutes = routeEntriesByKey.values.sortedWith(
                compareBy<StopRouteEntry> { it.routeName.length }
                    .thenBy { it.routeName }
                    .thenBy { it.goBack },
            )

            val topTargets = sortedRoutes.asSequence()
                .mapNotNull { entry ->
                    val target = if (entry.goBack == "1") entry.departureZh else entry.destinationZh
                    target.takeIf { it.isNotBlank() }
                }
                .distinct()
                .take(2)
                .toList()
            val directionHint = when {
                topTargets.isNotEmpty() -> "往" + topTargets.joinToString("、")
                address.isNotBlank() -> address
                else -> ""
            }

            builtClusters.add(
                StopLocationCluster(
                    code = code,
                    nameZh = resolvedNameZh,
                    latitude = avgLat,
                    longitude = avgLon,
                    address = address,
                    directionHint = directionHint,
                    stopIds = stopIds,
                    routes = sortedRoutes,
                    routeLinesByLineKey = routeLinesByLineKey,
                    servingRouteLines = servingRouteLines,
                    oppositeRouteLines = oppositeRouteLines,
                ),
            )
        }

        SelectedStopGroupOverlay(
            stopNameZh = resolvedNameZh,
            selectedClusterCode = selectedClusterCode,
            clusters = builtClusters,
        )
    }

    suspend fun getRouteOverlayForStaticRoute(
        mainRouteId: Int,
        preferredGoBack: String = "0",
    ): SelectedBusRouteOverlay? = withContext(Dispatchers.IO) {
        ensureStaticBundleLoaded()
        val meta = routesById[mainRouteId]
            ?: routesByPathAttr[mainRouteId]
            ?: return@withContext null
        val resolved = resolveStopsAndRouteLines(
            mainRouteId = meta.id,
            pathAttrId = meta.pathAttributeId,
            goBack = preferredGoBack,
        )
        val anchorStop = resolved.stops.firstOrNull()
        val anchorPoint = resolved.routeLines.firstOrNull()?.firstOrNull()
        val lon = anchorStop?.longitude ?: anchorPoint?.longitude() ?: 121.5175
        val lat = anchorStop?.latitude ?: anchorPoint?.latitude() ?: 25.0462

        val syntheticBus = BusInfo(
            busId = "ROUTE-${meta.id}-$preferredGoBack",
            routeId = meta.id.toString(),
            mainRouteId = meta.id,
            pathAttributeId = meta.pathAttributeId,
            routeName = meta.nameZh,
            subRouteName = meta.pathAttributeName,
            departureZh = meta.departureZh,
            destinationZh = meta.destinationZh,
            providerName = meta.providerName,
            goBack = preferredGoBack,
            longitude = lon,
            latitude = lat,
            speed = 0,
            azimuth = 0f,
            carType = "0",
            dutyStatus = BusInfo.DUTY_INACTIVE_ROUTE,
            busStatus = "0",
            dataTime = "",
            dataTimeEpochMillis = null,
        )
        SelectedBusRouteOverlay(
            bus = syntheticBus,
            routeLines = resolved.routeLines,
            stops = resolved.stops,
            oppositeRouteLines = resolved.oppositeRouteLines,
            oppositeStops = resolved.oppositeStops,
        )
    }

    suspend fun getRouteOverlayForBus(bus: BusInfo): SelectedBusRouteOverlay = withContext(Dispatchers.IO) {
        ensureStaticBundleLoaded()
        val rawIdInt = bus.routeId.toIntOrNull()
        val mainRouteId = bus.mainRouteId
            ?: rawIdInt?.let { routesByPathAttr[it]?.id ?: routesById[it]?.id }
        val pathAttrId = bus.pathAttributeId ?: rawIdInt
        val resolved = resolveStopsAndRouteLines(
            mainRouteId = mainRouteId,
            pathAttrId = pathAttrId,
            goBack = bus.goBack,
        )

        SelectedBusRouteOverlay(
            bus = bus,
            routeLines = resolved.routeLines,
            stops = resolved.stops,
            oppositeRouteLines = resolved.oppositeRouteLines,
            oppositeStops = resolved.oppositeStops,
        )
    }

    private fun applyStaticBundle(bundle: StaticBundle) {
        val byId = HashMap<Int, BusRouteMeta>(bundle.routes.size * 4 / 3 + 1)
        val byPath = HashMap<Int, BusRouteMeta>((bundle.routes.size + bundle.path_aliases.size) * 4 / 3 + 1)
        for (rec in bundle.routes) {
            val meta = BusRouteMeta(
                id = rec.id,
                pathAttributeId = rec.path_attribute_id,
                nameZh = rec.name_zh,
                nameEn = rec.name_en,
                pathAttributeName = rec.path_attribute_name,
                departureZh = rec.departure_zh,
                destinationZh = rec.destination_zh,
                providerName = rec.provider_name,
            )
            byId[meta.id] = meta
            byPath[meta.pathAttributeId] = meta
        }
        for (alias in bundle.path_aliases) {
            val target = byId[alias.main_route_id]
            if (target != null) {
                byPath[alias.path_attribute_id] = target
            }
        }

        val namesZh = bundle.stop_names_zh
        val namesEn = bundle.stop_names_en
        val addrs = bundle.addresses

        val stopsMap = HashMap<Int, List<BusStop>>(bundle.route_stops.size * 4 / 3 + 1)
        var totalStopEntries = 0
        for (routeStopsRec in bundle.route_stops) {
            totalStopEntries += routeStopsRec.stops.size
        }
        val byStopId = HashMap<Int, BusStop>(totalStopEntries * 4 / 3 + 1)
        val byStopName = HashMap<String, MutableList<BusStop>>(bundle.stop_catalog.size * 4 / 3 + 1)

        for (routeStopsRec in bundle.route_stops) {
            val list = ArrayList<BusStop>(routeStopsRec.stops.size)
            for (st in routeStopsRec.stops) {
                val busStop = BusStop(
                    id = st.stop_id,
                    routeId = routeStopsRec.route_id,
                    nameZh = namesZh.getOrElse(st.name_zh_idx) { "" },
                    nameEn = namesEn.getOrElse(st.name_en_idx) { "" },
                    seqNo = st.seq_no,
                    goBack = st.go_back.toString(),
                    longitude = CoordPacker.fromE6(st.lon_e6),
                    latitude = CoordPacker.fromE6(st.lat_e6),
                    address = addrs.getOrElse(st.address_idx) { "" },
                )
                list.add(busStop)
                byStopId.putIfAbsent(busStop.id, busStop)
                if (busStop.nameZh.isNotEmpty()) {
                    byStopName.getOrPut(busStop.nameZh) { ArrayList(8) }.add(busStop)
                }
            }
            stopsMap[routeStopsRec.route_id] = list
        }

        val catalog = ArrayList<BusStopSearchResult>(bundle.stop_catalog.size)
        for (entry in bundle.stop_catalog) {
            catalog.add(
                BusStopSearchResult(
                    stopNameZh = namesZh.getOrElse(entry.name_zh_idx) { "" },
                    stopNameEn = namesEn.getOrElse(entry.name_en_idx) { "" },
                    representativeStopId = entry.representative_stop_id,
                    latitude = CoordPacker.fromE6(entry.lat_e6),
                    longitude = CoordPacker.fromE6(entry.lon_e6),
                    address = addrs.getOrElse(entry.address_idx) { "" },
                    routeCount = entry.route_count,
                    sampleRouteNames = entry.sample_route_names,
                ),
            )
        }
        // Pre-sort once by popularity so blank-query search tabs avoid O(N log N) sorting
        catalog.sortWith(
            compareByDescending<BusStopSearchResult> { it.routeCount }
                .thenBy { it.stopNameZh.length }
                .thenBy { it.stopNameZh },
        )

        routesById = byId
        routesByPathAttr = byPath
        uniqueRoutesList = ArrayList(byId.values)
        stopsByRoute = stopsMap
        stopById = byStopId
        stopsByNameZh = byStopName
        uniqueStopsList = catalog
    }

    private suspend fun ensureShapeLoaded(routeId: Int?) {
        if (routeId == null || routeId <= 0) return
        if (shapesByRouteId.containsKey(routeId)) return

        shapeFetchMutex.withLock {
            if (shapesByRouteId.containsKey(routeId)) return@withLock
            val now = System.currentTimeMillis()
            val cached = runCatching { localDb.getRouteShape(routeId) }.getOrNull()
            if (cached != null && cached.bytes.isNotEmpty()) {
                val decodedOk = runCatching {
                    storeDecodedShape(RouteShapeResponse.ADAPTER.decode(cached.bytes))
                }.isSuccess
                if (decodedOk) {
                    if ((now - cached.updatedAtMs) >= SHAPE_DISK_FRESH_MS) {
                        scheduleBackgroundShapeRevalidate(routeId, cached.etag)
                    }
                    return@withLock
                }
            }

            val reqBuilder = newRequestBuilder("$baseUrl/v1/routes/$routeId/shape")
            if (cached != null && cached.etag.isNotBlank()) {
                reqBuilder.header("If-None-Match", cached.etag)
            }

            runCatching {
                client.newCall(reqBuilder.build()).execute().use { resp ->
                    when {
                        resp.code == 304 && cached != null -> {
                            val ts = System.currentTimeMillis()
                            runCatching { localDb.touchRouteShapeTimestamp(routeId, ts) }
                            storeDecodedShape(RouteShapeResponse.ADAPTER.decode(cached.bytes))
                        }

                        resp.isSuccessful -> {
                            val bytes = resp.body.bytes()
                            val decoded = RouteShapeResponse.ADAPTER.decode(bytes)
                            storeDecodedShape(decoded)
                            val newEtag = resp.header("ETag")?.trim().orEmpty()
                            runCatching {
                                localDb.putRouteShape(routeId, bytes, newEtag, System.currentTimeMillis())
                            }
                        }

                        else -> Unit
                    }
                }
            }
        }
    }

    private fun scheduleBackgroundShapeRevalidate(routeId: Int, savedEtag: String) {
        if (!revalidatingShapeIds.add(routeId)) return
        repoScope.launch {
            try {
                val reqBuilder = newRequestBuilder("$baseUrl/v1/routes/$routeId/shape")
                if (savedEtag.isNotBlank()) {
                    reqBuilder.header("If-None-Match", savedEtag)
                }
                client.newCall(reqBuilder.build()).execute().use { resp ->
                    val ts = System.currentTimeMillis()
                    when {
                        resp.code == 304 -> {
                            runCatching { localDb.touchRouteShapeTimestamp(routeId, ts) }
                        }

                        resp.isSuccessful -> {
                            val bytes = resp.body.bytes()
                            val decoded = RouteShapeResponse.ADAPTER.decode(bytes)
                            storeDecodedShape(decoded)
                            val newEtag = resp.header("ETag")?.trim().orEmpty()
                            runCatching { localDb.putRouteShape(routeId, bytes, newEtag, ts) }
                        }
                    }
                }
            } catch (_: Exception) {
                // Keep stale-while-revalidate cached shape
            } finally {
                revalidatingShapeIds.remove(routeId)
            }
        }
    }

    private suspend fun ensureShapesLoadedBatch(routeIds: Set<Int>) {
        val candidateIds = routeIds.filter { it > 0 && !shapesByRouteId.containsKey(it) }
        if (candidateIds.isEmpty()) return

        val now = System.currentTimeMillis()
        val cachedMap = runCatching { localDb.getRouteShapesBatch(candidateIds) }.getOrDefault(emptyMap())
        val missing = ArrayList<Int>()

        for (id in candidateIds) {
            val cached = cachedMap[id]
            if (cached != null && cached.bytes.isNotEmpty()) {
                val loaded = runCatching {
                    storeDecodedShape(RouteShapeResponse.ADAPTER.decode(cached.bytes))
                }.isSuccess
                if (loaded) {
                    if ((now - cached.updatedAtMs) >= SHAPE_DISK_FRESH_MS) {
                        scheduleBackgroundShapeRevalidate(id, cached.etag)
                    }
                    continue
                }
            }
            missing.add(id)
        }
        if (missing.isEmpty()) return

        shapeFetchMutex.withLock {
            val stillMissing = missing.filter { !shapesByRouteId.containsKey(it) }
            if (stillMissing.isEmpty()) return@withLock

            for (chunk in stillMissing.chunked(60)) {
                val idsParam = chunk.joinToString(",")
                val url = "$baseUrl/v1/routes/shapes".toHttpUrl().newBuilder()
                    .addQueryParameter("ids", idsParam)
                    .build()
                runCatching {
                    client.newCall(newRequestBuilder(url.toString()).build()).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val batch = BatchRouteShapesResponse.ADAPTER.decode(resp.body.bytes())
                            val toPersist = ArrayList<Triple<Int, ByteArray, String>>(batch.routes.size)
                            for (routeShape in batch.routes) {
                                storeDecodedShape(routeShape)
                                toPersist.add(
                                    Triple(
                                        routeShape.route_id,
                                        RouteShapeResponse.ADAPTER.encode(routeShape),
                                        "",
                                    ),
                                )
                            }
                            runCatching {
                                localDb.putRouteShapesBatch(toPersist, System.currentTimeMillis())
                            }
                        }
                    }
                }
            }
        }
    }

    private fun storeDecodedShape(response: RouteShapeResponse) {
        val routeShapes = ArrayList<DecodedRouteShape>(response.shapes.size)
        val bySub = HashMap<Int, MutableList<DecodedRouteShape>>()
        for (sub in response.shapes) {
            val lines = ArrayList<List<Point>>(sub.polylines.size)
            for (poly in sub.polylines) {
                val pts = CoordPacker.decodePolyline(poly) { lat, lon -> Point.fromLngLat(lon, lat) }
                if (pts.size >= 2) lines.add(pts)
            }
            if (lines.isEmpty()) continue
            val rec = DecodedRouteShape(
                routeId = response.route_id,
                subRouteId = sub.sub_route_id,
                goBack = sub.go_back,
                lines = lines,
            )
            routeShapes.add(rec)
            if (rec.subRouteId > 0) {
                bySub.getOrPut(rec.subRouteId) { ArrayList() }.add(rec)
            }
        }
        shapesByRouteId[response.route_id] = routeShapes
        for ((subId, list) in bySub) {
            shapesBySubRouteId[subId] = list
        }
    }

    private data class ResolvedDirectionalOverlayData(
        val stops: List<BusStop>,
        val routeLines: List<List<Point>>,
        val oppositeStops: List<BusStop>,
        val oppositeRouteLines: List<List<Point>>,
    )

    private suspend fun resolveStopsAndRouteLines(
        mainRouteId: Int?,
        pathAttrId: Int?,
        goBack: String,
    ): ResolvedDirectionalOverlayData {
        ensureShapeLoaded(mainRouteId ?: pathAttrId)

        val stopsIndex = stopsByRoute
        val allRouteStops = when {
            mainRouteId != null && !stopsIndex[mainRouteId].isNullOrEmpty() ->
                stopsIndex[mainRouteId].orEmpty()
            pathAttrId != null && !stopsIndex[pathAttrId].isNullOrEmpty() ->
                stopsIndex[pathAttrId].orEmpty()
            else -> emptyList()
        }

        val primaryCandidateShapes = selectDirectionalShapes(
            mainRouteId = mainRouteId,
            pathAttrId = pathAttrId,
            targetGoBack = goBack,
        )

        val (primaryStops, primaryLines) = resolveDirectionStopsAndLines(
            allRouteStops = allRouteStops,
            candidateShapes = primaryCandidateShapes,
            targetGoBack = goBack,
            fallbackToAll = true,
        )

        val oppositeGoBack = when (goBack) {
            "0" -> "1"
            "1" -> "0"
            else -> null
        }
        val (oppositeStops, oppositeLines) = if (oppositeGoBack != null) {
            val oppositeCandidateShapes = selectDirectionalShapes(
                mainRouteId = mainRouteId,
                pathAttrId = pathAttrId,
                targetGoBack = oppositeGoBack,
            )
            resolveDirectionStopsAndLines(
                allRouteStops = allRouteStops,
                candidateShapes = oppositeCandidateShapes,
                targetGoBack = oppositeGoBack,
                fallbackToAll = false,
            )
        } else {
            emptyList<BusStop>() to emptyList()
        }

        return ResolvedDirectionalOverlayData(
            stops = primaryStops,
            routeLines = primaryLines,
            oppositeStops = oppositeStops,
            oppositeRouteLines = oppositeLines,
        )
    }

    private fun selectDirectionalShapes(
        mainRouteId: Int?,
        pathAttrId: Int?,
        targetGoBack: String,
    ): List<DecodedRouteShape> {
        val goBackInt = targetGoBack.toIntOrNull()
        val subShapes = if (pathAttrId != null) {
            shapesBySubRouteId[pathAttrId].orEmpty()
        } else {
            emptyList()
        }
        val subHasTargetDirection = if (goBackInt == 0 || goBackInt == 1) {
            subShapes.any { it.goBack == goBackInt || it.goBack == 2 }
        } else {
            subShapes.isNotEmpty()
        }
        if (subHasTargetDirection) return subShapes

        val mainShapes = if (mainRouteId != null) {
            val allMain = shapesByRouteId[mainRouteId].orEmpty()
            val canonical = allMain.filter { it.subRouteId == -1 }
            val canonicalHasDir = if (goBackInt == 0 || goBackInt == 1) {
                canonical.any { it.goBack == goBackInt || it.goBack == 2 }
            } else {
                canonical.isNotEmpty()
            }
            if (canonicalHasDir) canonical else allMain
        } else {
            emptyList()
        }
        return mainShapes.ifEmpty { subShapes }
    }

    private fun resolveDirectionStopsAndLines(
        allRouteStops: List<BusStop>,
        candidateShapes: List<DecodedRouteShape>,
        targetGoBack: String,
        fallbackToAll: Boolean,
    ): Pair<List<BusStop>, List<List<Point>>> {
        val goBackInt = targetGoBack.toIntOrNull()
        val directionalStops = if (targetGoBack == "0" || targetGoBack == "1") {
            val filtered = allRouteStops.filter { it.goBack == targetGoBack }
            if (filtered.isEmpty() && fallbackToAll) allRouteStops else filtered
        } else {
            allRouteStops
        }.sortedWith(compareBy<BusStop> { it.goBack }.thenBy { it.seqNo })

        val matchedShapes = if (goBackInt != null && (goBackInt == 0 || goBackInt == 1)) {
            val strict = candidateShapes.filter { it.goBack == goBackInt }
            if (strict.isNotEmpty()) {
                strict
            } else {
                val withBoth = candidateShapes.filter { it.goBack == 2 }
                if (withBoth.isNotEmpty()) {
                    withBoth
                } else if (fallbackToAll) {
                    candidateShapes
                } else {
                    emptyList()
                }
            }
        } else {
            candidateShapes
        }

        val rawLines: List<List<Point>> = matchedShapes
            .flatMap { it.lines }
            .filter { it.size >= 2 }
            .ifEmpty {
                if (directionalStops.size >= 2) {
                    listOf(directionalStops.map { Point.fromLngLat(it.longitude, it.latitude) })
                } else {
                    emptyList()
                }
            }

        val orientedLines = orientLinesAlongStops(rawLines, directionalStops)
        return directionalStops to orientedLines
    }

    private fun orientLinesAlongStops(
        lines: List<List<Point>>,
        stops: List<BusStop>,
    ): List<List<Point>> {
        if (lines.isEmpty() || stops.size < 2) return lines
        return lines.map { segment ->
            if (segment.size < 2) return@map segment
            val firstPt = segment.first()
            val lastPt = segment.last()
            val startStopIdx = findNearestStopIndex(firstPt, stops)
            val endStopIdx = findNearestStopIndex(lastPt, stops)
            if (startStopIdx > endStopIdx) {
                segment.asReversed()
            } else if (startStopIdx == endStopIdx && stops.size >= 2) {
                val firstStop = stops.first()
                val lastStop = stops.last()
                val dFirstToStart = sqDist(firstPt.longitude(), firstPt.latitude(), firstStop.longitude, firstStop.latitude)
                val dLastToStart = sqDist(lastPt.longitude(), lastPt.latitude(), firstStop.longitude, firstStop.latitude)
                val dFirstToEnd = sqDist(firstPt.longitude(), firstPt.latitude(), lastStop.longitude, lastStop.latitude)
                val dLastToEnd = sqDist(lastPt.longitude(), lastPt.latitude(), lastStop.longitude, lastStop.latitude)
                if (dLastToStart + dFirstToEnd < dFirstToStart + dLastToEnd) {
                    segment.asReversed()
                } else {
                    segment
                }
            } else {
                segment
            }
        }
    }

    private fun findNearestStopIndex(pt: Point, stops: List<BusStop>): Int {
        var bestIdx = 0
        var bestDist = Double.MAX_VALUE
        val lon = pt.longitude()
        val lat = pt.latitude()
        for (i in stops.indices) {
            val s = stops[i]
            val d = sqDist(lon, lat, s.longitude, s.latitude)
            if (d < bestDist) {
                bestDist = d
                bestIdx = i
            }
        }
        return bestIdx
    }

    private fun sqDist(lon1: Double, lat1: Double, lon2: Double, lat2: Double): Double {
        val dx = lon1 - lon2
        val dy = lat1 - lat2
        return dx * dx + dy * dy
    }

    private fun indexToClusterCode(index: Int): String {
        if (index in 0..25) return ('A' + index).toString()
        val first = ('A' + (index / 26 - 1).coerceAtLeast(0))
        val second = ('A' + (index % 26))
        return "$first$second"
    }

    private fun newRequestBuilder(url: String): Request.Builder {
        val builder = Request.Builder().url(url)
        if (apiKey.isNotBlank()) {
            builder.header("X-Api-Key", apiKey)
        }
        return builder
    }

    companion object {
        private const val STATIC_REFRESH_INTERVAL_MS = 6L * 3600_000L
        private const val YOUBIKE_CATALOG_REFRESH_INTERVAL_MS = 6L * 3600_000L
        private const val SHAPE_DISK_FRESH_MS = 24L * 3600_000L
    }
}
