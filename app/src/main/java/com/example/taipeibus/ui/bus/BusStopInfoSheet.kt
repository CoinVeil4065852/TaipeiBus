package com.example.taipeibus.ui.bus

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.taipeibus.R
import com.example.taipeibus.data.EtaStatusCategory
import com.example.taipeibus.data.SelectedStopGroupOverlay
import com.example.taipeibus.data.StopEtaInfo
import com.example.taipeibus.data.StopLocationCluster
import com.example.taipeibus.data.StopRouteEntry
import com.example.taipeibus.ui.AppIcons
import com.example.taipeibus.ui.components.BaseMapBottomDrawer
import com.example.taipeibus.ui.components.MapBottomDrawerDetent
import com.example.taipeibus.ui.theme.BusBadgeOrange
import com.example.taipeibus.ui.theme.BusFilterOrange
import com.example.taipeibus.ui.theme.BusSameLineAmberBg
import com.example.taipeibus.ui.theme.BusSameLineAmberDarkText
import com.example.taipeibus.ui.theme.DirectionTabInactiveDark
import com.example.taipeibus.ui.theme.DirectionTabInactiveLight
import com.example.taipeibus.ui.theme.EtaArrivingRed
import com.example.taipeibus.ui.theme.EtaMinutesBgDark
import com.example.taipeibus.ui.theme.EtaMinutesBgLight
import com.example.taipeibus.ui.theme.EtaMinutesTextDark
import com.example.taipeibus.ui.theme.EtaMinutesTextLight
import com.example.taipeibus.ui.theme.EtaSoonOrange
import com.example.taipeibus.ui.theme.PinnedPurple
import com.example.taipeibus.ui.theme.isAppInDarkTheme
import com.example.taipeibus.ui.util.displayText

@Composable
fun BusStopInfoSheet(
    stopGroupOverlay: SelectedStopGroupOverlay,
    stopEtas: Map<Int, StopEtaInfo>,
    activeBusCountsByLineDirection: Map<Pair<String, String>, Int>,
    totalServingActiveBusCount: Int,
    pinnedLineKeys: Set<String>,
    isFilteringSelectedLineOnly: Boolean,
    isLoading: Boolean,
    onSelectCluster: (String) -> Unit,
    onSelectRouteFromStop: (StopRouteEntry) -> Unit,
    onToggleFilterSelectedLineOnly: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeCluster = stopGroupOverlay.activeCluster
    val routes = activeCluster?.routes.orEmpty()
    val routesListState = rememberLazyListState()
    val hasMultipleClusters = stopGroupOverlay.clusters.size > 1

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
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(
                        text = stringResource(
                            R.string.stop_info_subtitle_routes_count,
                            routes.size
                        ),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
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
                                R.string.stop_info_subtitle_active_buses,
                                totalServingActiveBusCount,
                            ),
                            color = if (isAppInDarkTheme()) BusSameLineAmberDarkText else BusFilterOrange,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        },
        trailingActions = {
            FilledIconButton(
                onClick = onToggleFilterSelectedLineOnly,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = if (isFilteringSelectedLineOnly) {
                        BusFilterOrange
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    contentColor = if (isFilteringSelectedLineOnly) {
                        Color.White
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                ),
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    imageVector = AppIcons.FilterAlt,
                    contentDescription = stringResource(
                        if (isFilteringSelectedLineOnly) {
                            R.string.cd_disable_filter_line_only
                        } else {
                            R.string.cd_enable_filter_line_only
                        },
                    ),
                    modifier = Modifier.size(17.dp),
                )
            }
        },
        expandableSection = { sectionHeight, _ ->
            if (sectionHeight > 1.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(sectionHeight)
                        .clipToBounds(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.stop_info_routes_header, routes.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (isLoading) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(12.dp),
                                    strokeWidth = 1.5.dp,
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.loading_short),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                    )

                    if (routes.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(
                                    if (isLoading) R.string.route_stops_loading else R.string.stop_info_empty_routes,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                                items = routes,
                                key = { "${it.mainRouteId}_${it.goBack}_${it.stopId}" },
                                contentType = { "stop_route_entry" },
                            ) { entry ->
                                val activeCount =
                                    activeBusCountsByLineDirection[entry.lineKey to entry.goBack]
                                        ?: 0
                                val isPinned = pinnedLineKeys.contains(entry.lineKey)
                                StopRouteRowItem(
                                    entry = entry,
                                    etaInfo = stopEtas[entry.stopId],
                                    activeBusCount = activeCount,
                                    isLinePinned = isPinned,
                                    onClick = { onSelectRouteFromStop(entry) },
                                )
                            }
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
    onSelectCluster: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = isAppInDarkTheme()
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
            val label = if (cluster.directionHint.isNotBlank()) {
                stringResource(
                    R.string.stop_info_cluster_tab_with_hint,
                    stringResource(
                        R.string.stop_info_cluster_tab_format,
                        cluster.code,
                        cluster.routes.size,
                    ),
                    cluster.directionHint,
                )
            } else {
                stringResource(
                    R.string.stop_info_cluster_tab_format,
                    cluster.code,
                    cluster.routes.size,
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
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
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
    onClick: () -> Unit,
) {
    val destText = if (entry.goBack == "1") {
        entry.departureZh.takeIf { it.isNotBlank() }?.let {
            stringResource(R.string.bus_direction_to, it)
        } ?: stringResource(R.string.bus_direction_inbound)
    } else {
        entry.destinationZh.takeIf { it.isNotBlank() }?.let {
            stringResource(R.string.bus_direction_to, it)
        } ?: stringResource(R.string.bus_direction_outbound)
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
                if (activeBusCount > 0) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.search_line_active_count, activeBusCount),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isAppInDarkTheme()) BusSameLineAmberDarkText else BusFilterOrange,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            StopInfoEtaBadge(etaInfo = etaInfo)
        }
    }
}

@Composable
private fun StopInfoEtaBadge(
    etaInfo: StopEtaInfo?,
) {
    val etaText = etaInfo?.displayText() ?: stringResource(R.string.loading_short)
    val category = etaInfo?.category

    val (bgColor, textColor) = when (category) {
        EtaStatusCategory.ARRIVING -> EtaArrivingRed to Color.White
        EtaStatusCategory.SOON -> EtaSoonOrange to Color.White
        EtaStatusCategory.MINUTES -> {
            if (isAppInDarkTheme()) {
                EtaMinutesBgDark.copy(alpha = 0.25f) to EtaMinutesTextDark
            } else {
                EtaMinutesBgLight to EtaMinutesTextLight
            }
        }

        EtaStatusCategory.INACTIVE, null -> {
            MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
        }
    }

    Surface(
        shape = RoundedCornerShape(6.dp),
        color = bgColor,
        modifier = Modifier.widthIn(min = 60.dp),
    ) {
        Text(
            text = etaText,
            color = textColor,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}
