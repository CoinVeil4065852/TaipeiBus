@file:OptIn(ExperimentalWasmJsInterop::class)

package com.example.taipeibus.platform

import org.khronos.webgl.Float64Array
import org.khronos.webgl.Uint8Array
import org.khronos.webgl.get
import org.khronos.webgl.set
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsAny
import kotlin.js.JsArray
import kotlin.js.JsModule
import kotlin.js.JsString
import kotlin.js.Promise

external interface JsCleanupHandle : JsAny {
    fun dispose()
}

external interface JsBlobRecord : JsAny {
    val key: String
    val bytes: Uint8Array
    val etag: String
    val updatedAtMs: Double
}

external interface JsRouteShapeRecord : JsAny {
    val routeId: Int
    val bytes: Uint8Array
    val etag: String
    val updatedAtMs: Double
}

external interface JsRouteShapeBatchBuilder : JsAny {
    fun add(routeId: Int, bytes: Uint8Array, etag: String)
    fun commit(updatedAtMs: Double): Promise<JsAny?>
}

external interface JsHttpResponse : JsAny {
    val code: Int
    val etag: String
    val bytes: Uint8Array?
}

external interface JsWebSocketHandle : JsAny {
    fun sendBytes(uint8Array: Uint8Array): Boolean
    fun close(code: Int, reason: String)
}

external interface JsMetroParsed : JsAny {
    fun routeCount(): Int
    fun routeName(i: Int): String
    fun routeSegmentCount(i: Int): Int
    fun routeSegmentCoords(i: Int, j: Int): Float64Array
    fun stationCount(): Int
    fun stationName(i: Int): String
    fun stationLon(i: Int): Double
    fun stationLat(i: Int): Double
    fun exitCount(): Int
    fun exitName(i: Int): String
    fun exitBadge(i: Int): String
    fun exitLon(i: Int): Double
    fun exitLat(i: Int): Double
}

external interface JsMapCallbacks : JsAny

external interface JsMapHandle : JsAny {
    fun setStyleJson(styleJson: String, darkTheme: Boolean)
    fun setSourceGeoJson(sourceId: String, geoJsonString: String)
    fun ensureMetroExitBadges(badgesCsv: String)
    fun setBusEnabled(enabled: Boolean)
    fun setAllBusStopsEnabled(enabled: Boolean)
    fun setYouBikeEnabled(enabled: Boolean)
    fun setMetroEnabled(enabled: Boolean)
    fun setSelectionLabelZoomState(isStationSelected: Boolean, isLineSelected: Boolean)
    fun set3dBuildingSettings(enabled: Boolean, opacityPercent: Int, heightScalePercent: Int)
    fun setHasClickableRouteLines(hasLines: Boolean)
    fun setUserLocation(lat: Double, lon: Double, bearing: Double, accuracy: Double)
    fun jumpToPoint(lon: Double, lat: Double, minZoom: Double)
    fun easeToPoint(lon: Double, lat: Double, minZoom: Double, durationMs: Int)
    fun setPitch(pitchDeg: Double, durationMs: Int)
    fun fitBounds(minLon: Double, minLat: Double, maxLon: Double, maxLat: Double, durationMs: Int)
    fun startGeolocationWatch(
        onSuccess: (Double, Double, Double, Double) -> Unit,
        onError: (Int, String) -> Unit,
    )
    fun stopGeolocationWatch()
    fun requestSingleGeolocation(onResult: (Boolean, Double, Double, Double, Double) -> Unit)
    fun destroy()
}

@JsModule("taipeibus-web-bridge/taipeibus_web_io.mjs")
external object WebIoBridge {
    fun idbGetBlob(key: String): Promise<JsBlobRecord?>
    fun idbPutBlob(key: String, bytes: Uint8Array, etag: String, updatedAtMs: Double): Promise<JsAny?>
    fun idbTouchBlob(key: String, updatedAtMs: Double): Promise<JsAny?>
    fun idbGetRouteShape(routeId: Int): Promise<JsRouteShapeRecord?>
    fun idbGetRouteShapesBatch(routeIdsCsv: String): Promise<JsArray<JsRouteShapeRecord>>
    fun idbPutRouteShape(routeId: Int, bytes: Uint8Array, etag: String, updatedAtMs: Double): Promise<JsAny?>
    fun idbTouchRouteShape(routeId: Int, updatedAtMs: Double): Promise<JsAny?>
    fun createRouteShapeBatchBuilder(): JsRouteShapeBatchBuilder
    fun httpGetBytes(url: String, ifNoneMatch: String): Promise<JsHttpResponse>
    fun createBinaryWebSocket(
        url: String,
        onOpen: () -> Unit,
        onMessageBytes: (Uint8Array) -> Unit,
        onClosed: () -> Unit,
        onError: (String) -> Unit,
    ): JsWebSocketHandle
    fun fetchAndParseMetroJson(url: String): Promise<JsMetroParsed>
    fun loadWebCjkFontBytes(): Promise<Uint8Array?>
    fun removeLoadingOverlay()
    fun setHtmlTheme(isDarkTheme: Boolean)
    fun resolveBackendOrigin(): String
    fun resolveWebSocketUrl(baseUrl: String): String
    fun isPageVisible(): Boolean
    fun addVisibilityChangeListener(callback: (Boolean) -> Unit): JsCleanupHandle
    fun addEscapeListener(callback: () -> Unit): JsCleanupHandle
    fun checkGeolocationPermissionState(): Promise<JsString>
    fun requestWebGeolocation(onResult: (Boolean) -> Unit)
    fun nowEpochMs(): Double
    fun perfNowMs(): Double
    fun encodeUrlComponent(str: String): String
}

@JsModule("taipeibus-web-bridge/taipeibus_map_bridge.mjs")
external object WebMapBridge {
    fun registerHitTarget(key: String, l: Double, t: Double, r: Double, b: Double)
    fun unregisterHitTarget(key: String)
    fun pushFullscreenOverlay()
    fun popFullscreenOverlay()
    fun prepareWebStyleJson(isDarkTheme: Boolean): Promise<JsString>
    fun createMapCallbacks(
        onStyleReady: () -> Unit,
        onViewportChanged: (Double, Double, Double, Double, Double) -> Unit,
        onCameraMoveStarted: (Boolean) -> Unit,
        onCameraIdle: () -> Unit,
        onSelectBus: (String) -> Unit,
        onMapStopClicked: (Int, String) -> Unit,
        onMapAllBusStopClicked: (Int, String) -> Unit,
        onMapRouteLineClicked: (String, String, Int, Boolean) -> Unit,
        onSelectPinnedLine: (String) -> Unit,
        onSelectYouBike: (String) -> Unit,
    ): JsMapCallbacks
    fun createMapInstance(
        containerId: String,
        initialStyleJson: String,
        centerLon: Double,
        centerLat: Double,
        initialZoom: Double,
        initialPitch: Double,
        isDarkTheme: Boolean,
        isBusEnabled: Boolean,
        isAllBusStopsEnabled: Boolean,
        isYouBikeEnabled: Boolean,
        isMetroEnabled: Boolean,
        is3dBuildingsEnabled: Boolean,
        building3dOpacityPercent: Int,
        building3dHeightScalePercent: Int,
        hasClickableRouteLinesInitial: Boolean,
        callbacks: JsMapCallbacks,
    ): JsMapHandle
}

internal fun ByteArray.toUint8Array(): Uint8Array {
    val arr = Uint8Array(size)
    for (i in indices) {
        arr[i] = this[i]
    }
    return arr
}

internal fun Uint8Array.toByteArray(): ByteArray {
    val len = length
    val out = ByteArray(len)
    for (i in 0 until len) {
        out[i] = this[i]
    }
    return out
}
