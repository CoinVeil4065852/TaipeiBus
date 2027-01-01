package com.example.taipeibus.backend.upstream

import com.example.taipeibus.proto.v1.BusRecord
import com.example.taipeibus.proto.v1.EstimateRecord
import com.example.taipeibus.proto.v1.RouteMetaRecord
import com.example.taipeibus.shared.TaipeiTimeUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap

data class NamedBusSource(
    val name: String,
    val source: BusUpstreamSource,
)

class CompositeBusUpstreamSource(
    private val sources: List<NamedBusSource>,
    private val clock: () -> Long = System::currentTimeMillis,
    private val staleFeedExpiryMs: Long = DEFAULT_STALE_FEED_EXPIRY_MS,
) : BusUpstreamSource {

    init {
        require(sources.isNotEmpty()) { "At least one BusUpstreamSource is required" }
    }

    private val logger = LoggerFactory.getLogger(CompositeBusUpstreamSource::class.java)

    private data class CachedFeed<T>(
        val value: T,
        val lastSuccessMs: Long,
    )

    private sealed interface FeedFetchOutcome<out T> {
        data class Updated<T>(val value: T) : FeedFetchOutcome<T>
        data object NotModified : FeedFetchOutcome<Nothing>
        data class Failed(val error: Exception) : FeedFetchOutcome<Nothing>
    }

    private val liveBusCache = ConcurrentHashMap<String, CachedFeed<LiveBusBatch>>(sources.size)
    private val estimateCache = ConcurrentHashMap<String, CachedFeed<Map<Int, List<EstimateRecord>>>>(sources.size)

    override suspend fun fetchRoutes(): RouteCatalogData = coroutineScope {
        val catalogs = sources.map { named ->
            async { named.source.fetchRoutes() }
        }.awaitAll()

        val mergedById = HashMap<Int, RouteMetaRecord>(2048)
        val mergedPathAttr = HashMap<Int, Int>(4096)

        for (catalog in catalogs) {
            for ((id, meta) in catalog.byId) {
                val existing = mergedById[id]
                if (existing == null ||
                    BusUpstreamClient.routeMainScore(meta) > BusUpstreamClient.routeMainScore(existing)
                ) {
                    mergedById[id] = meta
                }
            }
        }
        for (catalog in catalogs) {
            for ((pathAttrId, mainId) in catalog.pathAttrToMainId) {
                if (mergedById.containsKey(mainId)) {
                    mergedPathAttr.putIfAbsent(pathAttrId, mainId)
                }
            }
        }
        for ((id, meta) in mergedById) {
            mergedPathAttr[meta.path_attribute_id] = id
        }

        if (mergedById.isEmpty()) {
            throw IllegalStateException("Composite BusUpstreamSource returned no valid routes")
        }
        RouteCatalogData(
            byId = mergedById,
            pathAttrToMainId = mergedPathAttr,
        )
    }

    override suspend fun fetchStops(): Map<Int, List<RawBusStop>> = coroutineScope {
        val stopMaps = sources.map { named ->
            async { named.source.fetchStops() }
        }.awaitAll()

        val merged = HashMap<Int, List<RawBusStop>>(2048)
        for (stopMap in stopMaps) {
            for ((routeId, stops) in stopMap) {
                val existing = merged[routeId]
                if (existing == null) {
                    merged[routeId] = stops
                } else {
                    val seenIds = HashSet<Int>(existing.size + stops.size)
                    val combined = ArrayList<RawBusStop>(existing.size + stops.size)
                    for (st in existing) {
                        if (seenIds.add(st.id)) combined.add(st)
                    }
                    for (st in stops) {
                        if (seenIds.add(st.id)) combined.add(st)
                    }
                    merged[routeId] = combined
                }
            }
        }

        if (merged.isEmpty()) {
            throw IllegalStateException("Composite BusUpstreamSource returned no valid stops")
        }
        merged
    }

    override suspend fun fetchShapes(): List<RawBusShape> = coroutineScope {
        val shapeLists = sources.map { named ->
            async { named.source.fetchShapes() }
        }.awaitAll()

        var totalSize = 0
        for (list in shapeLists) {
            totalSize += list.size
        }
        val merged = ArrayList<RawBusShape>(totalSize)
        for (list in shapeLists) {
            merged.addAll(list)
        }
        if (merged.isEmpty()) {
            throw IllegalStateException("Composite BusUpstreamSource returned no valid shapes")
        }
        merged
    }

    override suspend fun fetchLiveBuses(routeCatalog: RouteCatalogData): LiveBusBatch? = coroutineScope {
        val outcomes = sources.map { named ->
            async {
                named.name to try {
                    val batch = named.source.fetchLiveBuses(routeCatalog)
                    if (batch != null) {
                        FeedFetchOutcome.Updated(batch)
                    } else {
                        FeedFetchOutcome.NotModified
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    logger.warn("Upstream '{}' GetBusData poll failed: {}", named.name, e.message)
                    FeedFetchOutcome.Failed(e)
                }
            }
        }.awaitAll()

        val now = clock()
        var successCount = 0
        var updatedCount = 0
        var expiredAny = false
        var firstError: Exception? = null

        for ((name, outcome) in outcomes) {
            when (outcome) {
                is FeedFetchOutcome.Updated -> {
                    liveBusCache[name] = CachedFeed(outcome.value, now)
                    successCount++
                    updatedCount++
                }
                FeedFetchOutcome.NotModified -> {
                    liveBusCache.computeIfPresent(name) { _, existing ->
                        existing.copy(lastSuccessMs = now)
                    }
                    successCount++
                }
                is FeedFetchOutcome.Failed -> {
                    if (firstError == null) firstError = outcome.error
                    val existing = liveBusCache[name]
                    if (existing != null && (now - existing.lastSuccessMs) > staleFeedExpiryMs) {
                        liveBusCache.remove(name, existing)
                        expiredAny = true
                    }
                }
            }
        }

        if (successCount == 0) {
            throw firstError ?: IllegalStateException("All bus upstream sources failed")
        }
        if (updatedCount == 0 && !expiredAny) {
            return@coroutineScope null
        }

        var latestUpdateTime = ""
        var latestUpdateEpochMs = Long.MIN_VALUE
        val mergedBuses = HashMap<String, BusRecord>(4096)

        for (named in sources) {
            val cached = liveBusCache[named.name]?.value ?: continue
            val candidateTime = cached.updateTime.trim()
            if (candidateTime.isNotEmpty()) {
                val parsedMs = TaipeiTimeUtils.parseTaipeiDataTimeMillis(candidateTime) ?: Long.MIN_VALUE
                if (latestUpdateTime.isEmpty() || parsedMs > latestUpdateEpochMs) {
                    latestUpdateEpochMs = parsedMs
                    latestUpdateTime = candidateTime
                }
            }
            for ((busId, candidate) in cached.buses) {
                val existing = mergedBuses[busId]
                mergedBuses[busId] = if (existing == null) {
                    candidate
                } else {
                    pickFresherBus(existing, candidate)
                }
            }
        }

        LiveBusBatch(
            updateTime = latestUpdateTime,
            buses = mergedBuses,
        )
    }

    override suspend fun fetchEstimates(): Map<Int, List<EstimateRecord>>? = coroutineScope {
        val outcomes = sources.map { named ->
            async {
                named.name to try {
                    val est = named.source.fetchEstimates()
                    if (est != null) {
                        FeedFetchOutcome.Updated(est)
                    } else {
                        FeedFetchOutcome.NotModified
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    logger.warn("Upstream '{}' GetEstimateTime poll failed: {}", named.name, e.message)
                    FeedFetchOutcome.Failed(e)
                }
            }
        }.awaitAll()

        val now = clock()
        var successCount = 0
        var updatedCount = 0
        var expiredAny = false
        var firstError: Exception? = null

        for ((name, outcome) in outcomes) {
            when (outcome) {
                is FeedFetchOutcome.Updated -> {
                    estimateCache[name] = CachedFeed(outcome.value, now)
                    successCount++
                    updatedCount++
                }
                FeedFetchOutcome.NotModified -> {
                    estimateCache.computeIfPresent(name) { _, existing ->
                        existing.copy(lastSuccessMs = now)
                    }
                    successCount++
                }
                is FeedFetchOutcome.Failed -> {
                    if (firstError == null) firstError = outcome.error
                    val existing = estimateCache[name]
                    if (existing != null && (now - existing.lastSuccessMs) > staleFeedExpiryMs) {
                        estimateCache.remove(name, existing)
                        expiredAny = true
                    }
                }
            }
        }

        if (successCount == 0) {
            throw firstError ?: IllegalStateException("All estimate upstream sources failed")
        }
        if (updatedCount == 0 && !expiredAny) {
            return@coroutineScope null
        }

        val merged = HashMap<Int, List<EstimateRecord>>(65_536)
        for (named in sources) {
            val cached = estimateCache[named.name]?.value ?: continue
            for ((stopId, list) in cached) {
                val existing = merged[stopId]
                if (existing == null) {
                    merged[stopId] = list
                } else {
                    val combined = ArrayList<EstimateRecord>(existing.size + list.size)
                    combined.addAll(existing)
                    combined.addAll(list)
                    merged[stopId] = combined
                }
            }
        }
        merged
    }

    companion object {
        const val DEFAULT_STALE_FEED_EXPIRY_MS = 300_000L

        internal fun pickFresherBus(existing: BusRecord, candidate: BusRecord): BusRecord {
            val timeDiffMs = candidate.data_time_epoch_ms - existing.data_time_epoch_ms
            val (winner, loser) = when {
                timeDiffMs > 60_000L -> candidate to existing
                timeDiffMs < -60_000L -> existing to candidate
                else -> {
                    val candidateResolved = candidate.main_route_id > 0
                    val existingResolved = existing.main_route_id > 0
                    when {
                        candidateResolved != existingResolved -> {
                            if (candidateResolved) candidate to existing else existing to candidate
                        }

                        timeDiffMs > 0L -> candidate to existing
                        else -> existing to candidate
                    }
                }
            }
            if (kotlin.math.abs(timeDiffMs) <= 120_000L && winner.main_route_id == loser.main_route_id) {
                val mergeStop = winner.stop_id == 0 && loser.stop_id > 0
                val mergeCarOnStop = winner.car_on_stop == 0 && loser.car_on_stop > 0 &&
                        (winner.stop_id == 0 || winner.stop_id == loser.stop_id)
                val mergeOccupancy = winner.occupancy_level == 0 && loser.occupancy_level > 0
                val mergePassengers =
                    winner.passenger_count_plus_one == 0 && loser.passenger_count_plus_one > 0
                if (mergeStop || mergeCarOnStop || mergeOccupancy || mergePassengers) {
                    return winner.copy(
                        stop_id = if (mergeStop) loser.stop_id else winner.stop_id,
                        car_on_stop = if (mergeCarOnStop) loser.car_on_stop else winner.car_on_stop,
                        occupancy_level = if (mergeOccupancy) loser.occupancy_level else winner.occupancy_level,
                        passenger_count_plus_one = if (mergePassengers) {
                            loser.passenger_count_plus_one
                        } else {
                            winner.passenger_count_plus_one
                        },
                    )
                }
            }
            return winner
        }
    }
}
