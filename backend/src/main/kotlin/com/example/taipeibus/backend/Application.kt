package com.example.taipeibus.backend

import com.example.taipeibus.backend.routes.healthRoute
import com.example.taipeibus.backend.routes.historyRoutes
import com.example.taipeibus.backend.routes.liveWsRoute
import com.example.taipeibus.backend.routes.staticRoutes
import com.example.taipeibus.backend.state.BusArrivalTracker
import com.example.taipeibus.backend.state.DemandDrivenPoller
import com.example.taipeibus.backend.state.LiveStateStore
import com.example.taipeibus.backend.state.PollerConfig
import com.example.taipeibus.backend.state.StaticDataStore
import com.example.taipeibus.backend.storage.BackendSqliteStore
import com.example.taipeibus.backend.upstream.BusUpstreamClient
import com.example.taipeibus.backend.upstream.BusUpstreamSource
import com.example.taipeibus.backend.upstream.CompositeBusUpstreamSource
import com.example.taipeibus.backend.upstream.NamedBusSource
import com.example.taipeibus.backend.upstream.OsmRoadRouteGenerator
import com.example.taipeibus.backend.upstream.RoutePathGenerator
import com.example.taipeibus.backend.upstream.YouBikeUpstreamClient
import com.example.taipeibus.backend.upstream.YouBikeUpstreamSource
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.compression.Compression
import io.ktor.server.plugins.compression.gzip
import io.ktor.server.plugins.compression.minimumSize
import io.ktor.server.plugins.ratelimit.RateLimit
import io.ktor.server.plugins.ratelimit.RateLimitName
import io.ktor.server.plugins.ratelimit.rateLimit
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respondText
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import org.slf4j.LoggerFactory
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds

private val appLogger = LoggerFactory.getLogger("TaipeiBusBackend")

data class BackendConfig(
    val port: Int = System.getenv("PORT")?.toIntOrNull() ?: 8080,
    val host: String = System.getenv("HOST") ?: "0.0.0.0",
    val busPollIntervalMs: Long = (System.getenv("BUS_POLL_MS")?.toLongOrNull() ?: PollerConfig.DEFAULT_BUS_POLL_MS)
        .coerceAtLeast(PollerConfig.MIN_SAFE_BUS_POLL_MS),
    val idleBusPollIntervalMs: Long = (System.getenv("IDLE_BUS_POLL_MS")?.toLongOrNull()
        ?: PollerConfig.DEFAULT_IDLE_BUS_POLL_MS)
        .coerceAtLeast(PollerConfig.MIN_SAFE_BUS_POLL_MS),
    val continuousBusPolling: Boolean = System.getenv("CONTINUOUS_BUS_POLLING")
        ?.lowercase() != "false",
    val arrivalRetentionDays: Int = (System.getenv("ARRIVAL_RETENTION_DAYS")?.toIntOrNull()
        ?: BusArrivalTracker.DEFAULT_RETENTION_DAYS).coerceIn(1, 365),
    val dataDir: String? = System.getenv("DATA_DIR")?.takeIf { it.isNotBlank() },
    val etaPollIntervalMs: Long = (System.getenv("ETA_POLL_MS")?.toLongOrNull() ?: PollerConfig.DEFAULT_ETA_POLL_MS)
        .coerceAtLeast(PollerConfig.MIN_SAFE_ETA_POLL_MS),
    val youBikePollIntervalMs: Long = (System.getenv("YOUBIKE_POLL_MS")?.toLongOrNull() ?: PollerConfig.DEFAULT_YOUBIKE_POLL_MS)
        .coerceAtLeast(PollerConfig.MIN_SAFE_YOUBIKE_POLL_MS),
    val idleGraceMs: Long = System.getenv("IDLE_GRACE_MS")?.toLongOrNull() ?: PollerConfig.DEFAULT_IDLE_GRACE_MS,
    val staticTtlMs: Long = System.getenv("STATIC_TTL_MS")?.toLongOrNull() ?: StaticDataStore.DEFAULT_TTL_MS,
    val apiKey: String? = System.getenv("API_KEY")?.takeIf { it.isNotBlank() },
    val rateLimitPerMinute: Int = System.getenv("RATE_LIMIT_PER_MIN")?.toIntOrNull() ?: 240,
    val taipeiBusBaseUrl: String = System.getenv("TAIPEI_BUS_BASE_URL")?.takeIf { it.isNotBlank() }
        ?: BusUpstreamClient.TAIPEI_BASE_URL,
    val newTaipeiBusBaseUrl: String = System.getenv("NEW_TAIPEI_BUS_BASE_URL")?.takeIf { it.isNotBlank() }
        ?: BusUpstreamClient.NEW_TAIPEI_BASE_URL,
    val valhallaUrl: String = System.getenv("VALHALLA_URL")?.takeIf { it.isNotBlank() }
        ?: OsmRoadRouteGenerator.DEFAULT_VALHALLA_URL,
    val osrmBaseUrl: String = System.getenv("OSRM_BASE_URL")?.takeIf { it.isNotBlank() }
        ?: OsmRoadRouteGenerator.DEFAULT_OSRM_BASE_URL,
)

fun main() {
    val config = BackendConfig()
    appLogger.info(
        "Starting TaipeiBus backend on {}:{} (bus={}ms, idleBus={}ms, continuous={}, retention={}d, dataDir={}, eta={}ms, youbike={}ms, idleGrace={}ms)",
        config.host,
        config.port,
        config.busPollIntervalMs,
        config.idleBusPollIntervalMs,
        config.continuousBusPolling,
        config.arrivalRetentionDays,
        config.dataDir ?: "(none)",
        config.etaPollIntervalMs,
        config.youBikePollIntervalMs,
        config.idleGraceMs,
    )

    val httpClient = OkHttpClient.Builder()
        .dispatcher(Dispatcher().apply { maxRequestsPerHost = 12 })
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    val busUpstream = CompositeBusUpstreamSource(
        sources = listOf(
            NamedBusSource("taipei", BusUpstreamClient(httpClient, config.taipeiBusBaseUrl)),
            NamedBusSource("newtaipei", BusUpstreamClient(httpClient, config.newTaipeiBusBaseUrl)),
        ),
    )

    val effectiveDataDir = config.dataDir ?: "./data"
    val dataDirFile = File(effectiveDataDir)
    val dbFile = File(dataDirFile, BackendSqliteStore.DEFAULT_DB_FILE_NAME)
    var sqliteInitError: String? = null
    val sqliteStore = runCatching { BackendSqliteStore(dbFile.absolutePath) }
        .onFailure { err ->
            sqliteInitError = err.message ?: err::class.simpleName ?: "Unknown SQLite error"
            appLogger.error(
                "Failed to open SQLite store at {} (dirExists={}, dirCanWrite={}): {}",
                dbFile.absolutePath,
                dataDirFile.exists(),
                dataDirFile.canWrite(),
                sqliteInitError,
                err,
            )
        }
        .getOrNull()
    val routePathGenerator = OsmRoadRouteGenerator(
        httpClient = httpClient,
        sqliteStore = sqliteStore,
        valhallaUrl = config.valhallaUrl,
        osrmBaseUrl = config.osrmBaseUrl,
    )

    val server = embeddedServer(
        factory = CIO,
        port = config.port,
        host = config.host,
    ) {
        taipeiBusBackendModule(
            busUpstream = busUpstream,
            youBikeUpstream = YouBikeUpstreamClient(httpClient),
            config = config,
            sqliteStore = sqliteStore,
            sqliteInitError = sqliteInitError,
            routePathGenerator = routePathGenerator,
            closeSqliteOnStop = true,
        )
    }

    Runtime.getRuntime().addShutdownHook(
        Thread {
            appLogger.info("Shutting down TaipeiBus backend gracefully...")
            server.stop(gracePeriodMillis = 2_000L, timeoutMillis = 5_000L)
            httpClient.dispatcher.executorService.shutdown()
            httpClient.connectionPool.evictAll()
        },
    )

    server.start(wait = true)
}

fun Application.taipeiBusBackendModule(
    busUpstream: BusUpstreamSource,
    youBikeUpstream: YouBikeUpstreamSource,
    config: BackendConfig = BackendConfig(),
    clock: () -> Long = System::currentTimeMillis,
    sqliteStore: BackendSqliteStore? = null,
    sqliteInitError: String? = null,
    routePathGenerator: RoutePathGenerator? = null,
    closeSqliteOnStop: Boolean = false,
) {
    val backendScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val staticStore = StaticDataStore(
        upstream = busUpstream,
        ttlMillis = config.staticTtlMs,
        clock = clock,
        routePathGenerator = routePathGenerator,
        backgroundScope = if (routePathGenerator != null) backendScope else null,
    )
    val liveStore = LiveStateStore(clock = clock)
    val arrivalTracker = sqliteStore?.let {
        BusArrivalTracker(
            sqliteStore = it,
            retentionDays = config.arrivalRetentionDays,
            clock = clock,
        )
    }
    val poller = DemandDrivenPoller(
        scope = backendScope,
        busUpstream = busUpstream,
        youBikeUpstream = youBikeUpstream,
        staticStore = staticStore,
        liveStore = liveStore,
        config = PollerConfig(
            busPollIntervalMs = config.busPollIntervalMs,
            idleBusPollIntervalMs = config.idleBusPollIntervalMs,
            continuousBusPolling = config.continuousBusPolling,
            etaPollIntervalMs = config.etaPollIntervalMs,
            youBikePollIntervalMs = config.youBikePollIntervalMs,
            idleGraceMs = config.idleGraceMs,
        ),
        clock = clock,
        arrivalTracker = arrivalTracker,
        arrivalHistoryCountProvider = {
            sqliteStore?.let { runCatching { it.totalArrivalRowCount() }.getOrDefault(0L) } ?: 0L
        },
        sqliteReady = sqliteStore != null,
        sqliteError = sqliteInitError,
    )

    poller.startContinuousBusPollingIfEnabled()

    monitor.subscribe(ApplicationStopped) {
        backendScope.cancel()
        if (closeSqliteOnStop) {
            sqliteStore?.close()
        }
    }

    install(CallLogging)
    install(Compression) {
        gzip {
            priority = 1.0
            minimumSize(512)
        }
    }
    install(WebSockets) {
        pingPeriod = 25.seconds
        timeout = 60.seconds
        maxFrameSize = 2L * 1024L * 1024L
        masking = false
    }
    install(RateLimit) {
        register(RateLimitName("api")) {
            rateLimiter(limit = config.rateLimitPerMinute, refillPeriod = 60.seconds)
        }
    }
    install(StatusPages) {
        exception<Throwable> { call, cause ->
            appLogger.error("Unhandled request error: {}", cause.message, cause)
            call.respondText(
                text = "Internal server error",
                status = HttpStatusCode.InternalServerError,
            )
        }
    }

    routing {
        healthRoute(poller)
        rateLimit(RateLimitName("api")) {
            staticRoutes(
                staticStore = staticStore,
                liveStore = liveStore,
                poller = poller,
                apiKey = config.apiKey,
            )
            historyRoutes(
                sqliteStore = sqliteStore,
                retentionDays = config.arrivalRetentionDays,
                apiKey = config.apiKey,
                clock = clock,
            )
            liveWsRoute(
                poller = poller,
                liveStore = liveStore,
                apiKey = config.apiKey,
            )
        }
    }
}
