@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.example.taipeibus.map

import com.example.taipeibus.data.AppSettings
import com.example.taipeibus.platform.PlatformMapStyleProvider
import com.example.taipeibus.platform.WebMapBridge
import kotlinx.coroutines.await
import kotlin.js.JsString

class WebMapStyleProvider : PlatformMapStyleProvider {

    override val supportsOfflineTileManagement: Boolean = false

    override suspend fun prepare3dStyleJson(
        settings: AppSettings,
        isDarkTheme: Boolean,
    ): Pair<String, TileBundleStatus?> {
        val json = WebMapBridge.prepareWebStyleJson(isDarkTheme).await<JsString>().toString()
        return json to null
    }

    override suspend fun downloadOfflineTaiwanTiles(
        tier: OfflineMapTier,
        onProgress: (completed: Int, total: Int) -> Unit,
    ): String {
        throw UnsupportedOperationException("Offline vector tile downloads are only supported on Android.")
    }

    override suspend fun deleteCustomUpdatedTiles() = Unit
}
