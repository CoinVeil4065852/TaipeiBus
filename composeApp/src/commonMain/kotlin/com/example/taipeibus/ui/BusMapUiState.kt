package com.example.taipeibus.ui

import com.example.taipeibus.data.AppSettings
import com.example.taipeibus.data.ArrivalHistoryUiState
import com.example.taipeibus.data.BusInfo
import com.example.taipeibus.data.BusRouteMeta
import com.example.taipeibus.data.BusSearchResults
import com.example.taipeibus.data.BusStopSearchResult
import com.example.taipeibus.data.FavoriteGroup
import com.example.taipeibus.data.FavoriteItem
import com.example.taipeibus.data.RouteActiveCountInfo
import com.example.taipeibus.data.SearchFilterTab
import com.example.taipeibus.data.SelectedBusRouteOverlay
import com.example.taipeibus.data.SelectedStopGroupOverlay
import com.example.taipeibus.data.StopEtaInfo
import com.example.taipeibus.data.StopLocationCluster
import com.example.taipeibus.data.StopRouteEntry
import com.example.taipeibus.data.ThemeMode
import com.example.taipeibus.data.YouBikeStation
import com.example.taipeibus.map.TileBundleStatus
import com.example.taipeibus.update.AppUpdateState

data class UserLocationState(
    val latitude: Double,
    val longitude: Double,
    val bearing: Float = 0f,
    val accuracyMeters: Float = 0f,
)

data class TileUpdateProgressState(
    val isUpdating: Boolean = false,
    val completedTiles: Int = 0,
    val totalTiles: Int = 0,
    val statusMessage: String? = null,
    val isError: Boolean = false,
)

/**
 * Unified mutually-exclusive selection state for bottom drawers on the map screen.
 */
sealed interface MapSelectionState {
    data object None : MapSelectionState

    data class BusSelected(
        val bus: BusInfo,
        val routeOverlay: SelectedBusRouteOverlay? = null,
    ) : MapSelectionState

    data class RouteStopsOpen(
        val routeOverlay: SelectedBusRouteOverlay? = null,
        val pendingBus: BusInfo? = null,
    ) : MapSelectionState

    data class StopSelected(
        val stopNameZh: String,
        val targetStopId: Int,
        val stopGroupOverlay: SelectedStopGroupOverlay? = null,
        val passingStopFilter: String? = null,
    ) : MapSelectionState

    data class YouBikeSelected(
        val station: YouBikeStation,
    ) : MapSelectionState
}

internal data class SelectionHistoryEntry(
    val selection: MapSelectionState,
    val selectedStopId: Int?,
    val followingBusId: String?,
)

sealed interface MapCameraCommand {
    val requestId: Long

    data class FitRoute(
        override val requestId: Long,
        val route: SelectedBusRouteOverlay,
    ) : MapCameraCommand

    data class MoveToPoint(
        override val requestId: Long,
        val latitude: Double,
        val longitude: Double,
        val minZoom: Double = 15.6,
    ) : MapCameraCommand
}

data class BusMapUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val styleJson: String? = null,
    val styleVersion: Int = 0,
    val isDarkTheme: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val buses: List<BusInfo> = emptyList(),
    val busesById: Map<String, BusInfo> = emptyMap(),
    val totalActiveBuses: Int = 0,
    val routeActiveCounts: Map<Int, RouteActiveCountInfo> = emptyMap(),
    val allRoutes: List<BusRouteMeta> = emptyList(),
    val allStops: List<BusStopSearchResult> = emptyList(),
    // Search overlay state
    val isSearchOpen: Boolean = false,
    val isPickingPassingStopFilter: Boolean = false,
    val searchQuery: String = "",
    val searchFilterTab: SearchFilterTab = SearchFilterTab.ALL,
    val searchResults: BusSearchResults = BusSearchResults(),
    val isSearchLoadingRemote: Boolean = false,
    // Unified bottom drawer selection state
    val selection: MapSelectionState = MapSelectionState.None,
    val hasSelectionBackStack: Boolean = false,
    val cameraCommand: MapCameraCommand? = null,
    val sameLineBusCount: Int = 0,
    val selectedRouteEtas: Map<Int, StopEtaInfo> = emptyMap(),
    val selectedStopId: Int? = null,
    val isRouteLoading: Boolean = false,
    val pinnedBusIds: Set<String> = emptySet(),
    val pinnedLineKeys: Set<String> = emptySet(),
    val pinnedRoutesOverlays: Map<String, SelectedBusRouteOverlay> = emptyMap(),
    val followingBusId: String? = null,
    val isFollowingUser: Boolean = false,
    val hasLocationPermission: Boolean = false,
    val userLocation: UserLocationState? = null,
    val is3dBuildingsEnabled: Boolean = true,
    val building3dOpacityPercent: Int = AppSettings.DEFAULT_BUILDING_OPACITY_PERCENT,
    val building3dHeightScalePercent: Int = AppSettings.DEFAULT_BUILDING_HEIGHT_SCALE_PERCENT,
    val lastUpdatedText: String = "",
    val errorMessage: String? = null,
    // Feature toggles
    val isBusEnabled: Boolean = true,
    val isAllBusStopsEnabled: Boolean = false,
    val isMetroEnabled: Boolean = true,
    val isYouBikeEnabled: Boolean = true,
    val youBikeStations: List<YouBikeStation> = emptyList(),
    val youBikeStationCount: Int = 0,
    // Collections (Pinned & Favorites management)
    val isCollectionsOpen: Boolean = false,
    val collectionsInitialTab: Int = 0,
    val favoriteGroups: List<FavoriteGroup> = emptyList(),
    val favoritePickerItem: FavoriteItem? = null,
    val addingToFavoriteGroupId: String? = null,
    // Settings & offline/streaming map management
    val isSettingsOpen: Boolean = false,
    val userLocationUpdateIntervalSeconds: Int = AppSettings.DEFAULT_USER_LOCATION_INTERVAL_SEC,
    val tileBundleStatus: TileBundleStatus? = null,
    val tileUpdateProgress: TileUpdateProgressState = TileUpdateProgressState(),
    // In-app update (Android GitHub Releases)
    val appUpdateState: AppUpdateState = AppUpdateState(),
    // 7-day bus arrival history screen
    val isArrivalHistoryOpen: Boolean = false,
    val arrivalHistory: ArrivalHistoryUiState = ArrivalHistoryUiState(),
) {
    val selectedBus: BusInfo?
        get() = (selection as? MapSelectionState.BusSelected)?.bus

    val selectedRoute: SelectedBusRouteOverlay?
        get() = when (selection) {
            is MapSelectionState.BusSelected -> selection.routeOverlay
            is MapSelectionState.RouteStopsOpen -> selection.routeOverlay
            else -> null
        }

    val selectedStopGroup: SelectedStopGroupOverlay?
        get() = (selection as? MapSelectionState.StopSelected)?.stopGroupOverlay

    val stopPassingFilter: String?
        get() = (selection as? MapSelectionState.StopSelected)?.passingStopFilter

    val passingFilterOriginStopName: String?
        get() = if (isPickingPassingStopFilter) {
            (selection as? MapSelectionState.StopSelected)?.stopNameZh
        } else {
            null
        }

    val activeStopCluster: StopLocationCluster?
        get() = selectedStopGroup?.activeCluster

    val activeStopFilteredRoutes: List<StopRouteEntry> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        activeStopCluster?.filteredRoutes(stopPassingFilter).orEmpty()
    }

    val activeStopLineKeys: Set<String> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val cluster = activeStopCluster ?: return@lazy emptySet()
        if (stopPassingFilter.isNullOrBlank()) {
            cluster.servingLineKeys
        } else {
            activeStopFilteredRoutes.mapTo(HashSet()) { it.lineKey }
        }
    }

    val activeStopLineDirections: Set<Pair<String, String>> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val cluster = activeStopCluster ?: return@lazy emptySet()
        if (stopPassingFilter.isNullOrBlank()) {
            cluster.servingLineDirections
        } else {
            activeStopFilteredRoutes.mapTo(HashSet()) { it.lineKey to it.goBack }
        }
    }

    val activeStopBusCountsByLineDirection: Map<Pair<String, String>, Int> by lazy(
        LazyThreadSafetyMode.PUBLICATION
    ) {
        val stopLineKeys = activeStopLineKeys
        if (stopLineKeys.isEmpty() || (buses.isEmpty() && routeActiveCounts.isEmpty())) {
            return@lazy emptyMap()
        }
        val counts = HashMap<Pair<String, String>, Int>(stopLineKeys.size * 2 + 1)
        for (i in buses.indices) {
            val bus = buses[i]
            if (stopLineKeys.contains(bus.lineKey)) {
                val key = bus.lineKey to bus.goBack
                counts[key] = (counts[key] ?: 0) + 1
            }
        }
        if (routeActiveCounts.isNotEmpty()) {
            for (lineKey in stopLineKeys) {
                val routeId = lineKey.toIntOrNull() ?: continue
                val rc = routeActiveCounts[routeId] ?: continue
                if (rc.goCount > 0) {
                    val goKey = lineKey to "0"
                    counts[goKey] = maxOf(counts[goKey] ?: 0, rc.goCount)
                }
                if (rc.backCount > 0) {
                    val backKey = lineKey to "1"
                    counts[backKey] = maxOf(counts[backKey] ?: 0, rc.backCount)
                }
            }
        }
        counts
    }

    val totalServingActiveBusCount: Int by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val stopLineKeys = activeStopLineKeys
        if (stopLineKeys.isEmpty() || (buses.isEmpty() && routeActiveCounts.isEmpty())) {
            return@lazy 0
        }
        val localByLineKey = HashMap<String, Int>(stopLineKeys.size * 4 / 3 + 1)
        for (i in buses.indices) {
            val lineKey = buses[i].lineKey
            if (stopLineKeys.contains(lineKey)) {
                localByLineKey[lineKey] = (localByLineKey[lineKey] ?: 0) + 1
            }
        }
        var total = 0
        for (lineKey in stopLineKeys) {
            val localCount = localByLineKey[lineKey] ?: 0
            val cityCount = lineKey.toIntOrNull()?.let { routeActiveCounts[it]?.totalCount } ?: 0
            total += maxOf(localCount, cityCount)
        }
        total
    }

    val isRouteDrawerOpen: Boolean
        get() = selection is MapSelectionState.RouteStopsOpen

    val selectedYouBikeStation: YouBikeStation?
        get() = (selection as? MapSelectionState.YouBikeSelected)?.station

    val activeLineKey: String?
        get() = when (selection) {
            is MapSelectionState.BusSelected -> selection.bus.lineKey
            is MapSelectionState.RouteStopsOpen ->
                selection.routeOverlay?.bus?.lineKey ?: selection.pendingBus?.lineKey

            else -> null
        }

    val activeGoBack: String?
        get() = when (selection) {
            is MapSelectionState.BusSelected -> selection.bus.goBack
            is MapSelectionState.RouteStopsOpen ->
                selection.routeOverlay?.bus?.goBack ?: selection.pendingBus?.goBack

            else -> null
        }

    val activeRouteName: String?
        get() = when (selection) {
            is MapSelectionState.BusSelected -> selection.bus.routeName
            is MapSelectionState.RouteStopsOpen ->
                selection.routeOverlay?.bus?.routeName ?: selection.pendingBus?.routeName

            is MapSelectionState.StopSelected -> selection.stopNameZh
            else -> null
        }

    val canNavigateBack: Boolean
        get() = appUpdateState.showDialog ||
                favoritePickerItem != null ||
                isArrivalHistoryOpen ||
                isCollectionsOpen ||
                isSettingsOpen ||
                isSearchOpen ||
                selection != MapSelectionState.None ||
                hasSelectionBackStack

    val targetFavoriteGroup: FavoriteGroup?
        get() = addingToFavoriteGroupId?.let { id -> favoriteGroups.firstOrNull { it.id == id } }

    val allFavoritedKeys: Set<String> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        if (favoriteGroups.isEmpty()) return@lazy emptySet()
        val set = HashSet<String>()
        for (group in favoriteGroups) {
            for (item in group.items) {
                set.add(item.uniqueId)
            }
        }
        set
    }

    val pinnedLineNames: Map<String, String> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        if (pinnedLineKeys.isEmpty()) return@lazy emptyMap()
        val map = HashMap<String, String>(pinnedLineKeys.size * 4 / 3 + 1)
        for (lineKey in pinnedLineKeys) {
            val fromOverlay =
                pinnedRoutesOverlays[lineKey]?.bus?.routeName?.takeIf { it.isNotBlank() }
            val fromRoutes = allRoutes.firstOrNull {
                it.id.toString() == lineKey || it.nameZh == lineKey
            }?.nameZh
            val fromBuses = buses.firstOrNull { it.lineKey == lineKey }?.routeName
            map[lineKey] = fromOverlay ?: fromRoutes ?: fromBuses ?: lineKey
        }
        map
    }
}
