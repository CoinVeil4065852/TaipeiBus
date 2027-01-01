package com.example.taipeibus.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.taipeibus.data.ArrivalHistoryMode
import com.example.taipeibus.data.FavoriteItem
import com.example.taipeibus.data.FavoriteItemType
import com.example.taipeibus.data.SelectedStopGroupOverlay
import com.example.taipeibus.platform.PlatformBackHandler
import com.example.taipeibus.platform.PlatformMapCanvas
import com.example.taipeibus.platform.rememberLocationPermissionRequester
import com.example.taipeibus.platform.webOverlayHitTarget
import com.example.taipeibus.ui.bus.BusLineDrawer
import com.example.taipeibus.ui.bus.BusStopInfoSheet
import com.example.taipeibus.ui.bus.SelectedBusInfoCard
import com.example.taipeibus.ui.components.LocalIsDesktopLayout
import com.example.taipeibus.ui.map.MapLayersPopoverCard
import com.example.taipeibus.ui.map.MapLoadingOverlayCard
import com.example.taipeibus.ui.map.MapTopBannersColumn
import com.example.taipeibus.ui.map.TopRightIconButtonsRow
import com.example.taipeibus.ui.youbike.SelectedYouBikeStationCard

@Composable
fun BusMapScreen(
    viewModel: BusMapViewModel,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isDesktop = LocalIsDesktopLayout.current
    var isLayersMenuOpen by remember { mutableStateOf(false) }

    PlatformBackHandler(enabled = uiState.canNavigateBack || isLayersMenuOpen) {
        if (isLayersMenuOpen) {
            isLayersMenuOpen = false
        } else {
            viewModel.navigateBack()
        }
    }

    LaunchedEffect(
        uiState.selection,
        uiState.isSearchOpen,
        uiState.isSettingsOpen,
        uiState.isCollectionsOpen,
        uiState.isArrivalHistoryOpen,
    ) {
        isLayersMenuOpen = false
    }

    val requestLocationPermission = rememberLocationPermissionRequester { granted ->
        viewModel.updateLocationPermission(granted)
        if (granted) {
            viewModel.setFollowUserLocation(true)
        }
    }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    var showAttributionDialog by remember { mutableStateOf(false) }

    val pinnedCount = uiState.pinnedLineKeys.size + uiState.pinnedBusIds.size

    Box(modifier = modifier.fillMaxSize()) {
        PlatformMapCanvas(
            uiState = uiState,
            viewModel = viewModel,
            onMapInteracted = { isLayersMenuOpen = false },
            modifier = Modifier.fillMaxSize(),
        )

        TopRightIconButtonsRow(
            isFollowingUser = uiState.isFollowingUser,
            isLayersMenuOpen = isLayersMenuOpen,
            pinnedCount = pinnedCount,
            onOpenSearch = {
                isLayersMenuOpen = false
                viewModel.openSearch()
            },
            onLocationClick = {
                isLayersMenuOpen = false
                if (uiState.hasLocationPermission) {
                    viewModel.toggleFollowUserLocation()
                } else {
                    requestLocationPermission()
                }
            },
            onToggleLayersMenu = { isLayersMenuOpen = !isLayersMenuOpen },
            onOpenCollections = {
                isLayersMenuOpen = false
                viewModel.openCollections()
            },
            onOpenHistory = {
                isLayersMenuOpen = false
                viewModel.openArrivalHistory()
            },
            onOpenSettings = {
                isLayersMenuOpen = false
                viewModel.openSettings()
            },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = statusBarTop + 10.dp, end = 12.dp, start = 12.dp),
        )

        AnimatedVisibility(
            visible = isLayersMenuOpen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = statusBarTop + 60.dp, end = 12.dp),
        ) {
            MapLayersPopoverCard(
                isBusEnabled = uiState.isBusEnabled,
                isAllBusStopsEnabled = uiState.isAllBusStopsEnabled,
                isMetroEnabled = uiState.isMetroEnabled,
                isYouBikeEnabled = uiState.isYouBikeEnabled,
                isRefreshing = uiState.isRefreshing,
                onToggleBus = viewModel::toggleBusEnabled,
                onToggleAllBusStops = viewModel::toggleAllBusStopsEnabled,
                onToggleMetro = viewModel::toggleMetroEnabled,
                onToggleYouBike = viewModel::toggleYouBikeEnabled,
                onRefresh = viewModel::refreshNow,
            )
        }

        MapTopBannersColumn(
            errorMessage = uiState.errorMessage,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = statusBarTop + 62.dp, start = 12.dp, end = 12.dp),
        )

        if (uiState.isLoading && uiState.isBusEnabled) {
            MapLoadingOverlayCard(modifier = Modifier.align(Alignment.Center))
        }

        if (uiState.selection == MapSelectionState.None) {
            MapAttributionBadge(
                onClick = { showAttributionDialog = true },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 10.dp, bottom = navBarBottom + 8.dp)
                    .webOverlayHitTarget("attribution_badge"),
            )
        }

        // Unified Bottom Drawer driven by MapSelectionState (bottom-left card on desktop)
        AnimatedContent(
            targetState = uiState.selection,
            contentKey = { sel ->
                when (sel) {
                    MapSelectionState.None -> "none"
                    is MapSelectionState.BusSelected -> "bus"
                    is MapSelectionState.RouteStopsOpen -> "route_stops"
                    is MapSelectionState.StopSelected -> "stop_info"
                    is MapSelectionState.YouBikeSelected -> "youbike"
                }
            },
            contentAlignment = if (isDesktop) Alignment.BottomStart else Alignment.BottomCenter,
            transitionSpec = {
                val enter = slideInVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                    initialOffsetY = { it },
                )

                val exit = slideOutVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                    targetOffsetY = { it },
                )

                (enter togetherWith exit).using(sizeTransform = null)
            },
            label = "bottomDrawerTransition",
            modifier = Modifier
                .align(if (isDesktop) Alignment.BottomStart else Alignment.BottomCenter)
                .then(if (isDesktop) Modifier else Modifier.fillMaxWidth()),
        ) { sel ->
            when (sel) {
                is MapSelectionState.RouteStopsOpen -> {
                    val selectedRoute = sel.routeOverlay
                    if (selectedRoute != null) {
                        val lineKey = selectedRoute.bus.lineKey
                        val isLinePinned = uiState.pinnedLineKeys.contains(lineKey)
                        val routeSubtitle = buildString {
                            if (selectedRoute.bus.departureZh.isNotBlank() && selectedRoute.bus.destinationZh.isNotBlank()) {
                                append(selectedRoute.bus.departureZh)
                                append(" ↔ ")
                                append(selectedRoute.bus.destinationZh)
                            }
                        }
                        val lineFavItem = FavoriteItem(
                            type = FavoriteItemType.LINE,
                            key = lineKey,
                            label = selectedRoute.bus.routeName.ifBlank { lineKey },
                            subtitle = routeSubtitle,
                        )
                        val isLineFavorited =
                            uiState.allFavoritedKeys.contains(lineFavItem.uniqueId)

                        BusLineDrawer(
                            routeSelection = selectedRoute,
                            allRoutes = uiState.allRoutes,
                            sameLineBusCount = uiState.sameLineBusCount,
                            isLinePinned = isLinePinned,
                            isLineFavorited = isLineFavorited,
                            stopEtas = uiState.selectedRouteEtas,
                            selectedStopId = uiState.selectedStopId,
                            isRouteLoading = uiState.isRouteLoading,
                            onToggleFavoriteLine = { viewModel.openFavoritePicker(lineFavItem) },
                            onTogglePinLine = viewModel::togglePinActiveLine,
                            onSelectDirection = viewModel::selectRouteDirection,
                            onSelectStop = viewModel::onStopItemClicked,
                            onViewedStopChanged = viewModel::onViewedRouteStopChanged,
                            onFitRoute = { viewModel.fitRouteOnMap(selectedRoute) },
                            onDismiss = { viewModel.clearSelectedBus() },
                            routeBuses = uiState.buses,
                            onSelectBus = { busId ->
                                viewModel.selectBusById(
                                    busId,
                                    moveCamera = true
                                )
                            },
                        )
                    }
                }

                is MapSelectionState.BusSelected -> {
                    val selectedBus = sel.bus
                    val isPinned = !selectedBus.isInactiveRoutePlaceholder &&
                        uiState.pinnedBusIds.contains(selectedBus.busId)
                    val busFavItem = FavoriteItem(
                        type = FavoriteItemType.BUS,
                        key = selectedBus.busId,
                        label = selectedBus.busId,
                        subtitle = selectedBus.routeName,
                    )
                    val isFavorited = !selectedBus.isInactiveRoutePlaceholder &&
                            uiState.allFavoritedKeys.contains(busFavItem.uniqueId)

                    SelectedBusInfoCard(
                        bus = selectedBus,
                        routeOverlay = sel.routeOverlay,
                        sameLineBusCount = uiState.sameLineBusCount,
                        isPinned = isPinned,
                        isFavorited = isFavorited,
                        isFollowingBus = uiState.followingBusId == selectedBus.busId,
                        stopEtas = uiState.selectedRouteEtas,
                        selectedStopId = uiState.selectedStopId,
                        isRouteLoading = uiState.isRouteLoading,
                        onToggleFavorite = {
                            if (!selectedBus.isInactiveRoutePlaceholder) {
                                viewModel.openFavoritePicker(busFavItem)
                            }
                        },
                        onTogglePin = {
                            if (!selectedBus.isInactiveRoutePlaceholder) {
                                viewModel.togglePinBus(selectedBus.busId)
                            }
                        },
                        onToggleFollowBus = viewModel::toggleFollowSelectedBus,
                        onOpenHistory = {
                            viewModel.openArrivalHistory(
                                mode = ArrivalHistoryMode.BUS,
                                preselectedBusId = selectedBus.busId,
                            )
                        },
                        onSelectStop = viewModel::onStopItemClicked,
                        onViewedStopChanged = viewModel::onViewedRouteStopChanged,
                        onOpenRouteDrawer = { viewModel.selectActiveRouteLine(fromBusCard = true) },
                        onDismiss = { viewModel.clearSelectedBus() },
                        routeBuses = uiState.buses,
                        onSelectBus = { busId ->
                            viewModel.selectBusById(
                                busId,
                                moveCamera = true
                            )
                        },
                    )
                }

                is MapSelectionState.StopSelected -> {
                    val stopGroup =
                        sel.stopGroupOverlay ?: SelectedStopGroupOverlay(
                            stopNameZh = sel.stopNameZh,
                            clusters = emptyList(),
                            selectedClusterCode = "A",
                        )
                    val activeCluster = stopGroup.activeCluster
                    val stopFavItem = FavoriteItem(
                        type = FavoriteItemType.STOP,
                        key = stopGroup.stopNameZh,
                        label = stopGroup.stopNameZh,
                        subtitle = activeCluster?.directionHint.orEmpty(),
                        stopId = activeCluster?.stopIds?.firstOrNull() ?: sel.targetStopId,
                        clusterCode = activeCluster?.code,
                        latitude = activeCluster?.latitude,
                        longitude = activeCluster?.longitude,
                    )
                    val isStopFavorited = uiState.allFavoritedKeys.contains(stopFavItem.uniqueId)

                    BusStopInfoSheet(
                        stopGroupOverlay = stopGroup,
                        stopEtas = uiState.selectedRouteEtas,
                        activeBusCountsByLineDirection = uiState.activeStopBusCountsByLineDirection,
                        totalServingActiveBusCount = uiState.totalServingActiveBusCount,
                        pinnedLineKeys = uiState.pinnedLineKeys,
                        isStopFavorited = isStopFavorited,
                        isLoading = uiState.isRouteLoading,
                        onSelectCluster = viewModel::selectStopCluster,
                        onSelectRouteFromStop = viewModel::selectRouteFromStop,
                        onToggleFavoriteStop = { viewModel.openFavoritePicker(stopFavItem) },
                        onOpenHistory = {
                            viewModel.openArrivalHistory(
                                mode = ArrivalHistoryMode.STATION,
                                preselectedStopName = stopGroup.stopNameZh,
                                preselectedClusterCode = activeCluster?.code,
                            )
                        },
                        onDismiss = { viewModel.clearSelectedBus() },
                        passingStopFilter = uiState.stopPassingFilter,
                        onOpenPassingStopFilterSearch = viewModel::openPassingStopFilterSearch,
                        onClearPassingStopFilter = { viewModel.updateStopPassingFilter(null) },
                    )
                }

                is MapSelectionState.YouBikeSelected -> {
                    SelectedYouBikeStationCard(
                        station = sel.station,
                        onDismiss = viewModel::clearSelectedYouBikeStation,
                    )
                }

                MapSelectionState.None -> Unit
            }
        }

        AnimatedVisibility(
            visible = uiState.isCollectionsOpen,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it }),
            modifier = Modifier.fillMaxSize(),
        ) {
            CollectionsScreen(
                initialTab = uiState.collectionsInitialTab,
                pinnedLineKeys = uiState.pinnedLineKeys,
                pinnedLineNames = uiState.pinnedLineNames,
                pinnedBusIds = uiState.pinnedBusIds,
                busesById = uiState.busesById,
                allRoutes = uiState.allRoutes,
                routeActiveCounts = uiState.routeActiveCounts,
                favoriteGroups = uiState.favoriteGroups,
                allFavoritedKeys = uiState.allFavoritedKeys,
                onSelectPinnedLine = { lineKey ->
                    viewModel.closeCollections()
                    viewModel.selectPinnedLineFromTopBar(lineKey)
                },
                onUnpinLine = viewModel::togglePinLine,
                onSelectPinnedBus = { busId ->
                    viewModel.closeCollections()
                    viewModel.selectPinnedBusFromTopBar(busId)
                },
                onUnpinBus = viewModel::togglePinBus,
                onTogglePinLine = viewModel::togglePinLine,
                onTogglePinBus = viewModel::togglePinBus,
                onClearAllPinned = viewModel::clearAllPinnedBuses,
                onOpenFavoritePicker = viewModel::openFavoritePicker,
                onCreateGroup = { name -> viewModel.createFavoriteGroup(name) },
                onRenameGroup = viewModel::renameFavoriteGroup,
                onDeleteGroup = viewModel::deleteFavoriteGroup,
                onTogglePinGroup = viewModel::togglePinFavoriteGroup,
                onRemoveItemFromGroup = viewModel::removeItemFromFavoriteGroup,
                onAddItemsToGroup = viewModel::openSearchToAddToFavoriteGroup,
                onOpenFavoriteItem = viewModel::openFavoriteItemOnMap,
                onNavigateBack = viewModel::closeCollections,
            )
        }

        AnimatedVisibility(
            visible = uiState.isSearchOpen,
            enter = slideInVertically(initialOffsetY = { -it }),
            exit = slideOutVertically(targetOffsetY = { -it }),
            modifier = Modifier.fillMaxSize(),
        ) {
            BusSearchOverlay(
                query = uiState.searchQuery,
                selectedTab = uiState.searchFilterTab,
                results = uiState.searchResults,
                pinnedBusIds = uiState.pinnedBusIds,
                totalLiveBusesCount = maxOf(uiState.totalActiveBuses, uiState.buses.size),
                onQueryChange = viewModel::updateSearchQuery,
                onSelectTab = viewModel::selectSearchFilterTab,
                onSelectBusLine = viewModel::selectBusLineFromSearch,
                onSelectStop = viewModel::selectStopFromSearch,
                onSelectLicensePlate = viewModel::selectLicensePlateFromSearch,
                onTogglePinLine = viewModel::togglePinLine,
                onTogglePinBus = viewModel::togglePinBus,
                onClose = viewModel::closeSearch,
                passingFilterOriginStopName = uiState.passingFilterOriginStopName,
                isLoadingRemote = uiState.isSearchLoadingRemote,
                pinnedLineKeys = uiState.pinnedLineKeys,
                allFavoritedKeys = uiState.allFavoritedKeys,
                onOpenFavoritePicker = viewModel::openFavoritePicker,
                targetFavoriteGroup = uiState.targetFavoriteGroup,
                onToggleItemInTargetGroup = { item ->
                    uiState.addingToFavoriteGroupId?.let { groupId ->
                        viewModel.toggleItemInFavoriteGroup(groupId, item)
                    }
                },
            )
        }

        AnimatedVisibility(
            visible = uiState.isSettingsOpen,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it }),
            modifier = Modifier.fillMaxSize(),
        ) {
            SettingsScreen(
                currentThemeMode = uiState.themeMode,
                isBusEnabled = uiState.isBusEnabled,
                isAllBusStopsEnabled = uiState.isAllBusStopsEnabled,
                isMetroEnabled = uiState.isMetroEnabled,
                isYouBikeEnabled = uiState.isYouBikeEnabled,
                is3dBuildingsEnabled = uiState.is3dBuildingsEnabled,
                building3dOpacityPercent = uiState.building3dOpacityPercent,
                building3dHeightScalePercent = uiState.building3dHeightScalePercent,
                userLocationUpdateIntervalSeconds = uiState.userLocationUpdateIntervalSeconds,
                tileStatus = uiState.tileBundleStatus,
                tileUpdateProgress = uiState.tileUpdateProgress,
                appVersionName = viewModel.appVersionName,
                supportsOfflineTileManagement = viewModel.supportsOfflineTileManagement,
                supportsInAppUpdate = viewModel.supportsInAppUpdate,
                appUpdateState = uiState.appUpdateState,
                onSelectThemeMode = viewModel::setThemeMode,
                onToggleBus = viewModel::setBusEnabled,
                onToggleAllBusStops = viewModel::setAllBusStopsEnabled,
                onToggleMetro = viewModel::setMetroEnabled,
                onToggleYouBike = viewModel::setYouBikeEnabled,
                onToggle3dBuildings = viewModel::set3dBuildingsEnabled,
                onSelectBuildingOpacityPercent = viewModel::setBuilding3dOpacityPercent,
                onSelectBuildingHeightScalePercent = viewModel::setBuilding3dHeightScalePercent,
                onSelectUserLocationIntervalSeconds = viewModel::setUserLocationUpdateIntervalSeconds,
                onStartManualTileUpdate = viewModel::startManualTileUpdate,
                onCancelTileUpdate = viewModel::cancelManualTileUpdate,
                onDeleteOfflineMap = viewModel::deleteOfflineMap,
                onClearStreamedTileCache = viewModel::clearStreamedTileCache,
                onCheckForUpdate = { viewModel.checkForAppUpdate(isUserInitiated = true) },
                onOpenUpdateDialog = viewModel::openAppUpdateDialog,
                onNavigateBack = viewModel::closeSettings,
            )
        }

        AnimatedVisibility(
            visible = uiState.isArrivalHistoryOpen,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it }),
            modifier = Modifier.fillMaxSize(),
        ) {
            ArrivalHistoryScreen(
                state = uiState.arrivalHistory,
                allStops = uiState.allStops,
                liveBuses = uiState.buses,
                pinnedBusIds = uiState.pinnedBusIds,
                favoriteGroups = uiState.favoriteGroups,
                onSelectMode = viewModel::selectArrivalHistoryMode,
                onQueryChange = viewModel::updateArrivalHistoryQuery,
                onSelectBus = viewModel::selectArrivalHistoryBus,
                onSelectStation = viewModel::selectArrivalHistoryStation,
                onClearTarget = viewModel::clearArrivalHistoryTarget,
                onSelectDayIndex = viewModel::selectArrivalHistoryDayIndex,
                onSelectClusterCode = viewModel::selectArrivalHistoryClusterCode,
                onSelectRouteFilter = viewModel::selectArrivalHistoryRouteFilter,
                onLoadMore = viewModel::loadMoreArrivalHistory,
                onRefresh = viewModel::refreshArrivalHistory,
                onRetryBusSuggestions = viewModel::retryArrivalHistoryBusSuggestions,
                onNavigateBack = viewModel::closeArrivalHistory,
            )
        }

        if (uiState.appUpdateState.showDialog) {
            AppUpdateDialog(
                updateState = uiState.appUpdateState,
                currentVersionName = viewModel.appVersionName,
                onStartDownload = viewModel::startAppUpdateDownload,
                onCancelDownload = viewModel::cancelAppUpdateDownload,
                onOpenInstallPermissionSettings = viewModel::openInstallPermissionSettings,
                onRetryInstall = viewModel::retryInstallDownloadedApk,
                onOpenReleasePage = viewModel::openAppUpdateReleasePage,
                onDismiss = viewModel::dismissAppUpdateDialog,
            )
        }

        uiState.favoritePickerItem?.let { pickerItem ->
            FavoriteGroupPickerDialog(
                item = pickerItem,
                groups = uiState.favoriteGroups,
                onToggleInGroup = viewModel::toggleItemInFavoriteGroup,
                onCreateGroupAndAdd = { name, item ->
                    val newGroupId = viewModel.createFavoriteGroup(name)
                    if (newGroupId != null) {
                        viewModel.toggleItemInFavoriteGroup(newGroupId, item)
                    }
                },
                onDismiss = viewModel::closeFavoritePicker,
            )
        }

        if (showAttributionDialog) {
            AttributionAndLicensesDialog(
                appVersionName = viewModel.appVersionName,
                onDismiss = { showAttributionDialog = false },
            )
        }
    }
}
