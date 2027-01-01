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
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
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
import com.example.taipeibus.ui.theme.BusBadgeOrange
import com.example.taipeibus.ui.theme.BusFilterOrange
import com.example.taipeibus.ui.theme.BusSameLineAmberBg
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
import taipeibus.composeapp.generated.resources.stop_filter_passing_active_label
import taipeibus.composeapp.generated.resources.stop_filter_passing_button
import taipeibus.composeapp.generated.resources.stop_filter_passing_empty
import taipeibus.composeapp.generated.resources.stop_filter_passing_stops_away
import taipeibus.composeapp.generated.resources.stop_filter_passing_via_stop
import taipeibus.composeapp.generated.resources.stop_info_cluster_tab_format
import taipeibus.composeapp.generated.resources.stop_info_cluster_tab_with_hint
import taipeibus.composeapp.generated.resources.stop_info_empty_routes
import taipeibus.composeapp.generated.resources.stop_info_routes_header
import taipeibus.composeapp.generated.resources.stop_info_routes_header_filtered
import taipeibus.composeapp.generated.resources.stop_info_subtitle_active_buses
import taipeibus.composeapp.generated.resources.stop_info_subtitle_routes_count
import taipeibus.composeapp.generated.resources.stop_info_subtitle_routes_filtered_count
import taipeibus.composeapp.generated.resources.stop_sort_by_eta_button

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
        headerFixedReserveHeight = if (hasMultipleClusters) 152.dp else 110.dp,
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
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            val directionHint = activeCluster?.directionHint.orEmpty()
            if (directionHint.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = directionHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.height(4.dp))
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Surface(
                    color = if (hasActivePassingFilter) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(
                        text = if (hasActivePassingFilter) {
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
                        },
                        color = if (hasActivePassingFilter) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }

                if (totalServingActiveBusCount > 0) {
                    Surface(
                        color = BusSameLineAmberBg.copy(alpha = 0.20f),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = stringResource(
                                Res.string.stop_info_subtitle_active_buses,
                                totalServingActiveBusCount,
                            ),
                            color = if (isAppInDarkTheme()) BusSameLineAmberDarkText else BusFilterOrange,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        },
        trailingActions = {
            FilledIconButton(
                onClick = onToggleFavoriteStop,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = if (isStopFavorited) {
                        PinnedAccentYellow.copy(alpha = 0.25f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    contentColor = if (isStopFavorited) {
                        PinnedAccentYellow
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                ),
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    imageVector = if (isStopFavorited) AppIcons.Star else AppIcons.StarBorder,
                    contentDescription = stringResource(
                        if (isStopFavorited) Res.string.cd_unfavorite_stop else Res.string.cd_favorite_stop,
                    ),
                    modifier = Modifier.size(18.dp),
                )
            }

            FilledIconButton(
                onClick = onOpenHistory,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    imageVector = AppIcons.History,
                    contentDescription = stringResource(Res.string.cd_stop_arrival_history),
                    modifier = Modifier.size(18.dp),
                )
            }
        },
        expandableSection = { sectionModifier, _ ->
            Column(
                modifier = sectionModifier,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = if (hasActivePassingFilter) {
                                stringResource(
                                    Res.string.stop_info_routes_header_filtered,
                                    passingStopFilter.trim(),
                                    filteredRoutes.size,
                                    allClusterRoutes.size,
                                )
                            } else {
                                stringResource(
                                    Res.string.stop_info_routes_header,
                                    allClusterRoutes.size,
                                )
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (hasActivePassingFilter) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )

                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(12.dp),
                                strokeWidth = 1.5.dp,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (hasActivePassingFilter) {
                            Surface(
                                onClick = onClearPassingStopFilter,
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(
                                        horizontal = 6.dp,
                                        vertical = 4.dp,
                                    ),
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Close,
                                        contentDescription = stringResource(Res.string.cd_clear_passing_stop_filter),
                                        modifier = Modifier.size(12.dp),
                                    )
                                }
                            }
                        }

                        Surface(
                            onClick = onOpenPassingStopFilterSearch,
                            shape = RoundedCornerShape(10.dp),
                            color = if (hasActivePassingFilter) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                            contentColor = if (hasActivePassingFilter) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.widthIn(max = 124.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Icon(
                                    imageVector = AppIcons.Search,
                                    contentDescription = stringResource(Res.string.stop_filter_passing_button),
                                    modifier = Modifier.size(12.dp),
                                )
                                Text(
                                    text = if (hasActivePassingFilter) {
                                        stringResource(
                                            Res.string.stop_filter_passing_active_label,
                                            passingStopFilter.trim(),
                                        )
                                    } else {
                                        stringResource(Res.string.stop_filter_passing_button)
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (hasActivePassingFilter) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Surface(
                            onClick = { isSortingByEta = !isSortingByEta },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSortingByEta) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                            contentColor = if (isSortingByEta) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Icon(
                                    imageVector = AppIcons.Schedule,
                                    contentDescription = stringResource(
                                        if (isSortingByEta) {
                                            Res.string.cd_disable_sort_by_eta
                                        } else {
                                            Res.string.cd_enable_sort_by_eta
                                        },
                                    ),
                                    modifier = Modifier.size(12.dp),
                                )
                                Text(
                                    text = stringResource(Res.string.stop_sort_by_eta_button),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isSortingByEta) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                    thickness = 0.5.dp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                )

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
                    .padding(vertical = 8.dp),
            )
        } else {
            Spacer(modifier = Modifier.height(4.dp))
        }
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
                modifier = Modifier.height(38.dp),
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
