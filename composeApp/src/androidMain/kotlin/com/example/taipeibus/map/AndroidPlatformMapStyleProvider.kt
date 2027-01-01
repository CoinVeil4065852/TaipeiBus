package com.example.taipeibus.map

import android.content.Context
import com.example.taipeibus.data.AppSettings
import com.example.taipeibus.platform.PlatformMapStyleProvider

class AndroidPlatformMapStyleProvider(context: Context) : PlatformMapStyleProvider {
    private val appContext = context.applicationContext

    override val supportsOfflineTileManagement: Boolean = true

    override suspend fun prepare3dStyleJson(
        settings: AppSettings,
        isDarkTheme: Boolean,
    ): Pair<String, TileBundleStatus?> {
        return OfflineTileHelper.prepare3dStyleJson(
            context = appContext,
            settings = settings,
            isDarkTheme = isDarkTheme,
        )
    }

    override suspend fun downloadOfflineTaiwanTiles(
        tier: OfflineMapTier,
        onProgress: (completed: Int, total: Int) -> Unit,
    ): String {
        return OfflineTileHelper.downloadTaiwanOfflineTiles(
            context = appContext,
            tier = tier,
            onProgress = onProgress,
        )
    }

    override suspend fun deleteCustomUpdatedTiles() {
        OfflineTileHelper.deleteCustomUpdatedTiles(appContext)
    }

    override suspend fun clearStreamedTileCache() {
        MapTileNetworkConfig.clearStreamedCache(appContext)
    }
}
