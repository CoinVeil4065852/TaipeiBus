package com.example.taipeibus.platform

import android.app.Application
import com.example.taipeibus.data.AndroidMetroDataSource
import com.example.taipeibus.data.AndroidPlatformHttpClient
import com.example.taipeibus.data.AndroidPlatformLocalCacheStore
import com.example.taipeibus.data.AppSettingsRepository
import com.example.taipeibus.data.LiveStreamClient
import com.example.taipeibus.map.AndroidPlatformMapStyleProvider
import com.example.taipeibus.map.MapTileNetworkConfig
import com.example.taipeibus.update.AndroidPlatformAppUpdater

fun createAndroidAppDeps(
    application: Application,
    backendBaseUrl: String,
    backendApiKey: String,
    appVersionName: String,
): PlatformAppDeps {
    val appContext = application.applicationContext
    MapTileNetworkConfig.ensureInitialized(appContext)
    return PlatformAppDeps(
        httpClient = AndroidPlatformHttpClient(
            context = appContext,
            baseUrl = backendBaseUrl,
            apiKey = backendApiKey,
        ),
        liveStreamClient = LiveStreamClient(
            context = appContext,
            baseUrl = backendBaseUrl,
            apiKey = backendApiKey,
        ),
        localCacheStore = AndroidPlatformLocalCacheStore(appContext),
        settingsStore = AppSettingsRepository(appContext),
        metroDataSource = AndroidMetroDataSource(appContext),
        mapStyleProvider = AndroidPlatformMapStyleProvider(appContext),
        appVersionName = appVersionName,
        appUpdater = AndroidPlatformAppUpdater(appContext),
    )
}
