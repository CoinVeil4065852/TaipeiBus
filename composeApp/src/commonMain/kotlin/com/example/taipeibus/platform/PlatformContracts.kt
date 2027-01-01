package com.example.taipeibus.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.taipeibus.data.AppSettings
import com.example.taipeibus.data.BusInfo
import com.example.taipeibus.data.BusRouteMeta
import com.example.taipeibus.data.MetroGeoJsonBundle
import com.example.taipeibus.data.RouteActiveCountInfo
import com.example.taipeibus.data.ThemeMode
import com.example.taipeibus.data.YouBikeStation
import com.example.taipeibus.map.OfflineMapTier
import com.example.taipeibus.map.TileBundleStatus
import com.example.taipeibus.proto.v1.ServerMessage
import com.example.taipeibus.proto.v1.SubscribeFilter
import com.example.taipeibus.proto.v1.YouBikeStaticCatalog
import com.example.taipeibus.ui.BusMapUiState
import com.example.taipeibus.ui.BusMapViewModel
import com.example.taipeibus.update.AppUpdateCheckResult
import com.example.taipeibus.update.AppUpdateInfo
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

data class CachedBlobRecord(
    val bytes: ByteArray,
    val etag: String,
    val updatedAtMs: Long,
)

data class CachedLiveMetadata(
    val busUpdateTime: String,
    val totalActiveBuses: Int,
)

data class HttpByteResponse(
    val code: Int,
    val etag: String?,
    val body: ByteArray?,
) {
    val isSuccessful: Boolean
        get() = code in 200..299
}

interface PlatformHttpClient {
    suspend fun getBytes(
        path: String,
        ifNoneMatch: String? = null,
        queryParams: Map<String, String> = emptyMap(),
    ): HttpByteResponse
}

sealed interface LiveStreamEvent {
    data object Connected : LiveStreamEvent
    data class MessageReceived(val message: ServerMessage) : LiveStreamEvent
    data class Error(val message: String) : LiveStreamEvent
    data object Disconnected : LiveStreamEvent
}

interface PlatformLiveStreamClient {
    val events: SharedFlow<LiveStreamEvent>
    fun setActive(active: Boolean)
    fun updateFilter(filter: SubscribeFilter)
    fun requestForceRefresh()
    fun close()
}

interface PlatformLocalCacheStore {
    suspend fun getBlob(key: String): CachedBlobRecord?
    suspend fun putBlob(key: String, bytes: ByteArray, etag: String, updatedAtMs: Long)
    suspend fun touchBlobTimestamp(key: String, updatedAtMs: Long)

    suspend fun loadLiveMetadata(): CachedLiveMetadata
    suspend fun saveLiveMetadata(busUpdateTime: String, totalActiveBuses: Int)

    suspend fun getRouteShape(routeId: Int): CachedBlobRecord?
    suspend fun getRouteShapesBatch(routeIds: Collection<Int>): Map<Int, CachedBlobRecord>
    suspend fun putRouteShape(routeId: Int, bytes: ByteArray, etag: String, updatedAtMs: Long)
    suspend fun touchRouteShapeTimestamp(routeId: Int, updatedAtMs: Long)
    suspend fun putRouteShapesBatch(entries: List<Triple<Int, ByteArray, String>>, updatedAtMs: Long)

    suspend fun loadAllYouBikeStations(): List<YouBikeStation>
    suspend fun upsertYouBikeStaticCatalog(catalog: YouBikeStaticCatalog, nowMs: Long): List<YouBikeStation>
    suspend fun upsertYouBikeStationsBatch(stations: Collection<YouBikeStation>, nowMs: Long)
    suspend fun applyIncrementalYouBikeChanges(
        fullUpserts: Collection<YouBikeStation>,
        availabilityUpserts: Collection<YouBikeStation>,
        removedStationNos: Collection<String>,
        nowMs: Long,
    )

    suspend fun loadCachedBuses(
        routesById: Map<Int, BusRouteMeta>,
        routesByPathAttr: Map<Int, BusRouteMeta>,
    ): List<BusInfo>
    suspend fun replaceCachedBuses(buses: Collection<BusInfo>, nowMs: Long)
    suspend fun applyIncrementalBusChanges(
        upserts: Collection<BusInfo>,
        removedBusIds: Collection<String>,
        nowMs: Long,
    )

    suspend fun loadRouteActiveCounts(): Map<Int, RouteActiveCountInfo>
    suspend fun replaceRouteActiveCounts(counts: Map<Int, RouteActiveCountInfo>)
    suspend fun applyIncrementalRouteActiveCountChanges(
        upserts: Collection<RouteActiveCountInfo>,
        removedRouteIds: Collection<Int>,
    )

    fun close()

    companion object {
        const val KEY_STATIC_BUNDLE = "static_bundle"
        const val KEY_YOUBIKE_CATALOG = "youbike_static_catalog"
        const val KEY_ALL_ROUTE_SHAPES = "all_route_shapes_meta"
    }
}

interface PlatformSettingsStore {
    val settings: StateFlow<AppSettings>
    fun setUserLocationUpdateIntervalSeconds(seconds: Int)
    fun setThemeMode(mode: ThemeMode)
    fun setBusEnabled(enabled: Boolean)
    fun setAllBusStopsEnabled(enabled: Boolean)
    fun setYouBikeEnabled(enabled: Boolean)
    fun setMetroEnabled(enabled: Boolean)
    fun getPinnedBusIds(): Set<String>
    fun setPinnedBusIds(ids: Set<String>)
    fun getPinnedLineKeys(): Set<String>
    fun setPinnedLineKeys(keys: Set<String>)
    fun getFavoriteGroupsJson(): String
    fun setFavoriteGroupsJson(json: String)
    fun set3dBuildingsEnabled(enabled: Boolean)
    fun setBuilding3dOpacityPercent(percent: Int)
    fun setBuilding3dHeightScalePercent(percent: Int)
    fun recordCustomTilesUpdated(fileName: String, updatedAtMillis: Long)
    fun clearCustomTilesToBundled()
}

interface PlatformMetroDataSource {
    suspend fun loadMetroBundle(): MetroGeoJsonBundle
}

interface PlatformMapStyleProvider {
    val supportsOfflineTileManagement: Boolean
    suspend fun prepare3dStyleJson(
        settings: AppSettings,
        isDarkTheme: Boolean,
    ): Pair<String, TileBundleStatus?>
    suspend fun downloadOfflineTaiwanTiles(
        tier: OfflineMapTier,
        onProgress: (completed: Int, total: Int) -> Unit,
    ): String
    suspend fun deleteCustomUpdatedTiles()
    suspend fun clearStreamedTileCache() = Unit
}

interface PlatformAppUpdater {
    val supportsInAppUpdate: Boolean
    suspend fun checkForUpdate(currentVersionName: String): AppUpdateCheckResult
    suspend fun downloadUpdateApk(
        info: AppUpdateInfo,
        onProgress: (bytesDownloaded: Long, totalBytes: Long) -> Unit,
    ): String

    fun canRequestPackageInstalls(): Boolean
    fun openInstallPermissionSettings()
    fun launchApkInstaller(localFilePath: String): Boolean
    fun openReleasePage(url: String)
    fun cleanupDownloadedApks()
}

object NoOpPlatformAppUpdater : PlatformAppUpdater {
    override val supportsInAppUpdate: Boolean = false
    override suspend fun checkForUpdate(currentVersionName: String): AppUpdateCheckResult =
        AppUpdateCheckResult.UpToDate

    override suspend fun downloadUpdateApk(
        info: AppUpdateInfo,
        onProgress: (bytesDownloaded: Long, totalBytes: Long) -> Unit,
    ): String = throw UnsupportedOperationException("In-app updates are only supported on Android.")

    override fun canRequestPackageInstalls(): Boolean = false
    override fun openInstallPermissionSettings() = Unit
    override fun launchApkInstaller(localFilePath: String): Boolean = false
    override fun openReleasePage(url: String) = Unit
    override fun cleanupDownloadedApks() = Unit
}

class PlatformAppDeps(
    val httpClient: PlatformHttpClient,
    val liveStreamClient: PlatformLiveStreamClient,
    val localCacheStore: PlatformLocalCacheStore,
    val settingsStore: PlatformSettingsStore,
    val metroDataSource: PlatformMetroDataSource,
    val mapStyleProvider: PlatformMapStyleProvider,
    val appVersionName: String,
    val appUpdater: PlatformAppUpdater = NoOpPlatformAppUpdater,
)

@Composable
expect fun rememberLocationPermissionRequester(
    onPermissionResult: (Boolean) -> Unit,
): () -> Unit

@Composable
expect fun PlatformMapCanvas(
    uiState: BusMapUiState,
    viewModel: BusMapViewModel,
    onMapInteracted: () -> Unit,
    modifier: Modifier = Modifier,
)
