package com.example.taipeibus.data

import android.content.Context
import com.example.taipeibus.BuildConfig
import com.example.taipeibus.proto.v1.ClientMessage
import com.example.taipeibus.proto.v1.ServerMessage
import com.example.taipeibus.proto.v1.SubscribeFilter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

sealed interface LiveStreamEvent {
    data object Connected : LiveStreamEvent
    data class MessageReceived(val message: ServerMessage) : LiveStreamEvent
    data class Error(val message: String) : LiveStreamEvent
    data object Disconnected : LiveStreamEvent
}

/**
 * Manages the OkHttp WebSocket connection to `<BACKEND_BASE_URL>/v1/live` using binary Protobuf frames.
 * Connects strictly while [setActive] is true (app in foreground), with exponential backoff reconnect
 * (1s -> 2s -> 5s -> 15s) and automatic `SubscribeFilter` replay on reconnect.
 */
class LiveStreamClient(
    context: Context,
    private val baseUrl: String = BuildConfig.BACKEND_BASE_URL,
    private val apiKey: String = BuildConfig.BACKEND_API_KEY,
) {
    private val wsClient: OkHttpClient = NetworkClient.getClient(context)
        .newBuilder()
        .pingInterval(25, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _events = MutableSharedFlow<LiveStreamEvent>(
        replay = 0,
        extraBufferCapacity = 32,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: SharedFlow<LiveStreamEvent> = _events.asSharedFlow()

    private val lock = Any()
    private var isActive: Boolean = false
    private var activeWebSocket: WebSocket? = null
    private var isSocketOpen: Boolean = false
    private var reconnectJob: Job? = null
    private val reconnectAttempt = AtomicInteger(0)

    private var desiredFilter: SubscribeFilter? = null
    private var lastSentFilter: SubscribeFilter? = null

    fun setActive(active: Boolean) {
        synchronized(lock) {
            if (isActive == active) return
            isActive = active
            if (!active) {
                reconnectJob?.cancel()
                reconnectJob = null
                reconnectAttempt.set(0)
                isSocketOpen = false
                lastSentFilter = null
                activeWebSocket?.close(1000, "background")
                activeWebSocket = null
                return
            }
        }
        connectLockedIfNeeded()
    }

    fun updateFilter(filter: SubscribeFilter) {
        val wsToSend: WebSocket?
        synchronized(lock) {
            desiredFilter = filter
            if (!isActive || !isSocketOpen) {
                wsToSend = null
            } else if (lastSentFilter == filter) {
                wsToSend = null
            } else {
                lastSentFilter = filter
                wsToSend = activeWebSocket
            }
        }
        if (wsToSend != null) {
            val bytes = ClientMessage.ADAPTER.encode(ClientMessage(subscribe = filter))
            wsToSend.send(bytes.toByteString())
        }
    }

    fun requestForceRefresh() {
        val wsToSend: WebSocket?
        val shouldReconnect: Boolean
        synchronized(lock) {
            wsToSend = if (isActive && isSocketOpen) activeWebSocket else null
            shouldReconnect = isActive && activeWebSocket == null
        }
        if (wsToSend != null) {
            val bytes = ClientMessage.ADAPTER.encode(ClientMessage(force_refresh = true))
            wsToSend.send(bytes.toByteString())
        } else if (shouldReconnect) {
            connectLockedIfNeeded()
        }
    }

    fun close() {
        setActive(false)
        scope.cancel()
    }

    private fun connectLockedIfNeeded() {
        val request = buildWebSocketRequest()
        synchronized(lock) {
            if (!isActive || activeWebSocket != null) return
            reconnectJob?.cancel()
            reconnectJob = null
            isSocketOpen = false
            lastSentFilter = null
            activeWebSocket = wsClient.newWebSocket(request, socketListener)
        }
    }

    private fun scheduleReconnect() {
        synchronized(lock) {
            if (!isActive) return
            if (reconnectJob?.isActive == true) return
            val idx = reconnectAttempt.getAndIncrement().coerceAtMost(BACKOFF_MS.lastIndex)
            val delayMs = BACKOFF_MS[idx]
            reconnectJob = scope.launch {
                delay(delayMs)
                connectLockedIfNeeded()
            }
        }
    }

    private fun buildWebSocketRequest(): Request {
        val normalized = baseUrl.trimEnd('/')
        val wsUrl = when {
            normalized.startsWith("https://", ignoreCase = true) ->
                "wss://${normalized.substring(8)}/v1/live"
            normalized.startsWith("http://", ignoreCase = true) ->
                "ws://${normalized.substring(7)}/v1/live"
            normalized.startsWith("wss://", ignoreCase = true) ||
                normalized.startsWith("ws://", ignoreCase = true) ->
                "$normalized/v1/live"
            else -> "wss://$normalized/v1/live"
        }
        val builder = Request.Builder().url(wsUrl)
        if (apiKey.isNotBlank()) {
            builder.header("X-Api-Key", apiKey)
        }
        return builder.build()
    }

    private val socketListener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            val initialFilter: SubscribeFilter?
            synchronized(lock) {
                if (activeWebSocket !== webSocket || !isActive) {
                    webSocket.close(1000, "stale")
                    return
                }
                isSocketOpen = true
                reconnectAttempt.set(0)
                initialFilter = desiredFilter
                lastSentFilter = initialFilter
            }
            _events.tryEmit(LiveStreamEvent.Connected)
            if (initialFilter != null) {
                val bytes = ClientMessage.ADAPTER.encode(ClientMessage(subscribe = initialFilter))
                webSocket.send(bytes.toByteString())
            }
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            synchronized(lock) {
                if (activeWebSocket !== webSocket || !isActive) return
            }
            val decoded = runCatching {
                ServerMessage.ADAPTER.decode(bytes.toByteArray())
            }.getOrNull() ?: return
            _events.tryEmit(LiveStreamEvent.MessageReceived(decoded))
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            val shouldRetry = synchronized(lock) {
                if (activeWebSocket === webSocket) {
                    activeWebSocket = null
                    isSocketOpen = false
                    lastSentFilter = null
                    isActive
                } else {
                    false
                }
            }
            _events.tryEmit(LiveStreamEvent.Disconnected)
            if (shouldRetry) {
                scheduleReconnect()
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            val shouldRetry = synchronized(lock) {
                if (activeWebSocket === webSocket) {
                    activeWebSocket = null
                    isSocketOpen = false
                    lastSentFilter = null
                    isActive
                } else {
                    false
                }
            }
            _events.tryEmit(
                LiveStreamEvent.Error(t.localizedMessage ?: "WebSocket connection failed"),
            )
            if (shouldRetry) {
                scheduleReconnect()
            }
        }
    }

    companion object {
        private val BACKOFF_MS = longArrayOf(1_000L, 2_000L, 5_000L, 15_000L)
    }
}
