package com.example.taipeibus.backend.state

import com.example.taipeibus.backend.upstream.BusUpstreamSource
import com.example.taipeibus.backend.upstream.YouBikeUpstreamSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.slf4j.LoggerFactory
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class PollerConfig(
    val busPollIntervalMs: Long = DEFAULT_BUS_POLL_MS,
    val idleBusPollIntervalMs: Long = DEFAULT_IDLE_BUS_POLL_MS,
    val continuousBusPolling: Boolean = false,
    val etaPollIntervalMs: Long = DEFAULT_ETA_POLL_MS,
    val youBikePollIntervalMs: Long = DEFAULT_YOUBIKE_POLL_MS,
    val idleGraceMs: Long = DEFAULT_IDLE_GRACE_MS,
) {
    companion object {
        const val DEFAULT_BUS_POLL_MS = 5_000L
        const val DEFAULT_IDLE_BUS_POLL_MS = 15_000L
        const val DEFAULT_ETA_POLL_MS = 10_000L
        const val DEFAULT_YOUBIKE_POLL_MS = 15_000L
        const val DEFAULT_IDLE_GRACE_MS = 60_000L

        const val MIN_SAFE_BUS_POLL_MS = 5_000L
        const val MIN_SAFE_ETA_POLL_MS = 10_000L
        const val MIN_SAFE_YOUBIKE_POLL_MS = 15_000L
    }
}

data class PollerHealthStats(
    val activeSubscribers: Int,
    val etaWatchers: Int,
    val youBikeWatchers: Int,
    val isBusPolling: Boolean,
    val isEtaPolling: Boolean,
    val isYouBikePolling: Boolean,
    val revision: Long,
    val liveBusCount: Int,
    val youBikeCount: Int,
    val lastBusPollMs: Long,
    val lastEtaPollMs: Long,
    val lastYouBikePollMs: Long,
    val staticGeneratedAtMs: Long,
    val arrivalHistoryCount: Long = 0L,
    val sqliteReady: Boolean = false,
    val sqliteError: String? = null,
)

class DemandDrivenPoller(
    private val scope: CoroutineScope,
    private val busUpstream: BusUpstreamSource,
    private val youBikeUpstream: YouBikeUpstreamSource,
    private val staticStore: StaticDataStore,
    private val liveStore: LiveStateStore,
    private val config: PollerConfig = PollerConfig(),
    private val clock: () -> Long = System::currentTimeMillis,
    private val arrivalTracker: BusArrivalTracker? = null,
    private val arrivalHistoryCountProvider: () -> Long = { 0L },
    private val sqliteReady: Boolean = false,
    private val sqliteError: String? = null,
) {
    private val logger = LoggerFactory.getLogger(DemandDrivenPoller::class.java)

    private val activeSessions = AtomicInteger(0)
    private val etaWatchers = AtomicInteger(0)
    private val youBikeWatchers = AtomicInteger(0)
    private val lastActivityEpochMs = AtomicLong(0L)
    private val lastEtaActivityEpochMs = AtomicLong(0L)
    private val lastYouBikeActivityEpochMs = AtomicLong(0L)

    // Tracks last successful check (including HTTP 304 Not Modified) to prevent redundant fetches.
    private val lastBusCheckEpochMs = AtomicLong(0L)
    private val lastEtaCheckEpochMs = AtomicLong(0L)
    private val lastYouBikeCheckEpochMs = AtomicLong(0L)

    private val loopMutex = Mutex()
    private var busLoopJob: Job? = null
    private var etaLoopJob: Job? = null
    private var youBikeLoopJob: Job? = null

    private val busFlightMutex = Mutex()
    private var inFlightBusFetch: Deferred<Unit>? = null

    private val etaFlightMutex = Mutex()
    private var inFlightEtaFetch: Deferred<Unit>? = null

    private val youBikeFlightMutex = Mutex()
    private var inFlightYouBikeFetch: Deferred<Unit>? = null

    private val busWakeSignal = Channel<Unit>(Channel.CONFLATED)

    inner class SessionLease {
        private val closed = AtomicBoolean(false)
        private val watchingEta = AtomicBoolean(false)
        private val watchingYouBike = AtomicBoolean(false)

        fun updateInterest(needsEta: Boolean, needsYouBike: Boolean) {
            if (closed.get()) return
            touchActivity()

            if (watchingEta.compareAndSet(!needsEta, needsEta)) {
                if (needsEta) {
                    etaWatchers.incrementAndGet()
                    lastEtaActivityEpochMs.set(clock())
                    scope.launch { ensureEtaLoopStarted() }
                } else {
                    etaWatchers.decrementAndGet()
                    lastEtaActivityEpochMs.set(clock())
                }
            } else if (needsEta) {
                lastEtaActivityEpochMs.set(clock())
            }

            if (watchingYouBike.compareAndSet(!needsYouBike, needsYouBike)) {
                if (needsYouBike) {
                    youBikeWatchers.incrementAndGet()
                    lastYouBikeActivityEpochMs.set(clock())
                    scope.launch { ensureYouBikeLoopStarted() }
                } else {
                    youBikeWatchers.decrementAndGet()
                    lastYouBikeActivityEpochMs.set(clock())
                }
            } else if (needsYouBike) {
                lastYouBikeActivityEpochMs.set(clock())
            }
        }

        fun close() {
            if (!closed.compareAndSet(false, true)) return
            val now = clock()
            lastActivityEpochMs.set(now)
            if (watchingEta.getAndSet(false)) {
                etaWatchers.decrementAndGet()
                lastEtaActivityEpochMs.set(now)
            }
            if (watchingYouBike.getAndSet(false)) {
                youBikeWatchers.decrementAndGet()
                lastYouBikeActivityEpochMs.set(now)
            }
            val remaining = activeSessions.decrementAndGet()
            logger.info("Subscriber disconnected (active={})", remaining)
        }
    }

    fun acquireSession(): SessionLease {
        val lease = SessionLease()
        val count = activeSessions.incrementAndGet()
        lastActivityEpochMs.set(clock())
        logger.info("Subscriber connected (active={})", count)
        if (count == 1) {
            busWakeSignal.trySend(Unit)
        }
        scope.launch { ensureBusLoopStarted() }
        return lease
    }

    fun touchActivity() {
        lastActivityEpochMs.set(clock())
    }

    /**
     * Triggers a single-flight bus poll if data is missing or older than [maxAgeMs].
     */
    suspend fun ensureBusesFresh(maxAgeMs: Long = config.busPollIntervalMs) {
        touchActivity()
        ensureBusLoopStarted()
        val lastCheck = lastBusCheckEpochMs.get()
        if (lastCheck > 0L && (clock() - lastCheck) < maxAgeMs) {
            return
        }
        runSingleFlightBusFetch()
    }

    suspend fun ensureEtasFresh(maxAgeMs: Long = config.etaPollIntervalMs) {
        lastEtaActivityEpochMs.set(clock())
        val lastCheck = lastEtaCheckEpochMs.get()
        if (lastCheck > 0L && (clock() - lastCheck) < maxAgeMs) {
            return
        }
        runSingleFlightEtaFetch()
    }

    suspend fun ensureYouBikeFresh(maxAgeMs: Long = config.youBikePollIntervalMs) {
        lastYouBikeActivityEpochMs.set(clock())
        val lastCheck = lastYouBikeCheckEpochMs.get()
        if (lastCheck > 0L && (clock() - lastCheck) < maxAgeMs) {
            return
        }
        runSingleFlightYouBikeFetch()
    }

    suspend fun forceRefreshAll(includeEta: Boolean, includeYouBike: Boolean) {
        touchActivity()
        runSingleFlightBusFetch()
        if (includeEta) runSingleFlightEtaFetch()
        if (includeYouBike) runSingleFlightYouBikeFetch()
    }

    fun healthStats(): PollerHealthStats {
        val snap = liveStore.current
        return PollerHealthStats(
            activeSubscribers = activeSessions.get(),
            etaWatchers = etaWatchers.get(),
            youBikeWatchers = youBikeWatchers.get(),
            isBusPolling = busLoopJob?.isActive == true,
            isEtaPolling = etaLoopJob?.isActive == true,
            isYouBikePolling = youBikeLoopJob?.isActive == true,
            revision = snap.revision,
            liveBusCount = snap.buses.size,
            youBikeCount = snap.youBikeStations.size,
            lastBusPollMs = snap.lastBusPollMs,
            lastEtaPollMs = snap.lastEtaPollMs,
            lastYouBikePollMs = snap.lastYouBikePollMs,
            staticGeneratedAtMs = staticStore.lastGeneratedAtMs(),
            arrivalHistoryCount = arrivalHistoryCountProvider(),
            sqliteReady = sqliteReady,
            sqliteError = sqliteError,
        )
    }

    fun startContinuousBusPollingIfEnabled() {
        if (!config.continuousBusPolling) return
        scope.launch { ensureBusLoopStarted() }
    }

    private suspend fun ensureBusLoopStarted() {
        loopMutex.withLock {
            if (busLoopJob?.isActive == true) return
            logger.info(
                "Starting bus poller (activeInterval={}ms, idleInterval={}ms, continuous={}, idleGrace={}ms)",
                config.busPollIntervalMs,
                config.idleBusPollIntervalMs,
                config.continuousBusPolling,
                config.idleGraceMs,
            )
            busLoopJob = scope.launch {
                try {
                    while (isActive && (config.continuousBusPolling || isBusDemandActive())) {
                        val intervalMs = if (isBusDemandActive()) {
                            config.busPollIntervalMs
                        } else {
                            config.idleBusPollIntervalMs
                        }
                        val now = clock()
                        val lastCheck = lastBusCheckEpochMs.get()
                        val elapsed = now - lastCheck
                        val sleepMs = if (lastCheck == 0L || elapsed >= intervalMs) {
                            runSingleFlightBusFetch()
                            intervalMs.coerceAtLeast(MIN_LOOP_SLEEP_MS)
                        } else {
                            (intervalMs - elapsed).coerceAtLeast(MIN_LOOP_SLEEP_MS)
                        }
                        withTimeoutOrNull(sleepMs) { busWakeSignal.receive() }
                    }
                } finally {
                    logger.info("Bus poller stopped (idle)")
                }
            }
        }
    }

    private suspend fun ensureEtaLoopStarted() {
        loopMutex.withLock {
            if (etaLoopJob?.isActive == true) return
            logger.info("Starting on-demand ETA poller (interval={}ms)", config.etaPollIntervalMs)
            etaLoopJob = scope.launch {
                try {
                    while (isActive && isEtaDemandActive()) {
                        val now = clock()
                        val lastCheck = lastEtaCheckEpochMs.get()
                        val elapsed = now - lastCheck
                        if (lastCheck == 0L || elapsed >= config.etaPollIntervalMs) {
                            runSingleFlightEtaFetch()
                            delay(config.etaPollIntervalMs.coerceAtLeast(MIN_LOOP_SLEEP_MS))
                        } else {
                            val remaining = (config.etaPollIntervalMs - elapsed).coerceAtLeast(MIN_LOOP_SLEEP_MS)
                            delay(remaining)
                        }
                    }
                } finally {
                    logger.info("ETA poller stopped (idle)")
                }
            }
        }
    }

    private suspend fun ensureYouBikeLoopStarted() {
        loopMutex.withLock {
            if (youBikeLoopJob?.isActive == true) return
            logger.info("Starting on-demand YouBike poller (interval={}ms)", config.youBikePollIntervalMs)
            youBikeLoopJob = scope.launch {
                try {
                    while (isActive && isYouBikeDemandActive()) {
                        val now = clock()
                        val lastCheck = lastYouBikeCheckEpochMs.get()
                        val elapsed = now - lastCheck
                        if (lastCheck == 0L || elapsed >= config.youBikePollIntervalMs) {
                            runSingleFlightYouBikeFetch()
                            delay(config.youBikePollIntervalMs.coerceAtLeast(MIN_LOOP_SLEEP_MS))
                        } else {
                            val remaining = (config.youBikePollIntervalMs - elapsed).coerceAtLeast(MIN_LOOP_SLEEP_MS)
                            delay(remaining)
                        }
                    }
                } finally {
                    logger.info("YouBike poller stopped (idle)")
                }
            }
        }
    }

    private fun isBusDemandActive(): Boolean {
        return activeSessions.get() > 0 || (clock() - lastActivityEpochMs.get()) < config.idleGraceMs
    }

    private fun isEtaDemandActive(): Boolean {
        return etaWatchers.get() > 0 || (clock() - lastEtaActivityEpochMs.get()) < config.idleGraceMs
    }

    private fun isYouBikeDemandActive(): Boolean {
        return youBikeWatchers.get() > 0 || (clock() - lastYouBikeActivityEpochMs.get()) < config.idleGraceMs
    }

    private suspend fun runSingleFlightBusFetch() {
        val deferred = busFlightMutex.withLock {
            val existing = inFlightBusFetch
            if (existing != null && existing.isActive) {
                existing
            } else {
                scope.async<Unit> {
                    try {
                        val catalog = staticStore.getRouteCatalog()
                        val batch = busUpstream.fetchLiveBuses(catalog)
                        if (batch != null) {
                            liveStore.updateBuses(batch.updateTime, batch.buses)
                            val tracker = arrivalTracker
                            if (tracker != null) {
                                val lookup = staticStore.currentStopLookupSnapshot()
                                    ?: staticStore.getStopLookupSnapshot()
                                withContext(Dispatchers.IO) {
                                    runCatching {
                                        tracker.onBusBatch(
                                            buses = batch.buses,
                                            routeCatalog = lookup.routeCatalog,
                                            stopsById = lookup.stopsById,
                                            stopsByRouteDir = lookup.stopsByRouteAndDirection,
                                        )
                                        tracker.pruneExpiredIfDue()
                                    }.onFailure { err ->
                                        logger.warn("Arrival tracking failed: {}", err.message)
                                    }
                                }
                            }
                        }
                        lastBusCheckEpochMs.set(clock())
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        logger.warn("Upstream GetBusData poll failed: {}", e.message)
                    }
                }.also { created ->
                    inFlightBusFetch = created
                    created.invokeOnCompletion {
                        scope.launch {
                            busFlightMutex.withLock {
                                if (inFlightBusFetch === created) inFlightBusFetch = null
                            }
                        }
                    }
                }
            }
        }
        deferred.await()
    }

    private suspend fun runSingleFlightEtaFetch() {
        val deferred = etaFlightMutex.withLock {
            val existing = inFlightEtaFetch
            if (existing != null && existing.isActive) {
                existing
            } else {
                scope.async<Unit> {
                    try {
                        val estimates = busUpstream.fetchEstimates()
                        if (estimates != null) {
                            liveStore.updateEstimates(estimates)
                        }
                        lastEtaCheckEpochMs.set(clock())
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        logger.warn("Upstream GetEstimateTime poll failed: {}", e.message)
                    }
                }.also { created ->
                    inFlightEtaFetch = created
                    created.invokeOnCompletion {
                        scope.launch {
                            etaFlightMutex.withLock {
                                if (inFlightEtaFetch === created) inFlightEtaFetch = null
                            }
                        }
                    }
                }
            }
        }
        deferred.await()
    }

    private suspend fun runSingleFlightYouBikeFetch() {
        val deferred = youBikeFlightMutex.withLock {
            val existing = inFlightYouBikeFetch
            if (existing != null && existing.isActive) {
                existing
            } else {
                scope.async<Unit> {
                    try {
                        val stations = youBikeUpstream.fetchStations()
                        if (stations != null) {
                            liveStore.updateYouBike(stations)
                        }
                        lastYouBikeCheckEpochMs.set(clock())
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        logger.warn("Upstream YouBike poll failed: {}", e.message)
                    }
                }.also { created ->
                    inFlightYouBikeFetch = created
                    created.invokeOnCompletion {
                        scope.launch {
                            youBikeFlightMutex.withLock {
                                if (inFlightYouBikeFetch === created) inFlightYouBikeFetch = null
                            }
                        }
                    }
                }
            }
        }
        deferred.await()
    }

    companion object {
        private const val MIN_LOOP_SLEEP_MS = 50L
    }
}
