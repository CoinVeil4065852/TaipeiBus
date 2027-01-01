package com.example.taipeibus.ui.bus

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.taipeibus.data.SelectedStopGroupOverlay
import com.example.taipeibus.data.StopEtaInfo
import com.example.taipeibus.data.StopLocationCluster
import com.example.taipeibus.data.StopRouteEntry
import com.example.taipeibus.data.etaSortRankSeconds
import com.example.taipeibus.ui.AppIcons
import com.example.taipeibus.ui.components.BaseMapBottomDrawer
import com.example.taipeibus.ui.components.MapBottomDrawerDetent
import com.example.taipeibus.ui.components.SheetActionChip
import com.example.taipeibus.ui.theme.BusBadgeOrange
import com.example.taipeibus.ui.theme.BusFilterOrange
import com.example.taipeibus.ui.theme.BusSameLineAmberDarkText
import com.example.taipeibus.ui.theme.DirectionTabInactiveDark
import com.example.taipeibus.ui.theme.DirectionTabInactiveLight
import com.example.taipeibus.ui.theme.PinnedAccentYellow
import com.example.taipeibus.ui.theme.PinnedPurple
import com.example.taipeibus.ui.theme.isAppInDarkTheme
import org.jetbrains.compose.resources.stringResource
import taipeibus.composeapp.generated.resources.Res
import taipeibus.composeapp.generated.resources.bus_direction_inbound
import taipeibus.composeapp.generated.resources.bus_direction_outbound
import taipeibus.composeapp.generated.resources.bus_direction_to
import taipeibus.composeapp.generated.resources.cd_clear_passing_stop_filter
import taipeibus.composeapp.generated.resources.cd_disable_sort_by_eta
import taipeibus.composeapp.generated.resources.cd_enable_sort_by_eta
import taipeibus.composeapp.generated.resources.cd_favorite_stop
import taipeibus.composeapp.generated.resources.cd_stop_arrival_history
import taipeibus.composeapp.generated.resources.cd_unfavorite_stop
import taipeibus.composeapp.generated.resources.route_stops_loading
import taipeibus.composeapp.generated.resources.search_line_active_count
import taipeibus.composeapp.generated.resources.sheet_action_favorite
import taipeibus.composeapp.generated.resources.sheet_action_favorited
import taipeibus.composeapp.generated.resources.sheet_action_history
import taipeibus.composeapp.generated.resources.stop_filter_passing_active_label
import taipeibus.composeapp.generated.resources.stop_filter_passing_button
import taipeibus.composeapp.generated.resources.stop_filter_passing_empty
import taipeibus.composeapp.generated.resources.stop_filter_passing_short
import taipeibus.composeapp.generated.resources.stop_filter_passing_stops_away
import taipeibus.composeapp.generated.resources.stop_filter_passing_via_stop
import taipeibus.composeapp.generated.resources.stop_info_cluster_tab_format
import taipeibus.composeapp.generated.resources.stop_info_cluster_tab_with_hint
import taipeibus.composeapp.generated.resources.stop_info_empty_routes
import taipeibus.composeapp.generated.resources.stop_info_subtitle_active_buses
import taipeibus.composeapp.generated.resources.stop_info_subtitle_routes_count
import taipeibus.composeapp.generated.resources.stop_info_subtitle_routes_filtered_count
import taipeibus.composeapp.generated.resources.stop_sort_by_eta_short

@Composable
fun BusStopInfoSheet(
    stopGroupOverlay: SelectedStopGroupOverlay,
    stopEtas: Map<Int, StopEtaInfo>,
    activeBusCountsByLineDirection: Map<Pair<String, String>, Int>,
    totalServingActiveBusCount: Int,
    pinnedLineKeys: Set<String>,
    isStopFavorited: Boolean,
    isLoading: Boolean,
    onSelectCluster: (String) -> Unit,
    onSelectRouteFromStop: (StopRouteEntry) -> Unit,
    onToggleFavoriteStop: () -> Unit,
    onOpenHistory: () -> Unit = {},
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    passingStopFilter: String? = null,
    onOpenPassingStopFilterSearch: () -> Unit = {},
    onClearPassingStopFilter: () -> Unit = {},
) {
    var isSortingByEta by rememberSaveable { mutableStateOf(false) }
    val activeCluster = stopGroupOverlay.activeCluster
    val allClusterRoutes = activeCluster?.routes.orEmpty()
    val filteredRoutes = remember(activeCluster, passingStopFilter) {
        activeCluster?.filteredRoutes(passingStopFilter).orEmpty()
    }
    val displayedRoutes = remember(
        filteredRoutes,
        isSortingByEta,
        stopEtas,
        activeBusCountsByLineDirection,
        passingStopFilter,
    ) {
        if (!isSortingByEta) {
            filteredRoutes
        } else {
            filteredRoutes.sortedWith(
                compareBy<StopRouteEntry> { stopEtas[it.stopId].etaSortRankSeconds() }
                    .thenByDescending {
                        activeBusCountsByLineDirection[it.lineKey to it.goBack] ?: 0
                    }
                    .thenBy {
                        if (!passingStopFilter.isNullOrBlank()) {
                            it.resolveMatchedPassingStop(passingStopFilter)?.second ?: Int.MAX_VALUE
                        } else {
                            0
                        }
                    }
                    .thenBy { it.routeName.length }
                    .thenBy { it.routeName }
                    .thenBy { it.goBack },
            )
        }
    }
    val hasActivePassingFilter = !passingStopFilter.isNullOrBlank()
    val routesListState = rememberLazyListState()
    val hasMultipleClusters = stopGroupOverlay.clusters.size > 1

    LaunchedEffect(isSortingByEta, passingStopFilter, stopGroupOverlay.selectedClusterCode) {
        if (displayedRoutes.isNotEmpty()) {
            routesListState.scrollToItem(0)
        }
    }

    BaseMapBottomDrawer(
        onDismiss = onDismiss,
        expandable = true,
        initialDetent = MapBottomDrawerDetent.FOUR_STOPS,
        fourStopsSectionHeight = 250.dp,
        headerFixedReserveHeight = if (hasMultipleClusters) 152.dp else 114.dp,
        elevation = 16.dp,
        modifier = modifier,
        leadingBadge = {
            StopClusterBadge(
                code = activeCluster?.code ?: "A",
                showCode = hasMultipleClusters,
            )
        },
        titleContent = {
            Text(
                text = stopGroupOverlay.stopNameZh,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            val directionHint = activeCluster?.directionHint.orEmpty()
            if (directionHint.isNotBlank()) {
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = directionHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.height(2.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                val routesSummary = if (hasActivePassingFilter) {
                    stringResource(
                        Res.string.stop_info_subtitle_routes_filtered_count,
                        filteredRoutes.size,
                        allClusterRoutes.size,
                    )
                } else {
                    stringResource(
                        Res.string.stop_info_subtitle_routes_count,
                        allClusterRoutes.size,
                    )
                }
                Text(
                    text = routesSummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (hasActivePassingFilter) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    fontWeight = if (hasActivePassingFilter) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (totalServingActiveBusCount > 0) {
                    Text(
                        text = "·",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(
                            Res.string.stop_info_subtitle_active_buses,
                            totalServingActiveBusCount,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isAppInDarkTheme()) BusSameLineAmberDarkText else BusFilterOrange,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(11.dp),
                        strokeWidth = 1.5.dp,
                    )
                }
            }
        },
        expandableSection = { sectionModifier, _ ->
            Column(modifier = sectionModifier) {
                if (displayedRoutes.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = when {
                                isLoading -> stringResource(Res.string.route_stops_loading)
                                hasActivePassingFilter -> stringResource(
                                    Res.string.stop_filter_passing_empty,
                                    passingStopFilter.trim(),
                                )
                                else -> stringResource(Res.string.stop_info_empty_routes)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    LazyColumn(
                        state = routesListState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(
                            items = displayedRoutes,
                            key = { "${it.mainRouteId}_${it.goBack}_${it.stopId}" },
                            contentType = { "stop_route_entry" },
                        ) { entry ->
                            val activeCount =
                                activeBusCountsByLineDirection[entry.lineKey to entry.goBack]
                                    ?: 0
                            val isPinned = pinnedLineKeys.contains(entry.lineKey)
                            val matchedPassingStop = if (hasActivePassingFilter) {
                                entry.resolveMatchedPassingStop(passingStopFilter)
                            } else {
                                null
                            }
                            StopRouteRowItem(
                                entry = entry,
                                etaInfo = stopEtas[entry.stopId],
                                activeBusCount = activeCount,
                                isLinePinned = isPinned,
                                matchedPassingStop = matchedPassingStop,
                                onClick = { onSelectRouteFromStop(entry) },
                            )
                        }
                    }
                }
            }
        },
    ) {
        if (hasMultipleClusters) {
            StopClusterTabsRow(
                clusters = stopGroupOverlay.clusters,
                selectedClusterCode = stopGroupOverlay.selectedClusterCode,
                passingStopFilter = passingStopFilter,
                onSelectCluster = onSelectCluster,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 4.dp),
            )
        }

        // Single compact unified action & filter bar
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
            SheetActionChip(
                label = stringResource(
                    if (isStopFavorited) Res.string.sheet_action_favorited else Res.string.sheet_action_favorite,
                ),
                icon = if (isStopFavorited) AppIcons.Star else AppIcons.StarBorder,
                contentDescription = stringResource(
                    if (isStopFavorited) Res.string.cd_unfavorite_stop else Res.string.cd_favorite_stop,
                ),
                isActive = isStopFavorited,
                containerColor = if (isStopFavorited) {
                    PinnedAccentYellow.copy(alpha = 0.20f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                contentColor = if (isStopFavorited) {
                    PinnedAccentYellow
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                onClick = onToggleFavoriteStop,
            )

            SheetActionChip(
                label = stringResource(Res.string.sheet_action_history),
                icon = AppIcons.History,
                contentDescription = stringResource(Res.string.cd_stop_arrival_history),
                onClick = onOpenHistory,
            )

            SheetActionChip(
                label = if (hasActivePassingFilter) {
                    stringResource(
                        Res.string.stop_filter_passing_active_label,
                        passingStopFilter.trim(),
                    )
                } else {
                    stringResource(Res.string.stop_filter_passing_short)
                },
                icon = AppIcons.Search,
                contentDescription = stringResource(Res.string.stop_filter_passing_button),
                isActive = hasActivePassingFilter,
                containerColor = if (hasActivePassingFilter) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                contentColor = if (hasActivePassingFilter) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                border = null,
                trailingClearDescription = stringResource(Res.string.cd_clear_passing_stop_filter),
                onTrailingClearClick = if (hasActivePassingFilter) onClearPassingStopFilter else null,
                onClick = onOpenPassingStopFilterSearch,
                modifier = if (hasActivePassingFilter) Modifier.widthIn(max = 128.dp) else Modifier,
            )

            SheetActionChip(
                label = stringResource(Res.string.stop_sort_by_eta_short),
                icon = AppIcons.Schedule,
                contentDescription = stringResource(
                    if (isSortingByEta) {
                        Res.string.cd_disable_sort_by_eta
                    } else {
                        Res.string.cd_enable_sort_by_eta
                    },
                ),
                isActive = isSortingByEta,
                containerColor = if (isSortingByEta) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                contentColor = if (isSortingByEta) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                border = null,
                onClick = { isSortingByEta = !isSortingByEta },
            )
        }

        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
            thickness = 0.5.dp,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}

@Composable
private fun StopClusterBadge(
    code: String,
    showCode: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.primary,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.size(width = 48.dp, height = 42.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (showCode) {
                Text(
                    text = code,
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                )
            } else {
                Icon(
                    imageVector = AppIcons.DirectionsBus,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun StopClusterTabsRow(
    clusters: List<StopLocationCluster>,
    selectedClusterCode: String,
    passingStopFilter: String?,
    onSelectCluster: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = isAppInDarkTheme()
    val hasFilter = !passingStopFilter.isNullOrBlank()
    LazyRow(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(
            items = clusters,
            key = { it.code },
        ) { cluster ->
            val isSelected = cluster.code == selectedClusterCode
            val routeCount = if (hasFilter) {
                cluster.filteredRoutes(passingStopFilter).size
            } else {
                cluster.routes.size
            }
            val label = if (cluster.directionHint.isNotBlank()) {
                stringResource(
                    Res.string.stop_info_cluster_tab_with_hint,
                    stringResource(
                        Res.string.stop_info_cluster_tab_format,
                        cluster.code,
                        routeCount,
                    ),
                    cluster.directionHint,
                )
            } else {
                stringResource(
                    Res.string.stop_info_cluster_tab_format,
                    cluster.code,
                    routeCount,
                )
            }

            Surface(
                onClick = { onSelectCluster(cluster.code) },
                shape = RoundedCornerShape(10.dp),
                color = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    if (isDark) DirectionTabInactiveDark else DirectionTabInactiveLight
                },
                contentColor = if (isSelected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                border = if (isSelected) {
                    null
                } else {
                    BorderStroke(
                        0.5.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                },
                modifier = Modifier.height(34.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 12.dp),
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun StopRouteRowItem(
    entry: StopRouteEntry,
    etaInfo: StopEtaInfo?,
    activeBusCount: Int,
    isLinePinned: Boolean,
    matchedPassingStop: Pair<String, Int?>? = null,
    onClick: () -> Unit,
) {
    val destText = if (entry.goBack == "1") {
        entry.departureZh.takeIf { it.isNotBlank() }?.let {
            stringResource(Res.string.bus_direction_to, it)
        } ?: stringResource(Res.string.bus_direction_inbound)
    } else {
        entry.destinationZh.takeIf { it.isNotBlank() }?.let {
            stringResource(Res.string.bus_direction_to, it)
        } ?: stringResource(Res.string.bus_direction_outbound)
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            RouteNameBadge(
                routeName = entry.routeName,
                containerColor = if (isLinePinned) PinnedPurple else BusBadgeOrange,
            )

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = destText,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (activeBusCount > 0 || matchedPassingStop != null) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (matchedPassingStop != null) {
                            val (stopName, stopsAway) = matchedPassingStop
                            val viaLabel = if (stopsAway != null && stopsAway > 0) {
                                stringResource(
                                    Res.string.stop_filter_passing_stops_away,
                                    stopsAway,
                                    stopName,
                                )
                            } else {
                                stringResource(
                                    Res.string.stop_filter_passing_via_stop,
                                    stopName,
                                )
                            }
                            Text(
                                text = viaLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (activeBusCount > 0) {
                            Text(
                                text = stringResource(
                                    Res.string.search_line_active_count,
                                    activeBusCount,
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isAppInDarkTheme()) BusSameLineAmberDarkText else BusFilterOrange,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            StopEtaBadge(etaInfo = etaInfo)
        }
    }
}
