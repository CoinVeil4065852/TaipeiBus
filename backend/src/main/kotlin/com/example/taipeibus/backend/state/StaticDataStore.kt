package com.example.taipeibus.backend.state

import com.example.taipeibus.backend.upstream.BusUpstreamSource
import com.example.taipeibus.backend.upstream.RawBusShape
import com.example.taipeibus.backend.upstream.RawBusStop
import com.example.taipeibus.backend.upstream.RouteCatalogData
import com.example.taipeibus.backend.upstream.RoutePathGenerator
import com.example.taipeibus.backend.upstream.WktSimplifier
import com.example.taipeibus.proto.v1.BatchRouteShapesResponse
import com.example.taipeibus.proto.v1.CompactStopRecord
import com.example.taipeibus.proto.v1.PathAttributeAlias
import com.example.taipeibus.proto.v1.RouteShapeResponse
import com.example.taipeibus.proto.v1.RouteStopsRecord
import com.example.taipeibus.proto.v1.StaticBundle
import com.example.taipeibus.proto.v1.StaticManifest
import com.example.taipeibus.proto.v1.StopCatalogRecord
import com.example.taipeibus.proto.v1.SubRouteShape
import com.example.taipeibus.shared.CoordPacker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.slf4j.LoggerFactory
import java.security.MessageDigest

data class CachedBinaryPayload(
    val bytes: ByteArray,
    val etag: String,
    val generatedAtMs: Long,
)

data class StopLookupSnapshot(
    val routeCatalog: RouteCatalogData,
    val stopsById: Map<Int, RawBusStop>,
    val stopsByRouteAndDirection: Map<Pair<Int, Int>, List<RawBusStop>>,
)

class StaticDataStore(
    private val upstream: BusUpstreamSource,
    private val ttlMillis: Long = DEFAULT_TTL_MS,
    private val clock: () -> Long = System::currentTimeMillis,
    private val simplifyEpsilonDeg: Double = WktSimplifier.DEFAULT_EPSILON_DEG,
    private val routePathGenerator: RoutePathGenerator? = null,
    private val backgroundScope: CoroutineScope? = null,
) {
    private val logger = LoggerFactory.getLogger(StaticDataStore::class.java)
    private val refreshMutex = Mutex()
    private val missingShapeGenMutex = Mutex()
    private var missingShapeGenJob: Job? = null

    @Volatile
    private var snapshot: StaticSnapshot? = null

    private data class StaticSnapshot(
        val generatedAtMs: Long,
        val routeCatalog: RouteCatalogData,
        val bundlePayload: CachedBinaryPayload,
        val allShapesPayload: CachedBinaryPayload,
        val shapesByRouteId: Map<Int, CachedBinaryPayload>,
        val shapeMessagesByRouteId: Map<Int, RouteShapeResponse>,
        val stopsById: Map<Int, RawBusStop>,
        val stopsByRouteAndDirection: Map<Pair<Int, Int>, List<RawBusStop>>,
    )

    private class StopCatalogAccumulator(
        val representativeStopId: Int,
        var nameEn: String,
        var address: String,
        var latSum: Double = 0.0,
        var lonSum: Double = 0.0,
        var coordCount: Int = 0,
    ) {
        val routeIds = LinkedHashSet<Int>()
        val routeNames = LinkedHashSet<String>()
    }

    private class StringPool {
        private val indexByValue = LinkedHashMap<String, Int>(8192)
        private val values = ArrayList<String>(8192)

        init {
            // Index 0 is always empty string so proto3 default 0 maps cleanly to ""
            intern("")
        }

        fun intern(value: String): Int {
            return indexByValue.getOrPut(value) {
                val idx = values.size
                values.add(value)
                idx
            }
        }

        fun toList(): List<String> = values
    }

    suspend fun getRouteCatalog(): RouteCatalogData {
        return ensureLoaded().routeCatalog
    }

    suspend fun getStaticBundle(): CachedBinaryPayload {
        return ensureLoaded().bundlePayload
    }

    suspend fun getAllRouteShapes(): CachedBinaryPayload {
        return ensureLoaded().allShapesPayload
    }

    suspend fun getStaticManifest(youBikeEtag: String): StaticManifest {
        val snap = ensureLoaded()
        return StaticManifest(
            bundle_etag = snap.bundlePayload.etag,
            shapes_etag = snap.allShapesPayload.etag,
            youbike_etag = youBikeEtag,
            generated_at_ms = snap.generatedAtMs,
        )
    }

    suspend fun getStopLookupSnapshot(): StopLookupSnapshot {
        val snap = ensureLoaded()
        return StopLookupSnapshot(
            routeCatalog = snap.routeCatalog,
            stopsById = snap.stopsById,
            stopsByRouteAndDirection = snap.stopsByRouteAndDirection,
        )
    }

    fun currentStopLookupSnapshot(): StopLookupSnapshot? {
        val snap = snapshot ?: return null
        return StopLookupSnapshot(
            routeCatalog = snap.routeCatalog,
            stopsById = snap.stopsById,
            stopsByRouteAndDirection = snap.stopsByRouteAndDirection,
        )
    }

    suspend fun getRouteShape(routeId: Int): CachedBinaryPayload? {
        val snap = ensureLoaded()
        val resolvedId = snap.routeCatalog.pathAttrToMainId[routeId] ?: routeId
        return snap.shapesByRouteId[resolvedId] ?: snap.shapesByRouteId[routeId]
    }

    suspend fun getBatchRouteShapes(routeIds: List<Int>): CachedBinaryPayload {
        val snap = ensureLoaded()
        val seen = LinkedHashSet<Int>(routeIds.size)
        val responses = ArrayList<RouteShapeResponse>(routeIds.size)
        for (rawId in routeIds) {
            val resolvedId = snap.routeCatalog.pathAttrToMainId[rawId] ?: rawId
            if (!seen.add(resolvedId)) continue
            val shape = snap.shapeMessagesByRouteId[resolvedId]
                ?: snap.shapeMessagesByRouteId[rawId]
            if (shape != null) {
                responses.add(shape)
            }
        }
        val batch = BatchRouteShapesResponse(routes = responses)
        val bytes = BatchRouteShapesResponse.ADAPTER.encode(batch)
        return CachedBinaryPayload(
            bytes = bytes,
            etag = computeEtag(bytes),
            generatedAtMs = snap.generatedAtMs,
        )
    }

    fun lastGeneratedAtMs(): Long = snapshot?.generatedAtMs ?: 0L

    private suspend fun ensureLoaded(): StaticSnapshot {
        val current = snapshot
        val now = clock()
        if (current != null && (now - current.generatedAtMs) < ttlMillis) {
            return current
        }

        return refreshMutex.withLock {
            val again = snapshot
            val lockedNow = clock()
            if (again != null && (lockedNow - again.generatedAtMs) < ttlMillis) {
                return@withLock again
            }
            try {
                val fresh = fetchAndBuildSnapshot(lockedNow)
                snapshot = fresh
                fresh
            } catch (e: Exception) {
                if (again != null) {
                    logger.warn(
                        "Static refresh failed; serving stale snapshot ({} ms old): {}",
                        lockedNow - again.generatedAtMs,
                        e.message,
                    )
                    again
                } else {
                    throw e
                }
            }
        }
    }

    private suspend fun fetchAndBuildSnapshot(nowMs: Long): StaticSnapshot = coroutineScope {
        logger.info("Fetching static Greater Taipei (Taipei + New Taipei) bus datasets (routes, stops, shapes)...")
        val routesDeferred = async { upstream.fetchRoutes() }
        val stopsDeferred = async { upstream.fetchStops() }
        val shapesDeferred = async { upstream.fetchShapes() }

        val routeCatalog = routesDeferred.await()
        val stopsByRoute = stopsDeferred.await()
        val rawShapes = shapesDeferred.await()

        // Canonical content hash ignores generated_at_ms so clients only re-download on real changes.
        val canonicalBundle = buildStaticBundle(0L, routeCatalog, stopsByRoute)
        val canonicalBundleBytes = StaticBundle.ADAPTER.encode(canonicalBundle)
        val bundleEtag = computeEtag(canonicalBundleBytes)
        val bundleBytes = StaticBundle.ADAPTER.encode(canonicalBundle.copy(generated_at_ms = nowMs))
        val bundlePayload = CachedBinaryPayload(
            bytes = bundleBytes,
            etag = bundleEtag,
            generatedAtMs = nowMs,
        )

        val (stopsById, stopsByRouteDir) = buildStopLookups(routeCatalog, stopsByRoute)

        val (shapeMessages, shapePayloads) = buildRouteShapes(nowMs, rawShapes)
        val mutableMessages = HashMap(shapeMessages)
        val mutablePayloads = HashMap(shapePayloads)

        val missingRoutes = findMissingShapeRoutes(routeCatalog, stopsByRoute, mutableMessages)
        val uncachedMissing = ArrayList<Pair<Int, Map<Int, List<RawBusStop>>>>()

        if (routePathGenerator != null && missingRoutes.isNotEmpty()) {
            for ((routeId, dirStops) in missingRoutes) {
                val cachedShapes = routePathGenerator.loadCachedShape(routeId, dirStops)
                if (!cachedShapes.isNullOrEmpty()) {
                    addGeneratedShape(
                        nowMs,
                        routeId,
                        cachedShapes,
                        mutableMessages,
                        mutablePayloads
                    )
                } else {
                    uncachedMissing.add(routeId to dirStops)
                }
            }
            if (uncachedMissing.isNotEmpty() && backgroundScope == null) {
                for ((routeId, dirStops) in uncachedMissing) {
                    val generated = runCatching {
                        routePathGenerator.generateRouteShape(routeId, dirStops)
                    }.getOrDefault(emptyList())
                    if (generated.isNotEmpty()) {
                        addGeneratedShape(
                            nowMs,
                            routeId,
                            generated,
                            mutableMessages,
                            mutablePayloads
                        )
                    }
                }
                uncachedMissing.clear()
            }
        }

        val allShapesPayload = buildAllShapesPayload(nowMs, mutableMessages)

        logger.info(
            "StaticDataStore built: routes={}, stopRoutes={}, catalogStops={}, shapes={}, missingUncached={}, bundleBytes={}, allShapesBytes={}",
            canonicalBundle.routes.size,
            canonicalBundle.route_stops.size,
            canonicalBundle.stop_catalog.size,
            mutablePayloads.size,
            uncachedMissing.size,
            bundleBytes.size,
            allShapesPayload.bytes.size,
        )

        val built = StaticSnapshot(
            generatedAtMs = nowMs,
            routeCatalog = routeCatalog,
            bundlePayload = bundlePayload,
            allShapesPayload = allShapesPayload,
            shapesByRouteId = mutablePayloads,
            shapeMessagesByRouteId = mutableMessages,
            stopsById = stopsById,
            stopsByRouteAndDirection = stopsByRouteDir,
        )

        if (routePathGenerator != null && backgroundScope != null && uncachedMissing.isNotEmpty()) {
            scheduleBackgroundMissingShapeGeneration(backgroundScope, uncachedMissing)
        }

        built
    }

    private fun scheduleBackgroundMissingShapeGeneration(
        scope: CoroutineScope,
        missingRoutes: List<Pair<Int, Map<Int, List<RawBusStop>>>>,
    ) {
        val generator = routePathGenerator ?: return
        scope.launch {
            missingShapeGenMutex.withLock {
                if (missingShapeGenJob?.isActive == true) return@withLock
                missingShapeGenJob = scope.launch {
                    logger.info(
                        "Generating road-snapped shapes for {} missing routes...",
                        missingRoutes.size
                    )
                    val newlyGenerated = HashMap<Int, List<SubRouteShape>>()
                    for ((routeId, dirStops) in missingRoutes) {
                        val shapes = runCatching {
                            generator.generateRouteShape(routeId, dirStops)
                        }.onFailure { err ->
                            logger.warn(
                                "Road path generation failed for route {}: {}",
                                routeId,
                                err.message
                            )
                        }.getOrDefault(emptyList())
                        if (shapes.isNotEmpty()) {
                            newlyGenerated[routeId] = shapes
                        }
                    }
                    if (newlyGenerated.isEmpty()) return@launch
                    refreshMutex.withLock {
                        val current = snapshot ?: return@withLock
                        val nowMs = clock()
                        val updatedMessages = HashMap(current.shapeMessagesByRouteId)
                        val updatedPayloads = HashMap(current.shapesByRouteId)
                        for ((routeId, shapes) in newlyGenerated) {
                            addGeneratedShape(
                                nowMs,
                                routeId,
                                shapes,
                                updatedMessages,
                                updatedPayloads
                            )
                        }
                        val updatedAllShapes = buildAllShapesPayload(nowMs, updatedMessages)
                        snapshot = current.copy(
                            allShapesPayload = updatedAllShapes,
                            shapesByRouteId = updatedPayloads,
                            shapeMessagesByRouteId = updatedMessages,
                        )
                        logger.info(
                            "Merged {} newly generated road-snapped shapes (total shapes={}, allShapesBytes={})",
                            newlyGenerated.size,
                            updatedPayloads.size,
                            updatedAllShapes.bytes.size,
                        )
                    }
                }
            }
        }
    }

    private fun findMissingShapeRoutes(
        routeCatalog: RouteCatalogData,
        stopsByRoute: Map<Int, List<RawBusStop>>,
        existingShapes: Map<Int, RouteShapeResponse>,
    ): List<Pair<Int, Map<Int, List<RawBusStop>>>> {
        val missing = ArrayList<Pair<Int, Map<Int, List<RawBusStop>>>>()
        for ((routeId, meta) in routeCatalog.byId.entries.sortedBy { it.key }) {
            val hasShape = existingShapes.containsKey(routeId) ||
                    (meta.path_attribute_id > 0 && existingShapes.containsKey(meta.path_attribute_id))
            if (hasShape) continue

            val rawStops = stopsByRoute[routeId]
                ?.takeIf { it.isNotEmpty() }
                ?: stopsByRoute[meta.path_attribute_id]?.takeIf { it.isNotEmpty() }
                ?: continue

            val byDir = rawStops.groupBy { it.goBack }
                .filterValues { it.size >= 2 }
            if (byDir.isNotEmpty()) {
                missing.add(routeId to byDir)
            }
        }
        return missing
    }

    private fun addGeneratedShape(
        generatedAtMs: Long,
        routeId: Int,
        shapes: List<SubRouteShape>,
        messageMap: MutableMap<Int, RouteShapeResponse>,
        payloadMap: MutableMap<Int, CachedBinaryPayload>,
    ) {
        val response = RouteShapeResponse(route_id = routeId, shapes = shapes)
        val bytes = RouteShapeResponse.ADAPTER.encode(response)
        messageMap[routeId] = response
        payloadMap[routeId] = CachedBinaryPayload(
            bytes = bytes,
            etag = computeEtag(bytes),
            generatedAtMs = generatedAtMs,
        )
    }

    private fun buildAllShapesPayload(
        generatedAtMs: Long,
        shapeMessages: Map<Int, RouteShapeResponse>,
    ): CachedBinaryPayload {
        val sortedRoutes = shapeMessages.values.sortedBy { it.route_id }
        val bytes = BatchRouteShapesResponse.ADAPTER.encode(
            BatchRouteShapesResponse(routes = sortedRoutes),
        )
        return CachedBinaryPayload(
            bytes = bytes,
            etag = computeEtag(bytes),
            generatedAtMs = generatedAtMs,
        )
    }

    private fun buildStopLookups(
        routeCatalog: RouteCatalogData,
        stopsByRoute: Map<Int, List<RawBusStop>>,
    ): Pair<Map<Int, RawBusStop>, Map<Pair<Int, Int>, List<RawBusStop>>> {
        val byId = HashMap<Int, RawBusStop>(16_384)
        val byRouteDir = HashMap<Pair<Int, Int>, MutableList<RawBusStop>>(2048)
        for ((routeId, rawStops) in stopsByRoute) {
            val mainId = routeCatalog.pathAttrToMainId[routeId] ?: routeId
            for (st in rawStops) {
                if (!byId.containsKey(st.id)) {
                    byId[st.id] = st
                }
                byRouteDir.getOrPut(mainId to st.goBack) { ArrayList(32) }.add(st)
            }
        }
        return byId to byRouteDir
    }

    private fun buildStaticBundle(
        generatedAtMs: Long,
        routeCatalog: RouteCatalogData,
        stopsByRoute: Map<Int, List<RawBusStop>>,
    ): StaticBundle {
        val nameZhPool = StringPool()
        val nameEnPool = StringPool()
        val addressPool = StringPool()

        val accByName = LinkedHashMap<String, StopCatalogAccumulator>(8192)
        val routeStopsList = ArrayList<RouteStopsRecord>(stopsByRoute.size)

        val sortedRouteIds = stopsByRoute.keys.sorted()
        for (routeId in sortedRouteIds) {
            val rawStops = stopsByRoute[routeId].orEmpty()
            val sortedStops = rawStops.sortedWith(
                compareBy<RawBusStop> { it.goBack }.thenBy { it.seqNo }.thenBy { it.id },
            )
            val compactStops = ArrayList<CompactStopRecord>(sortedStops.size)
            for (st in sortedStops) {
                val zhIdx = nameZhPool.intern(st.nameZh)
                val enIdx = nameEnPool.intern(st.nameEn)
                val addrIdx = addressPool.intern(st.address)
                compactStops.add(
                    CompactStopRecord(
                        stop_id = st.id,
                        seq_no = st.seqNo,
                        go_back = st.goBack,
                        name_zh_idx = zhIdx,
                        name_en_idx = enIdx,
                        address_idx = addrIdx,
                        lat_e6 = CoordPacker.toE6(st.latitude),
                        lon_e6 = CoordPacker.toE6(st.longitude),
                    ),
                )

                if (st.nameZh.isNotBlank()) {
                    val acc = accByName.getOrPut(st.nameZh) {
                        StopCatalogAccumulator(
                            representativeStopId = st.id,
                            nameEn = st.nameEn,
                            address = st.address,
                        )
                    }
                    if (acc.nameEn.isBlank() && st.nameEn.isNotBlank()) acc.nameEn = st.nameEn
                    if (acc.address.isBlank() && st.address.isNotBlank()) acc.address = st.address
                    acc.latSum += st.latitude
                    acc.lonSum += st.longitude
                    acc.coordCount++

                    val mainId = routeCatalog.pathAttrToMainId[st.routeId] ?: st.routeId
                    val meta = routeCatalog.byId[mainId]
                    val routeName = meta?.name_zh?.takeIf { it.isNotBlank() } ?: mainId.toString()
                    acc.routeIds.add(mainId)
                    acc.routeNames.add(routeName)
                }
            }
            if (compactStops.isNotEmpty()) {
                routeStopsList.add(
                    RouteStopsRecord(
                        route_id = routeId,
                        stops = compactStops,
                    ),
                )
            }
        }

        val catalogEntries = accByName.entries
            .filter { it.value.coordCount > 0 }
            .sortedWith(
                compareByDescending<Map.Entry<String, StopCatalogAccumulator>> { it.value.routeIds.size }
                    .thenBy { it.key.length }
                    .thenBy { it.key },
            )
            .map { (nameZh, acc) ->
                StopCatalogRecord(
                    name_zh_idx = nameZhPool.intern(nameZh),
                    name_en_idx = nameEnPool.intern(acc.nameEn),
                    address_idx = addressPool.intern(acc.address),
                    representative_stop_id = acc.representativeStopId,
                    lat_e6 = CoordPacker.toE6(acc.latSum / acc.coordCount),
                    lon_e6 = CoordPacker.toE6(acc.lonSum / acc.coordCount),
                    route_count = acc.routeIds.size,
                    sample_route_names = acc.routeNames.take(5),
                )
            }

        val sortedRoutes = routeCatalog.byId.values.sortedBy { it.id }
        val sortedAliases = routeCatalog.pathAttrToMainId.entries
            .filter { it.key != it.value }
            .sortedBy { it.key }
            .map { (pathAttrId, mainRouteId) ->
                PathAttributeAlias(
                    path_attribute_id = pathAttrId,
                    main_route_id = mainRouteId,
                )
            }

        return StaticBundle(
            generated_at_ms = generatedAtMs,
            routes = sortedRoutes,
            path_aliases = sortedAliases,
            stop_names_zh = nameZhPool.toList(),
            stop_names_en = nameEnPool.toList(),
            addresses = addressPool.toList(),
            route_stops = routeStopsList,
            stop_catalog = catalogEntries,
        )
    }

    private fun buildRouteShapes(
        generatedAtMs: Long,
        rawShapes: List<RawBusShape>,
    ): Pair<Map<Int, RouteShapeResponse>, Map<Int, CachedBinaryPayload>> {
        val grouped = HashMap<Int, MutableList<SubRouteShape>>(2048)
        for (raw in rawShapes) {
            val encodedPolylines = WktSimplifier.parseSimplifyAndEncode(raw.wkt, simplifyEpsilonDeg)
            if (encodedPolylines.isEmpty()) continue
            grouped.getOrPut(raw.routeId) { ArrayList(4) }.add(
                SubRouteShape(
                    sub_route_id = raw.subRouteId,
                    go_back = raw.goBack,
                    polylines = encodedPolylines,
                ),
            )
        }

        val messageMap = HashMap<Int, RouteShapeResponse>(grouped.size * 4 / 3 + 1)
        val payloadMap = HashMap<Int, CachedBinaryPayload>(grouped.size * 4 / 3 + 1)
        for ((routeId, subShapes) in grouped) {
            val sortedSubs = subShapes.sortedWith(
                compareBy<SubRouteShape> { it.go_back }.thenBy { it.sub_route_id },
            )
            val response = RouteShapeResponse(
                route_id = routeId,
                shapes = sortedSubs,
            )
            val bytes = RouteShapeResponse.ADAPTER.encode(response)
            messageMap[routeId] = response
            payloadMap[routeId] = CachedBinaryPayload(
                bytes = bytes,
                etag = computeEtag(bytes),
                generatedAtMs = generatedAtMs,
            )
        }
        return messageMap to payloadMap
    }

    private fun computeEtag(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(34)
        sb.append('"')
        // 16 bytes (32 hex chars) is collision-free for HTTP ETag while staying compact
        for (i in 0 until 16) {
            val b = digest[i].toInt() and 0xFF
            sb.append(HEX_CHARS[b ushr 4])
            sb.append(HEX_CHARS[b and 0x0F])
        }
        sb.append('"')
        return sb.toString()
    }

    companion object {
        const val DEFAULT_TTL_MS = 12L * 3600_000L
        private val HEX_CHARS = "0123456789abcdef".toCharArray()
    }
}
