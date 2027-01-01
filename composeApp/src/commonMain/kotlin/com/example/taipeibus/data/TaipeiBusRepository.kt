package com.example.taipeibus.data

import com.example.taipeibus.map.GeoPoint
import com.example.taipeibus.platform.CachedLiveMetadata
import com.example.taipeibus.platform.PlatformHttpClient
import com.example.taipeibus.platform.PlatformLocalCacheStore
import com.example.taipeibus.platform.PlatformLock
import com.example.taipeibus.platform.currentTimeMillis
import com.example.taipeibus.platform.ioDispatcher
import com.example.taipeibus.platform.withPlatformLock
import com.example.taipeibus.proto.v1.ArrivalBusSuggestionsResponse
import com.example.taipeibus.proto.v1.ArrivalHistoryResponse
import com.example.taipeibus.proto.v1.BatchRouteShapesResponse
import com.example.taipeibus.proto.v1.BusSearchResponse
import com.example.taipeibus.proto.v1.RouteShapeResponse
import com.example.taipeibus.proto.v1.StaticBundle
import com.example.taipeibus.proto.v1.StaticManifest
import com.example.taipeibus.proto.v1.YouBikeStaticCatalog
import com.example.taipeibus.shared.CoordPacker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile

data class CachedLiveSnapshot(
    val buses: List<BusInfo>,
    val routeActiveCounts: Map<Int, RouteActiveCountInfo>,
    val busUpdateTime: String,
    val totalActiveBuses: Int,
)

class TaipeiBusRepository(
    private val httpClient: PlatformHttpClient,
    private val localDb: PlatformLocalCacheStore,
) {
    private val repoScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    private val staticMutex = Mutex()
    private val youBikeCatalogMutex = Mutex()
    private val allShapesMutex = Mutex()
    private val shapeFetchMutex = Mutex()
    private val livePersistMutex = Mutex()
    private val shapeCacheLock = PlatformLock()
    private val revalidatingShapeIds = HashSet<Int>()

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
    private var allMapStopClusters: List<MapBusStopCluster> = emptyList()

    @Volatile
    private var staticBundleLoadedAtMs: Long = 0L

    @Volatile
    private var youBikeCatalogLoadedAtMs: Long = 0L

    @Volatile
    private var allShapesSyncedAtMs: Long = 0L

    @Volatile
    private var hasYouBikeStaticCatalog: Boolean = false

    private val shapesByRouteId = HashMap<Int, List<DecodedRouteShape>>(64)
    private val shapesBySubRouteId = HashMap<Int, List<DecodedRouteShape>>(64)

    fun getCachedRoutes(): List<BusRouteMeta> = uniqueRoutesList

    fun getCachedRoutesById(): Map<Int, BusRouteMeta> = routesById

    fun getCachedRoutesByPathAttr(): Map<Int, BusRouteMeta> = routesByPathAttr

    fun getCachedStops(): List<BusStopSearchResult> = uniqueStopsList

    fun getCachedMapStopClusters(): List<MapBusStopCluster> = allMapStopClusters

    fun hasCachedYouBikeCatalog(): Boolean = hasYouBikeStaticCatalog

    fun close() {
        repoScope.cancel()
        runCatching { localDb.close() }
    }

    suspend fun hydrateStaticBundleFromDisk(): Boolean = withContext(ioDispatcher) {
        if (uniqueRoutesList.isNotEmpty()) return@withContext true
        val record = runCatching {
            localDb.getBlob(PlatformLocalCacheStore.KEY_STATIC_BUNDLE)
        }.getOrNull()
        if (record != null && record.bytes.isNotEmpty()) {
            val ok = runCatching {
                applyStaticBundle(StaticBundle.ADAPTER.decode(record.bytes))
            }.isSuccess
            if (ok) {
                return@withContext true
            }
        }
        false
    }

    suspend fun loadCachedYouBikeStations(): List<YouBikeStation> = withContext(ioDispatcher) {
        val list = runCatching { localDb.loadAllYouBikeStations() }.getOrDefault(emptyList())
        if (list.isNotEmpty()) {
            hasYouBikeStaticCatalog = true
        }
        list
    }

    suspend fun loadCachedLiveSnapshot(): CachedLiveSnapshot = withContext(ioDispatcher) {
        val meta = runCatching { localDb.loadLiveMetadata() }
            .getOrDefault(CachedLiveMetadata("", 0))
        val buses = runCatching { localDb.loadCachedBuses(routesById, routesByPathAttr) }
            .getOrDefault(emptyList())
        val counts = runCatching { localDb.loadRouteActiveCounts() }
            .getOrDefault(emptyMap())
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
    ) = withContext(ioDispatcher) {
        livePersistMutex.withLock {
            val now = currentTimeMillis()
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
    ) = withContext(ioDispatcher) {
        livePersistMutex.withLock {
            val now = currentTimeMillis()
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

    suspend fun ensureStaticBundleLoaded(forceRefresh: Boolean = false) = withContext(ioDispatcher) {
        val now = currentTimeMillis()
        if (!forceRefresh &&
            uniqueRoutesList.isNotEmpty() &&
            (now - staticBundleLoadedAtMs) < STATIC_REFRESH_INTERVAL_MS
        ) {
            return@withContext
        }

        staticMutex.withLock {
            val lockedNow = currentTimeMillis()
            if (!forceRefresh &&
                uniqueRoutesList.isNotEmpty() &&
                (lockedNow - staticBundleLoadedAtMs) < STATIC_REFRESH_INTERVAL_MS
            ) {
                return@withLock
            }

            if (uniqueRoutesList.isEmpty()) {
                hydrateStaticBundleFromDisk()
            }

            val cachedRecord = runCatching {
                localDb.getBlob(PlatformLocalCacheStore.KEY_STATIC_BUNDLE)
            }.getOrNull()

            if (!forceRefresh &&
                cachedRecord != null &&
                uniqueRoutesList.isNotEmpty() &&
                (lockedNow - cachedRecord.updatedAtMs) < STATIC_REFRESH_INTERVAL_MS
            ) {
                staticBundleLoadedAtMs = cachedRecord.updatedAtMs
                return@withLock
            }

            val savedEtag = cachedRecord?.etag?.takeIf {
                it.isNotBlank() && cachedRecord.bytes.isNotEmpty()
            }

            try {
                val response = httpClient.getBytes(
                    path = "/v1/static/bundle",
                    ifNoneMatch = savedEtag,
                )
                when {
                    response.code == 304 -> {
                        val ts = currentTimeMillis()
                        if (uniqueRoutesList.isEmpty() && cachedRecord != null) {
                            applyStaticBundle(StaticBundle.ADAPTER.decode(cachedRecord.bytes))
                        }
                        runCatching {
                            localDb.touchBlobTimestamp(PlatformLocalCacheStore.KEY_STATIC_BUNDLE, ts)
                        }
                        staticBundleLoadedAtMs = ts
                    }

                    response.isSuccessful && response.body != null -> {
                        val bytes = response.body
                        val decoded = StaticBundle.ADAPTER.decode(bytes)
                        applyStaticBundle(decoded)
                        val newEtag = response.etag?.trim().orEmpty()
                        val ts = currentTimeMillis()
                        runCatching {
                            localDb.putBlob(
                                key = PlatformLocalCacheStore.KEY_STATIC_BUNDLE,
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
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                if (uniqueRoutesList.isEmpty()) {
                    throw e
                }
            }
        }
    }

    suspend fun ensureYouBikeStaticCatalogLoaded(forceRefresh: Boolean = false): List<YouBikeStation> =
        withContext(ioDispatcher) {
            val now = currentTimeMillis()
            if (!forceRefresh &&
                hasYouBikeStaticCatalog &&
                (now - youBikeCatalogLoadedAtMs) < YOUBIKE_CATALOG_REFRESH_INTERVAL_MS
            ) {
                return@withContext localDb.loadAllYouBikeStations()
            }

            youBikeCatalogMutex.withLock {
                val lockedNow = currentTimeMillis()
                if (!forceRefresh &&
                    hasYouBikeStaticCatalog &&
                    (lockedNow - youBikeCatalogLoadedAtMs) < YOUBIKE_CATALOG_REFRESH_INTERVAL_MS
                ) {
                    return@withLock localDb.loadAllYouBikeStations()
                }

                val cachedBlob = runCatching {
                    localDb.getBlob(PlatformLocalCacheStore.KEY_YOUBIKE_CATALOG)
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

                val savedEtag = cachedBlob?.etag?.takeIf {
                    it.isNotBlank() && cachedBlob.bytes.isNotEmpty()
                }

                try {
                    val response = httpClient.getBytes(
                        path = "/v1/static/youbike",
                        ifNoneMatch = savedEtag,
                    )
                    when {
                        response.code == 304 -> {
                            val ts = currentTimeMillis()
                            runCatching {
                                localDb.touchBlobTimestamp(
                                    PlatformLocalCacheStore.KEY_YOUBIKE_CATALOG,
                                    ts,
                                )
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

                        response.isSuccessful && response.body != null -> {
                            val bytes = response.body
                            val decoded = YouBikeStaticCatalog.ADAPTER.decode(bytes)
                            val newEtag = response.etag?.trim().orEmpty()
                            val ts = currentTimeMillis()
                            runCatching {
                                localDb.putBlob(
                                    key = PlatformLocalCacheStore.KEY_YOUBIKE_CATALOG,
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
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Exception) {
                    localDb.loadAllYouBikeStations().also {
                        if (it.isNotEmpty()) hasYouBikeStaticCatalog = true
                    }
                }
            }
        }

    suspend fun syncAllStaticDatasetsIfChanged(
        forceCheck: Boolean = false,
        forceBundleRefresh: Boolean = false,
    ): Boolean = withContext(ioDispatcher) {
        val now = currentTimeMillis()
        val bundleRecord = runCatching {
            localDb.getBlob(PlatformLocalCacheStore.KEY_STATIC_BUNDLE)
        }.getOrNull()
        val shapesMetaRecord = runCatching {
            localDb.getBlob(PlatformLocalCacheStore.KEY_ALL_ROUTE_SHAPES)
        }.getOrNull()
        val ybMetaRecord = runCatching {
            localDb.getBlob(PlatformLocalCacheStore.KEY_YOUBIKE_CATALOG)
        }.getOrNull()

        if (shapesMetaRecord != null && shapesMetaRecord.etag.isNotBlank()) {
            allShapesSyncedAtMs = shapesMetaRecord.updatedAtMs
        }

        val allPresentAndFresh = !forceCheck &&
                !forceBundleRefresh &&
                bundleRecord != null && bundleRecord.bytes.isNotEmpty() &&
                shapesMetaRecord != null && shapesMetaRecord.etag.isNotBlank() &&
                ybMetaRecord != null && ybMetaRecord.etag.isNotBlank() &&
                hasYouBikeStaticCatalog &&
                (now - bundleRecord.updatedAtMs) < STATIC_MANIFEST_CHECK_INTERVAL_MS &&
                (now - shapesMetaRecord.updatedAtMs) < STATIC_MANIFEST_CHECK_INTERVAL_MS &&
                (now - ybMetaRecord.updatedAtMs) < STATIC_MANIFEST_CHECK_INTERVAL_MS

        if (allPresentAndFresh) {
            staticBundleLoadedAtMs = bundleRecord.updatedAtMs
            allShapesSyncedAtMs = shapesMetaRecord.updatedAtMs
            youBikeCatalogLoadedAtMs = ybMetaRecord.updatedAtMs
            return@withContext true
        }

        val manifestResp = runCatching {
            httpClient.getBytes(path = "/v1/static/manifest")
        }.getOrNull()

        if (manifestResp != null && manifestResp.isSuccessful && manifestResp.body != null) {
            val manifest =
                runCatching { StaticManifest.ADAPTER.decode(manifestResp.body) }.getOrNull()
            if (manifest != null) {
                val ts = currentTimeMillis()
                // 1. StaticBundle
                if (!forceBundleRefresh &&
                    bundleRecord != null &&
                    bundleRecord.bytes.isNotEmpty() &&
                    manifest.bundle_etag.isNotBlank() &&
                    bundleRecord.etag == manifest.bundle_etag
                ) {
                    if (uniqueRoutesList.isEmpty()) {
                        runCatching { applyStaticBundle(StaticBundle.ADAPTER.decode(bundleRecord.bytes)) }
                    }
                    runCatching {
                        localDb.touchBlobTimestamp(
                            PlatformLocalCacheStore.KEY_STATIC_BUNDLE,
                            ts
                        )
                    }
                    staticBundleLoadedAtMs = ts
                } else {
                    runCatching { ensureStaticBundleLoaded(forceRefresh = true) }
                }

                // 2. All route shapes (single bulk sync, cached offline permanently until ETag changes)
                if (shapesMetaRecord != null &&
                    shapesMetaRecord.etag.isNotBlank() &&
                    manifest.shapes_etag.isNotBlank() &&
                    shapesMetaRecord.etag == manifest.shapes_etag
                ) {
                    runCatching {
                        localDb.touchBlobTimestamp(
                            PlatformLocalCacheStore.KEY_ALL_ROUTE_SHAPES,
                            ts
                        )
                    }
                    allShapesSyncedAtMs = ts
                } else {
                    runCatching { syncAllRouteShapesBulk(expectedEtag = manifest.shapes_etag) }
                }

                // 3. YouBike static catalog
                if (ybMetaRecord != null &&
                    ybMetaRecord.etag.isNotBlank() &&
                    hasYouBikeStaticCatalog &&
                    manifest.youbike_etag.isNotBlank() &&
                    ybMetaRecord.etag == manifest.youbike_etag
                ) {
                    runCatching {
                        localDb.touchBlobTimestamp(
                            PlatformLocalCacheStore.KEY_YOUBIKE_CATALOG,
                            ts
                        )
                    }
                    youBikeCatalogLoadedAtMs = ts
                } else if (manifest.youbike_etag.isNotBlank() || !hasYouBikeStaticCatalog) {
                    runCatching { ensureYouBikeStaticCatalogLoaded(forceRefresh = true) }
                }
                return@withContext true
            }
        }

        // Fallback for older backends without /v1/static/manifest or temporary network errors.
        runCatching { ensureStaticBundleLoaded(forceRefresh = forceBundleRefresh) }
        runCatching { ensureYouBikeStaticCatalogLoaded(forceRefresh = false) }
        false
    }

    private suspend fun syncAllRouteShapesBulk(expectedEtag: String? = null) {
        allShapesMutex.withLock {
            val existingMeta = runCatching {
                localDb.getBlob(PlatformLocalCacheStore.KEY_ALL_ROUTE_SHAPES)
            }.getOrNull()
            val savedEtag = existingMeta?.etag?.takeIf { it.isNotBlank() }
            if (!expectedEtag.isNullOrBlank() && savedEtag == expectedEtag) {
                val ts = currentTimeMillis()
                runCatching {
                    localDb.touchBlobTimestamp(
                        PlatformLocalCacheStore.KEY_ALL_ROUTE_SHAPES,
                        ts
                    )
                }
                allShapesSyncedAtMs = ts
                return@withLock
            }
            val resp = httpClient.getBytes(
                path = "/v1/static/shapes",
                ifNoneMatch = savedEtag,
            )
            when {
                resp.code == 304 -> {
                    val ts = currentTimeMillis()
                    runCatching {
                        localDb.touchBlobTimestamp(
                            PlatformLocalCacheStore.KEY_ALL_ROUTE_SHAPES,
                            ts
                        )
                    }
                    allShapesSyncedAtMs = ts
                }

                resp.isSuccessful && resp.body != null -> {
                    val batch = BatchRouteShapesResponse.ADAPTER.decode(resp.body)
                    val ts = currentTimeMillis()
                    val encodedEntries =
                        ArrayList<Triple<Int, ByteArray, String>>(batch.routes.size)
                    for (routeShape in batch.routes) {
                        encodedEntries.add(
                            Triple(
                                routeShape.route_id,
                                RouteShapeResponse.ADAPTER.encode(routeShape),
                                "",
                            ),
                        )
                    }
                    for (chunk in encodedEntries.chunked(250)) {
                        runCatching { localDb.putRouteShapesBatch(chunk, ts) }
                    }
                    withPlatformLock(shapeCacheLock) {
                        shapesByRouteId.clear()
                        shapesBySubRouteId.clear()
                    }
                    val newEtag =
                        resp.etag?.trim()?.takeIf { it.isNotBlank() } ?: expectedEtag.orEmpty()
                    runCatching {
                        localDb.putBlob(
                            key = PlatformLocalCacheStore.KEY_ALL_ROUTE_SHAPES,
                            bytes = ByteArray(0),
                            etag = newEtag,
                            updatedAtMs = ts,
                        )
                    }
                    allShapesSyncedAtMs = ts
                }
            }
        }
    }

    suspend fun getStopClustersForName(stopNameZh: String): List<StopLocationCluster> =
        withContext(ioDispatcher) {
            runCatching { ensureStaticBundleLoaded() }
            val matchingStops = stopsByNameZh[stopNameZh].orEmpty()
            if (matchingStops.isEmpty()) return@withContext emptyList()
            val byId = routesById
            val byPath = routesByPathAttr
            val rawClusters = clusterStopsForName(matchingStops)
            rawClusters.mapIndexed { idx, group ->
                val avgLat = group.sumOf { it.latitude } / group.size
                val avgLon = group.sumOf { it.longitude } / group.size
                val stopIds = group.mapTo(LinkedHashSet()) { it.id }
                val routeEntriesByKey = LinkedHashMap<String, StopRouteEntry>()
                for (st in group) {
                    val meta = byId[st.routeId] ?: byPath[st.routeId]
                    val mainRouteId = meta?.id ?: st.routeId
                    val lineKey = mainRouteId.toString()
                    val dedupKey = "${mainRouteId}_${st.goBack}"
                    if (!routeEntriesByKey.containsKey(dedupKey)) {
                        routeEntriesByKey[dedupKey] = StopRouteEntry(
                            lineKey = lineKey,
                            mainRouteId = mainRouteId,
                            routeName = meta?.nameZh?.takeIf { it.isNotBlank() } ?: lineKey,
                            goBack = st.goBack,
                            departureZh = meta?.departureZh.orEmpty(),
                            destinationZh = meta?.destinationZh.orEmpty(),
                            providerName = meta?.providerName.orEmpty(),
                            stopId = st.id,
                            seqNo = st.seqNo,
                        )
                    }
                }
                StopLocationCluster(
                    code = indexToClusterCode(idx),
                    nameZh = stopNameZh,
                    latitude = avgLat,
                    longitude = avgLon,
                    address = group.firstOrNull { it.address.isNotBlank() }?.address.orEmpty(),
                    directionHint = "",
                    stopIds = stopIds,
                    routes = routeEntriesByKey.values.sortedWith(
                        compareBy<StopRouteEntry> { it.routeName.length }.thenBy { it.routeName },
                    ),
                    routeLinesByLineKey = emptyMap(),
                )
            }
        }

    suspend fun fetchBusArrivalHistory(
        busId: String,
        fromMs: Long? = null,
        toMs: Long? = null,
        beforeMs: Long? = null,
        routeId: Int? = null,
        limit: Int = 100,
    ): ArrivalHistoryPage = withContext(ioDispatcher) {
        val params = LinkedHashMap<String, String>(6).apply {
            put("busId", busId.trim())
            put("limit", limit.toString())
            if (fromMs != null && fromMs > 0L) put("fromMs", fromMs.toString())
            if (toMs != null && toMs > 0L) put("toMs", toMs.toString())
            if (beforeMs != null && beforeMs > 0L) put("beforeMs", beforeMs.toString())
            if (routeId != null && routeId > 0) put("routeId", routeId.toString())
        }
        val resp = httpClient.getBytes(path = "/v1/history/bus", queryParams = params)
        if (!resp.isSuccessful || resp.body == null) {
            throw IllegalStateException("HTTP ${resp.code}")
        }
        decodeArrivalHistoryPage(ArrivalHistoryResponse.ADAPTER.decode(resp.body))
    }

    suspend fun fetchStationArrivalHistory(
        stopName: String? = null,
        stopIds: Collection<Int> = emptyList(),
        routeId: Int? = null,
        goBack: Int? = null,
        fromMs: Long? = null,
        toMs: Long? = null,
        beforeMs: Long? = null,
        limit: Int = 100,
    ): ArrivalHistoryPage = withContext(ioDispatcher) {
        val params = LinkedHashMap<String, String>(8).apply {
            put("limit", limit.toString())
            if (!stopName.isNullOrBlank()) put("stopName", stopName.trim())
            if (stopIds.isNotEmpty()) put("stopIds", stopIds.distinct().joinToString(","))
            if (routeId != null && routeId > 0) put("routeId", routeId.toString())
            if (goBack != null && goBack in 0..2) put("goBack", goBack.toString())
            if (fromMs != null && fromMs > 0L) put("fromMs", fromMs.toString())
            if (toMs != null && toMs > 0L) put("toMs", toMs.toString())
            if (beforeMs != null && beforeMs > 0L) put("beforeMs", beforeMs.toString())
        }
        val resp = httpClient.getBytes(path = "/v1/history/station", queryParams = params)
        if (!resp.isSuccessful || resp.body == null) {
            throw IllegalStateException("HTTP ${resp.code}")
        }
        decodeArrivalHistoryPage(ArrivalHistoryResponse.ADAPTER.decode(resp.body))
    }

    suspend fun suggestHistoryBuses(
        query: String,
        limit: Int = 25,
    ): List<ArrivalBusSuggestionItem> = withContext(ioDispatcher) {
        val params = mapOf(
            "q" to query.trim(),
            "limit" to limit.toString(),
        )
        val resp = httpClient.getBytes(path = "/v1/history/buses/suggest", queryParams = params)
        if (!resp.isSuccessful || resp.body == null) {
            throw IllegalStateException("HTTP ${resp.code}")
        }
        val decoded = ArrivalBusSuggestionsResponse.ADAPTER.decode(resp.body)
        decoded.buses.map {
            ArrivalBusSuggestionItem(
                busId = it.bus_id,
                lastRouteId = it.last_route_id,
                lastRouteName = it.last_route_name,
                lastArrivedAtMs = it.last_arrived_at_ms,
                arrivalCount = it.arrival_count,
            )
        }
    }

    private fun decodeArrivalHistoryPage(decoded: ArrivalHistoryResponse): ArrivalHistoryPage {
        return ArrivalHistoryPage(
            serverTimeMs = decoded.server_time_ms,
            retentionDays = decoded.retention_days.coerceAtLeast(1),
            events = decoded.events.map {
                BusArrivalHistoryItem(
                    id = it.id,
                    busId = it.bus_id,
                    routeId = it.route_id,
                    routeName = it.route_name,
                    goBack = it.go_back,
                    stopId = it.stop_id,
                    stopName = it.stop_name,
                    arrivedAtMs = it.arrived_at_ms,
                    occupancyLevel = ProtoMappers.decodeOccupancyLevel(it.occupancy_level),
                    passengerCount = it.passenger_count_plus_one.takeIf { p -> p > 0 }?.minus(1),
                )
            },
            hasMore = decoded.has_more,
            nextBeforeMs = decoded.next_before_ms.takeIf { decoded.has_more && it > 0L },
        )
    }

    suspend fun ensureRoutesLoaded() = ensureStaticBundleLoaded()

    suspend fun ensureStopsCatalogLoaded(): List<BusStopSearchResult> {
        ensureStaticBundleLoaded()
        return uniqueStopsList
    }

    suspend fun getAllMapStopClusters(): List<MapBusStopCluster> {
        ensureStaticBundleLoaded()
        return allMapStopClusters
    }

    suspend fun searchRemoteBusesByPlate(
        query: String,
        allowRouteMatch: Boolean = false,
        limit: Int = 60,
    ): List<BusInfo> = withContext(ioDispatcher) {
        val trimmed = query.trim()
        runCatching { ensureStaticBundleLoaded() }

        val params = LinkedHashMap<String, String>(4).apply {
            put("q", trimmed)
            put("limit", limit.toString())
            if (allowRouteMatch) put("allowRoute", "1")
        }
        val response = httpClient.getBytes(
            path = "/v1/search/buses",
            queryParams = params,
        )
        if (!response.isSuccessful || response.body == null) return@withContext emptyList()
        val decoded = BusSearchResponse.ADAPTER.decode(response.body)
        val byId = routesById
        val byPath = routesByPathAttr
        decoded.buses.map { ProtoMappers.toBusInfo(it, byId, byPath) }
    }

    suspend fun getStopGroupOverlay(
        targetStopId: Int,
        fallbackStopNameZh: String? = null,
    ): SelectedStopGroupOverlay? = withContext(ioDispatcher) {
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

        val routeIdsToFetch = LinkedHashSet<Int>()
        for (st in matchingStops) {
            val meta = byId[st.routeId] ?: byPath[st.routeId]
            routeIdsToFetch.add(meta?.id ?: st.routeId)
        }
        ensureShapesLoadedBatch(routeIdsToFetch)

        val rawClusters = clusterStopsForName(matchingStops)

        var selectedClusterCode = "A"
        val builtClusters = ArrayList<StopLocationCluster>(rawClusters.size)

        for (clusterIdx in rawClusters.indices) {
            val group = rawClusters[clusterIdx]
            val code = indexToClusterCode(clusterIdx)
            val avgLat = group.sumOf { it.latitude } / group.size
            val avgLon = group.sumOf { it.longitude } / group.size
            val stopIds = HashSet<Int>(group.size * 4 / 3 + 1)
            val routeEntriesByKey = LinkedHashMap<String, StopRouteEntry>()
            val routeLinesByLineKey = LinkedHashMap<String, List<List<GeoPoint>>>()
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
                            if (passName.isNotBlank() && passName != resolvedNameZh && !subsequentOffsets.containsKey(passName)) {
                                subsequentOffsets[passName] = idx - currentIdx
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
                    if (!routeLookupContextByLineKey.containsKey(lineKey)) {
                        routeLookupContextByLineKey[lineKey] = Triple(mainRouteId, pathAttrId, routeName)
                    }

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
    ): SelectedBusRouteOverlay? = withContext(ioDispatcher) {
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

    suspend fun getRouteOverlayForBus(bus: BusInfo): SelectedBusRouteOverlay = withContext(ioDispatcher) {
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
                if (!byStopId.containsKey(busStop.id)) {
                    byStopId[busStop.id] = busStop
                }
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
        catalog.sortWith(
            compareByDescending<BusStopSearchResult> { it.routeCount }
                .thenBy { it.stopNameZh.length }
                .thenBy { it.stopNameZh },
        )

        val computedMapClusters = ArrayList<MapBusStopCluster>(byStopName.size * 2)
        for ((stopNameZh, stopsList) in byStopName) {
            val rawClusters = clusterStopsForName(stopsList)
            val hasMultiple = rawClusters.size > 1
            for (clusterIdx in rawClusters.indices) {
                val group = rawClusters[clusterIdx]
                val avgLat = group.sumOf { it.latitude } / group.size
                val avgLon = group.sumOf { it.longitude } / group.size
                computedMapClusters.add(
                    MapBusStopCluster(
                        stopNameZh = stopNameZh,
                        clusterCode = indexToClusterCode(clusterIdx),
                        hasMultipleClusters = hasMultiple,
                        representativeStopId = group[0].id,
                        latitude = avgLat,
                        longitude = avgLon,
                    ),
                )
            }
        }

        routesById = byId
        routesByPathAttr = byPath
        uniqueRoutesList = ArrayList(byId.values)
        stopsByRoute = stopsMap
        stopById = byStopId
        stopsByNameZh = byStopName
        uniqueStopsList = catalog
        allMapStopClusters = computedMapClusters
    }

    private fun hasShapeCached(routeId: Int): Boolean =
        withPlatformLock(shapeCacheLock) { shapesByRouteId.containsKey(routeId) }

    private fun getRouteShapes(routeId: Int): List<DecodedRouteShape> =
        withPlatformLock(shapeCacheLock) { shapesByRouteId[routeId].orEmpty() }

    private fun getSubRouteShapes(subRouteId: Int): List<DecodedRouteShape> =
        withPlatformLock(shapeCacheLock) { shapesBySubRouteId[subRouteId].orEmpty() }

    private suspend fun ensureShapeLoaded(routeId: Int?) {
        if (routeId == null || routeId <= 0) return
        if (hasShapeCached(routeId)) return

        shapeFetchMutex.withLock {
            if (hasShapeCached(routeId)) return@withLock
            val now = currentTimeMillis()
            val cached = runCatching { localDb.getRouteShape(routeId) }.getOrNull()
            if (cached != null && cached.bytes.isNotEmpty()) {
                val decodedOk = runCatching {
                    storeDecodedShape(RouteShapeResponse.ADAPTER.decode(cached.bytes))
                }.isSuccess
                if (decodedOk) {
                    if (allShapesSyncedAtMs == 0L && (now - cached.updatedAtMs) >= SHAPE_DISK_FRESH_MS) {
                        scheduleBackgroundShapeRevalidate(routeId, cached.etag)
                    }
                    return@withLock
                }
            }

            val savedEtag = cached?.etag?.takeIf { it.isNotBlank() }
            runCatching {
                val resp = httpClient.getBytes(
                    path = "/v1/routes/$routeId/shape",
                    ifNoneMatch = savedEtag,
                )
                when {
                    resp.code == 304 && cached != null -> {
                        val ts = currentTimeMillis()
                        runCatching { localDb.touchRouteShapeTimestamp(routeId, ts) }
                        storeDecodedShape(RouteShapeResponse.ADAPTER.decode(cached.bytes))
                    }

                    resp.isSuccessful && resp.body != null -> {
                        val bytes = resp.body
                        val decoded = RouteShapeResponse.ADAPTER.decode(bytes)
                        storeDecodedShape(decoded)
                        val newEtag = resp.etag?.trim().orEmpty()
                        runCatching {
                            localDb.putRouteShape(routeId, bytes, newEtag, currentTimeMillis())
                        }
                    }

                    else -> Unit
                }
            }
        }
    }

    private fun scheduleBackgroundShapeRevalidate(routeId: Int, savedEtag: String) {
        val added = withPlatformLock(shapeCacheLock) { revalidatingShapeIds.add(routeId) }
        if (!added) return
        repoScope.launch {
            try {
                val resp = httpClient.getBytes(
                    path = "/v1/routes/$routeId/shape",
                    ifNoneMatch = savedEtag.takeIf { it.isNotBlank() },
                )
                val ts = currentTimeMillis()
                when {
                    resp.code == 304 -> {
                        runCatching { localDb.touchRouteShapeTimestamp(routeId, ts) }
                    }

                    resp.isSuccessful && resp.body != null -> {
                        val bytes = resp.body
                        val decoded = RouteShapeResponse.ADAPTER.decode(bytes)
                        storeDecodedShape(decoded)
                        val newEtag = resp.etag?.trim().orEmpty()
                        runCatching { localDb.putRouteShape(routeId, bytes, newEtag, ts) }
                    }
                }
            } catch (_: Exception) {
                // Keep stale-while-revalidate cached shape
            } finally {
                withPlatformLock(shapeCacheLock) { revalidatingShapeIds.remove(routeId) }
            }
        }
    }

    private suspend fun ensureShapesLoadedBatch(routeIds: Set<Int>) {
        val candidateIds = withPlatformLock(shapeCacheLock) {
            routeIds.filter { it > 0 && !shapesByRouteId.containsKey(it) }
        }
        if (candidateIds.isEmpty()) return

        val now = currentTimeMillis()
        val cachedMap = runCatching { localDb.getRouteShapesBatch(candidateIds) }
            .getOrDefault(emptyMap())
        val missing = ArrayList<Int>()

        for (id in candidateIds) {
            val cached = cachedMap[id]
            if (cached != null && cached.bytes.isNotEmpty()) {
                val loaded = runCatching {
                    storeDecodedShape(RouteShapeResponse.ADAPTER.decode(cached.bytes))
                }.isSuccess
                if (loaded) {
                    if (allShapesSyncedAtMs == 0L && (now - cached.updatedAtMs) >= SHAPE_DISK_FRESH_MS) {
                        scheduleBackgroundShapeRevalidate(id, cached.etag)
                    }
                    continue
                }
            }
            missing.add(id)
        }
        if (missing.isEmpty()) return

        shapeFetchMutex.withLock {
            val stillMissing = withPlatformLock(shapeCacheLock) {
                missing.filter { !shapesByRouteId.containsKey(it) }
            }
            if (stillMissing.isEmpty()) return@withLock

            for (chunk in stillMissing.chunked(60)) {
                val idsParam = chunk.joinToString(",")
                runCatching {
                    val resp = httpClient.getBytes(
                        path = "/v1/routes/shapes",
                        queryParams = mapOf("ids" to idsParam),
                    )
                    if (resp.isSuccessful && resp.body != null) {
                        val batch = BatchRouteShapesResponse.ADAPTER.decode(resp.body)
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
                            localDb.putRouteShapesBatch(toPersist, currentTimeMillis())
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
            val lines = ArrayList<List<GeoPoint>>(sub.polylines.size)
            for (poly in sub.polylines) {
                val pts = CoordPacker.decodePolyline(poly) { lat, lon -> GeoPoint.fromLngLat(lon, lat) }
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
        withPlatformLock(shapeCacheLock) {
            shapesByRouteId[response.route_id] = routeShapes
            for ((subId, list) in bySub) {
                shapesBySubRouteId[subId] = list
            }
        }
    }

    private data class ResolvedDirectionalOverlayData(
        val stops: List<BusStop>,
        val routeLines: List<List<GeoPoint>>,
        val oppositeStops: List<BusStop>,
        val oppositeRouteLines: List<List<GeoPoint>>,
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
            getSubRouteShapes(pathAttrId)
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
            val allMain = getRouteShapes(mainRouteId)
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
    ): Pair<List<BusStop>, List<List<GeoPoint>>> {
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

        val rawLines: List<List<GeoPoint>> = matchedShapes
            .flatMap { it.lines }
            .filter { it.size >= 2 }
            .ifEmpty {
                if (directionalStops.size >= 2) {
                    listOf(directionalStops.map { GeoPoint.fromLngLat(it.longitude, it.latitude) })
                } else {
                    emptyList()
                }
            }

        val orientedLines = orientLinesAlongStops(rawLines, directionalStops)
        return directionalStops to orientedLines
    }

    private fun orientLinesAlongStops(
        lines: List<List<GeoPoint>>,
        stops: List<BusStop>,
    ): List<List<GeoPoint>> {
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

    private fun findNearestStopIndex(pt: GeoPoint, stops: List<BusStop>): Int {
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

    private fun clusterStopsForName(matchingStops: List<BusStop>): List<MutableList<BusStop>> {
        val clusterRadiusSq = 0.00022 * 0.00022
        val rawClusters = ArrayList<MutableList<BusStop>>(4)
        for (i in matchingStops.indices) {
            val stop = matchingStops[i]
            var assigned: MutableList<BusStop>? = null
            for (j in rawClusters.indices) {
                val group = rawClusters[j]
                val rep = group[0]
                if (sqDist(
                        stop.longitude,
                        stop.latitude,
                        rep.longitude,
                        rep.latitude
                    ) <= clusterRadiusSq
                ) {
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
        return rawClusters
    }

    private fun indexToClusterCode(index: Int): String {
        if (index in 0..25) return ('A' + index).toString()
        val first = ('A' + (index / 26 - 1).coerceAtLeast(0))
        val second = ('A' + (index % 26))
        return "$first$second"
    }

    companion object {
        private const val STATIC_REFRESH_INTERVAL_MS = 6L * 3600_000L
        private const val STATIC_MANIFEST_CHECK_INTERVAL_MS = 6L * 3600_000L
        private const val YOUBIKE_CATALOG_REFRESH_INTERVAL_MS = 6L * 3600_000L
        private const val SHAPE_DISK_FRESH_MS = 24L * 3600_000L
    }
}
