package com.example.taipeibus.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.taipeibus.data.SelectedStopGroupOverlay
import com.example.taipeibus.platform.PlatformBackHandler
import com.example.taipeibus.platform.PlatformMapCanvas
import com.example.taipeibus.platform.rememberLocationPermissionRequester
import com.example.taipeibus.platform.webOverlayHitTarget
import com.example.taipeibus.ui.bus.BusLineDrawer
import com.example.taipeibus.ui.bus.BusStopInfoSheet
import com.example.taipeibus.ui.bus.SelectedBusInfoCard
import com.example.taipeibus.ui.components.LocalIsDesktopLayout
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

    PlatformBackHandler(enabled = uiState.canNavigateBack) {
        viewModel.navigateBack()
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

    Box(modifier = modifier.fillMaxSize()) {
        PlatformMapCanvas(
            uiState = uiState,
            viewModel = viewModel,
            onMapInteracted = {},
            modifier = Modifier.fillMaxSize(),
        )

        TopRightIconButtonsRow(
            isBusEnabled = uiState.isBusEnabled,
            isMetroEnabled = uiState.isMetroEnabled,
            isFollowingUser = uiState.isFollowingUser,
            isYouBikeEnabled = uiState.isYouBikeEnabled,
            is3dMode = uiState.is3dMode,
            isRefreshing = uiState.isRefreshing,
            onOpenSearch = viewModel::openSearch,
            onToggleBus = viewModel::toggleBusEnabled,
            onToggleMetro = viewModel::toggleMetroEnabled,
            onLocationClick = {
                if (uiState.hasLocationPermission) {
                    viewModel.toggleFollowUserLocation()
                } else {
                    requestLocationPermission()
                }
            },
            onToggleYouBike = viewModel::toggleYouBikeEnabled,
            onToggle3d = viewModel::toggle3dMode,
            onRefresh = viewModel::refreshNow,
            onOpenSettings = viewModel::openSettings,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = statusBarTop + 10.dp, end = 12.dp, start = 12.dp),
        )

        MapTopBannersColumn(
            isFilteringSelectedLineOnly = uiState.isFilteringSelectedLineOnly,
            activeRouteName = uiState.activeRouteName,
            sameLineBusCount = uiState.sameLineBusCount,
            pinnedLineKeys = uiState.pinnedLineKeys,
            pinnedLineNames = uiState.pinnedLineNames,
            activeLineKey = uiState.activeLineKey,
            pinnedBusIds = uiState.pinnedBusIds,
            busesById = if (uiState.pinnedBusIds.isEmpty()) emptyMap() else uiState.busesById,
            selectedBusId = uiState.selectedBus?.busId,
            onDisableFilterSelectedLineOnly = viewModel::disableFilterSelectedLineOnly,
            onSelectPinnedLine = viewModel::selectPinnedLineFromTopBar,
            onUnpinLine = viewModel::togglePinLine,
            onSelectPinnedBus = viewModel::selectPinnedBusFromTopBar,
            onUnpinBus = viewModel::togglePinBus,
            onClearAllPinned = viewModel::clearAllPinnedBuses,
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
                        val isLinePinned =
                            uiState.pinnedLineKeys.contains(selectedRoute.bus.lineKey)
                        BusLineDrawer(
                            routeSelection = selectedRoute,
                            allRoutes = uiState.allRoutes,
                            sameLineBusCount = uiState.sameLineBusCount,
                            isFilteringSelectedLineOnly = uiState.isFilteringSelectedLineOnly,
                            isLinePinned = isLinePinned,
                            stopEtas = uiState.selectedRouteEtas,
                            selectedStopId = uiState.selectedStopId,
                            isRouteLoading = uiState.isRouteLoading,
                            onToggleFilterSelectedLineOnly = viewModel::toggleFilterSelectedLineOnly,
                            onTogglePinLine = viewModel::togglePinActiveLine,
                            onSelectDirection = viewModel::selectRouteDirection,
                            onSelectStop = viewModel::onStopItemClicked,
                            onViewedStopChanged = viewModel::onViewedRouteStopChanged,
                            onFitRoute = { viewModel.fitRouteOnMap(selectedRoute) },
                            onDismiss = { viewModel.clearSelectedBus() },
                        )
                    }
                }

                is MapSelectionState.BusSelected -> {
                    val selectedBus = sel.bus
                    val isPinned = !selectedBus.isInactiveRoutePlaceholder &&
                        uiState.pinnedBusIds.contains(selectedBus.busId)
                    SelectedBusInfoCard(
                        bus = selectedBus,
                        routeOverlay = sel.routeOverlay,
                        sameLineBusCount = uiState.sameLineBusCount,
                        isFilteringSelectedLineOnly = uiState.isFilteringSelectedLineOnly,
                        isPinned = isPinned,
                        isFollowingBus = uiState.followingBusId == selectedBus.busId,
                        stopEtas = uiState.selectedRouteEtas,
                        selectedStopId = uiState.selectedStopId,
                        isRouteLoading = uiState.isRouteLoading,
                        onToggleFilterSelectedLineOnly = viewModel::toggleFilterSelectedLineOnly,
                        onTogglePin = {
                            if (!selectedBus.isInactiveRoutePlaceholder) {
                                viewModel.togglePinBus(selectedBus.busId)
                            }
                        },
                        onToggleFollowBus = viewModel::toggleFollowSelectedBus,
                        onSelectStop = viewModel::onStopItemClicked,
                        onViewedStopChanged = viewModel::onViewedRouteStopChanged,
                        onOpenRouteDrawer = { viewModel.selectActiveRouteLine(fromBusCard = true) },
                        onDismiss = { viewModel.clearSelectedBus() },
                    )
                }

                is MapSelectionState.StopSelected -> {
                    val stopGroup =
                        sel.stopGroupOverlay ?: SelectedStopGroupOverlay(
                            stopNameZh = sel.stopNameZh,
                            clusters = emptyList(),
                            selectedClusterCode = "A",
                        )
                    BusStopInfoSheet(
                        stopGroupOverlay = stopGroup,
                        stopEtas = uiState.selectedRouteEtas,
                        activeBusCountsByLineDirection = uiState.activeStopBusCountsByLineDirection,
                        totalServingActiveBusCount = uiState.totalServingActiveBusCount,
                        pinnedLineKeys = uiState.pinnedLineKeys,
                        isFilteringSelectedLineOnly = uiState.isFilteringSelectedLineOnly,
                        isLoading = uiState.isRouteLoading,
                        onSelectCluster = viewModel::selectStopCluster,
                        onSelectRouteFromStop = viewModel::selectRouteFromStop,
                        onToggleFilterSelectedLineOnly = viewModel::toggleFilterSelectedLineOnly,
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
                onSelectThemeMode = viewModel::setThemeMode,
                onToggleBus = viewModel::setBusEnabled,
                onToggleMetro = viewModel::setMetroEnabled,
                onToggleYouBike = viewModel::setYouBikeEnabled,
                onToggle3dBuildings = viewModel::set3dBuildingsEnabled,
                onSelectBuildingOpacityPercent = viewModel::setBuilding3dOpacityPercent,
                onSelectBuildingHeightScalePercent = viewModel::setBuilding3dHeightScalePercent,
                onSelectUserLocationIntervalSeconds = viewModel::setUserLocationUpdateIntervalSeconds,
                onStartManualTileUpdate = viewModel::startManualTileUpdate,
                onCancelTileUpdate = viewModel::cancelManualTileUpdate,
                onRestoreBundledTiles = viewModel::restoreBundledTiles,
                onNavigateBack = viewModel::closeSettings,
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
