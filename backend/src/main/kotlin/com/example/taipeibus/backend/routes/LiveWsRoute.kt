package com.example.taipeibus.backend.routes

import com.example.taipeibus.backend.state.DemandDrivenPoller
import com.example.taipeibus.backend.state.LiveStateStore
import com.example.taipeibus.backend.ws.LiveStreamSession
import com.example.taipeibus.proto.v1.ClientMessage
import com.example.taipeibus.proto.v1.ServerMessage
import io.ktor.server.routing.Route
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readBytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.slf4j.LoggerFactory

private val wsLogger = LoggerFactory.getLogger("LiveWsRoute")

fun Route.liveWsRoute(
    poller: DemandDrivenPoller,
    liveStore: LiveStateStore,
    apiKey: String? = null,
) {
    webSocket("/v1/live") {
        if (!apiKey.isNullOrBlank()) {
            val provided = call.request.headers["X-Api-Key"] ?: call.request.queryParameters["apiKey"]
            if (provided != apiKey) {
                close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Unauthorized"))
                return@webSocket
            }
        }

        val lease = poller.acquireSession()
        val session = LiveStreamSession()
        val sessionMutex = Mutex()

        val pushJob = launch {
            liveStore.snapshotFlow.collect { snapshot ->
                sessionMutex.withLock {
                    val message = session.computeNextMessage(snapshot)
                    if (message != null) {
                        send(Frame.Binary(fin = true, data = ServerMessage.ADAPTER.encode(message)))
                    }
                }
            }
        }

        try {
            for (frame in incoming) {
                if (frame !is Frame.Binary) continue
                val clientMsg = try {
                    ClientMessage.ADAPTER.decode(frame.readBytes())
                } catch (e: Exception) {
                    wsLogger.debug("Ignored malformed ClientMessage frame: {}", e.message)
                    continue
                }

                val subscribe = clientMsg.subscribe
                if (subscribe != null) {
                    val needsEta = subscribe.watch_stop_ids.isNotEmpty()
                    val needsYouBike = subscribe.enable_youbike
                    lease.updateInterest(
                        needsEta = needsEta,
                        needsYouBike = needsYouBike,
                    )

                    // Ensure we have initial bus data before sending the very first snapshot
                    val shouldWakeBuses = subscribe.enable_buses ||
                        subscribe.pinned_route_ids.isNotEmpty() ||
                        subscribe.pinned_bus_ids.isNotEmpty()
                    if (shouldWakeBuses && liveStore.current.lastBusPollMs == 0L) {
                        poller.ensureBusesFresh()
                    }

                    // Update filter and enqueue initial snapshot/delta atomically under sessionMutex
                    // so pushJob cannot overtake and emit a delta before the initial snapshot.
                    sessionMutex.withLock {
                        session.updateFilter(subscribe)
                        val immediateMsg = session.computeNextMessage(liveStore.current)
                        if (immediateMsg != null) {
                            send(Frame.Binary(fin = true, data = ServerMessage.ADAPTER.encode(immediateMsg)))
                        }
                    }

                    if (needsEta && liveStore.current.lastEtaPollMs == 0L) {
                        launch { poller.ensureEtasFresh() }
                    }
                    if (needsYouBike && liveStore.current.lastYouBikePollMs == 0L) {
                        launch { poller.ensureYouBikeFresh() }
                    }
                } else if (clientMsg.force_refresh == true) {
                    val filter = sessionMutex.withLock { session.currentFilter() }
                    poller.forceRefreshAll(
                        includeEta = filter?.watch_stop_ids?.isNotEmpty() == true,
                        includeYouBike = filter?.enable_youbike == true,
                    )
                    sessionMutex.withLock {
                        val forcedMsg = session.computeNextMessage(liveStore.current)
                        if (forcedMsg != null) {
                            send(Frame.Binary(fin = true, data = ServerMessage.ADAPTER.encode(forcedMsg)))
                        }
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            wsLogger.debug("WebSocket session ended with error: {}", e.message)
        } finally {
            pushJob.cancel()
            lease.close()
        }
    }
}
