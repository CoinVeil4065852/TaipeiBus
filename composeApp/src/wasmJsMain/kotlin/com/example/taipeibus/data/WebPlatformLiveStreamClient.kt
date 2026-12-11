package com.example.taipeibus.data

import com.example.taipeibus.platform.JsWebSocketHandle
import com.example.taipeibus.platform.LiveStreamEvent
import com.example.taipeibus.platform.PlatformLiveStreamClient
import com.example.taipeibus.platform.WebIoBridge
import com.example.taipeibus.platform.toByteArray
import com.example.taipeibus.platform.toUint8Array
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

class WebPlatformLiveStreamClient(
    private val baseUrl: String,
) : PlatformLiveStreamClient {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _events = MutableSharedFlow<LiveStreamEvent>(
        replay = 0,
        extraBufferCapacity = 32,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val events: SharedFlow<LiveStreamEvent> = _events.asSharedFlow()

    private var isActive: Boolean = false
    private var activeSocket: JsWebSocketHandle? = null
    private var isSocketOpen: Boolean = false
    private var reconnectJob: Job? = null
    private var reconnectAttempt: Int = 0
    private var desiredFilter: SubscribeFilter? = null
    private var lastSentFilter: SubscribeFilter? = null

    override fun setActive(active: Boolean) {
        if (isActive == active) return
        isActive = active
        if (!active) {
            reconnectJob?.cancel()
            reconnectJob = null
            reconnectAttempt = 0
            isSocketOpen = false
            lastSentFilter = null
            activeSocket?.close(1000, "background")
            activeSocket = null
            return
        }
        connectIfNeeded()
    }

    override fun updateFilter(filter: SubscribeFilter) {
        desiredFilter = filter
        val socket = activeSocket
        if (!isActive || !isSocketOpen || socket == null) return
        if (lastSentFilter == filter) return
        lastSentFilter = filter
        val bytes = ClientMessage.ADAPTER.encode(ClientMessage(subscribe = filter))
        socket.sendBytes(bytes.toUint8Array())
    }

    override fun requestForceRefresh() {
        val socket = activeSocket
        if (isActive && isSocketOpen && socket != null) {
            val bytes = ClientMessage.ADAPTER.encode(ClientMessage(force_refresh = true))
            socket.sendBytes(bytes.toUint8Array())
        } else if (isActive && socket == null) {
            connectIfNeeded()
        }
    }

    override fun close() {
        setActive(false)
        scope.cancel()
    }

    private fun connectIfNeeded() {
        if (!isActive || activeSocket != null) return
        reconnectJob?.cancel()
        reconnectJob = null
        isSocketOpen = false
        lastSentFilter = null

        val wsUrl = WebIoBridge.resolveWebSocketUrl(baseUrl)
        var handle: JsWebSocketHandle? = null
        handle = WebIoBridge.createBinaryWebSocket(
            url = wsUrl,
            onOpen = {
                if (activeSocket !== handle || !isActive) {
                    handle?.close(1000, "stale")
                } else {
                    isSocketOpen = true
                    reconnectAttempt = 0
                    val initialFilter = desiredFilter
                    lastSentFilter = initialFilter
                    _events.tryEmit(LiveStreamEvent.Connected)
                    if (initialFilter != null) {
                        val bytes = ClientMessage.ADAPTER.encode(ClientMessage(subscribe = initialFilter))
                        handle?.sendBytes(bytes.toUint8Array())
                    }
                }
            },
            onMessageBytes = { uint8 ->
                if (activeSocket === handle && isActive) {
                    val decoded = runCatching {
                        ServerMessage.ADAPTER.decode(uint8.toByteArray())
                    }.getOrNull()
                    if (decoded != null) {
                        _events.tryEmit(LiveStreamEvent.MessageReceived(decoded))
                    }
                }
            },
            onClosed = {
                val shouldRetry = if (activeSocket === handle) {
                    activeSocket = null
                    isSocketOpen = false
                    lastSentFilter = null
                    isActive
                } else {
                    false
                }
                _events.tryEmit(LiveStreamEvent.Disconnected)
                if (shouldRetry) {
                    scheduleReconnect()
                }
            },
            onError = { message ->
                val shouldRetry = if (activeSocket === handle) {
                    activeSocket = null
                    isSocketOpen = false
                    lastSentFilter = null
                    isActive
                } else {
                    false
                }
                _events.tryEmit(
                    LiveStreamEvent.Error(message.ifBlank { "WebSocket connection failed" }),
                )
                if (shouldRetry) {
                    scheduleReconnect()
                }
            },
        )
        activeSocket = handle
    }

    private fun scheduleReconnect() {
        if (!isActive) return
        if (reconnectJob?.isActive == true) return
        val idx = reconnectAttempt.coerceAtMost(BACKOFF_MS.lastIndex)
        reconnectAttempt++
        val delayMs = BACKOFF_MS[idx]
        reconnectJob = scope.launch {
            delay(delayMs)
            connectIfNeeded()
        }
    }

    companion object {
        private val BACKOFF_MS = longArrayOf(1_000L, 2_000L, 5_000L, 15_000L)
    }
}
