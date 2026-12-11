package com.example.taipeibus.ui.bus

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.taipeibus.data.BusRouteMeta
import com.example.taipeibus.data.BusStop
import com.example.taipeibus.data.EtaStatusCategory
import com.example.taipeibus.data.SelectedBusRouteOverlay
import com.example.taipeibus.data.StopEtaInfo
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
import com.example.taipeibus.ui.theme.PinnedAccentYellow
import com.example.taipeibus.ui.theme.PinnedPurple
import com.example.taipeibus.ui.theme.isAppInDarkTheme
import com.example.taipeibus.ui.util.displayText
import com.example.taipeibus.ui.util.endpointsLabel
import kotlinx.coroutines.flow.distinctUntilChanged
import org.jetbrains.compose.resources.stringResource
import taipeibus.composeapp.generated.resources.Res
import taipeibus.composeapp.generated.resources.bus_default_route_title
import taipeibus.composeapp.generated.resources.bus_direction_inbound
import taipeibus.composeapp.generated.resources.bus_direction_outbound
import taipeibus.composeapp.generated.resources.bus_direction_to
import taipeibus.composeapp.generated.resources.cd_disable_filter_line_only
import taipeibus.composeapp.generated.resources.cd_enable_filter_line_only
import taipeibus.composeapp.generated.resources.cd_fit_entire_route
import taipeibus.composeapp.generated.resources.cd_pin_line
import taipeibus.composeapp.generated.resources.cd_unpin_line
import taipeibus.composeapp.generated.resources.loading_short
import taipeibus.composeapp.generated.resources.route_stops_empty
import taipeibus.composeapp.generated.resources.route_stops_header_count
import taipeibus.composeapp.generated.resources.route_stops_loading
import taipeibus.composeapp.generated.resources.same_line_bus_count

@Composable
fun BusLineDrawer(
    routeSelection: SelectedBusRouteOverlay,
    allRoutes: List<BusRouteMeta>,
    sameLineBusCount: Int,
    isFilteringSelectedLineOnly: Boolean,
    isLinePinned: Boolean,
    stopEtas: Map<Int, StopEtaInfo>,
    selectedStopId: Int?,
    isRouteLoading: Boolean,
    onToggleFilterSelectedLineOnly: () -> Unit,
    onTogglePinLine: () -> Unit,
    onSelectDirection: (String, BusStop?) -> Unit,
    onSelectStop: (BusStop) -> Unit,
    onViewedStopChanged: (BusStop?) -> Unit = {},
    onFitRoute: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val stopsListState = rememberLazyListState()

    LaunchedEffect(
        routeSelection.bus.lineKey,
        routeSelection.bus.goBack,
        routeSelection.initialScrollStopId,
        routeSelection.stops.firstOrNull()?.id,
        routeSelection.stops.size,
    ) {
        if (selectedStopId != null) return@LaunchedEffect
        val targetId = routeSelection.initialScrollStopId ?: return@LaunchedEffect
        val idx = routeSelection.stops.indexOfFirst { it.id == targetId }
        if (idx >= 0) {
            val scrollTarget = (idx - 1).coerceAtLeast(0)
            stopsListState.scrollToItem(scrollTarget)
        }
    }

    LaunchedEffect(selectedStopId, routeSelection.stops) {
        val targetId = selectedStopId ?: return@LaunchedEffect
        val idx = routeSelection.stops.indexOfFirst { it.id == targetId }
        if (idx >= 0) {
            val scrollTarget = (idx - 1).coerceAtLeast(0)
            stopsListState.animateScrollToItem(scrollTarget)
        }
    }

    val effectiveBus = routeSelection.bus
    val defaultRouteTitle = stringResource(Res.string.bus_default_route_title)
    val headerRouteName = effectiveBus.routeName.ifBlank { defaultRouteTitle }
    val matchingRouteMeta = remember(effectiveBus.routeName, effectiveBus.mainRouteId, allRoutes) {
        allRoutes.firstOrNull { it.id == effectiveBus.mainRouteId || it.nameZh == effectiveBus.routeName }
    }

    val outboundFallback = stringResource(Res.string.bus_direction_outbound)
    val inboundFallback = stringResource(Res.string.bus_direction_inbound)
    val rawGoDest = matchingRouteMeta?.destinationZh?.takeIf { it.isNotBlank() }
        ?: effectiveBus.destinationZh.takeIf { it.isNotBlank() }
    val rawBackDest = matchingRouteMeta?.departureZh?.takeIf { it.isNotBlank() }
        ?: effectiveBus.departureZh.takeIf { it.isNotBlank() }

    val goTabName = if (rawGoDest != null) {
        stringResource(Res.string.bus_direction_to, rawGoDest)
    } else {
        outboundFallback
    }
    val backTabName = if (rawBackDest != null) {
        stringResource(Res.string.bus_direction_to, rawBackDest)
    } else {
        inboundFallback
    }
    val isGoSelected = effectiveBus.goBack != "1"

    BaseMapBottomDrawer(
        onDismiss = onDismiss,
        expandable = true,
        initialDetent = MapBottomDrawerDetent.FOUR_STOPS,
        fourStopsSectionHeight = 250.dp,
        headerFixedReserveHeight = 148.dp,
        autoExpandTriggerKey = selectedStopId,
        elevation = 16.dp,
        modifier = modifier,
        leadingBadge = {
            RouteNameBadge(
                routeName = headerRouteName,
                containerColor = if (isLinePinned) PinnedPurple else BusBadgeOrange,
            )
        },
        titleContent = {
            Text(
                text = if (isGoSelected) goTabName else backTabName,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            val endpoints = matchingRouteMeta?.endpointsLabel() ?: effectiveBus.endpointsLabel()
            if (endpoints.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = endpoints,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (sameLineBusCount > 0) {
                Spacer(modifier = Modifier.height(4.dp))
                Surface(
                    color = BusSameLineAmberBg.copy(alpha = 0.20f),
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(
                        text = stringResource(Res.string.same_line_bus_count, sameLineBusCount),
                        color = if (isAppInDarkTheme()) BusSameLineAmberDarkText else BusFilterOrange,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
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
                            Res.string.cd_disable_filter_line_only
                        } else {
                            Res.string.cd_enable_filter_line_only
                        },
                    ),
                    modifier = Modifier.size(17.dp),
                )
            }

            FilledIconButton(
                onClick = onTogglePinLine,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = if (isLinePinned) {
                        PinnedPurple
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    contentColor = if (isLinePinned) {
                        PinnedAccentYellow
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                ),
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    imageVector = if (isLinePinned) AppIcons.PushPin else AppIcons.PushPinOutlined,
                    contentDescription = stringResource(
                        if (isLinePinned) Res.string.cd_unpin_line else Res.string.cd_pin_line,
                    ),
                    modifier = Modifier.size(17.dp),
                )
            }

            FilledIconButton(
                onClick = onFitRoute,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    imageVector = AppIcons.ZoomOutMap,
                    contentDescription = stringResource(Res.string.cd_fit_entire_route),
                    modifier = Modifier.size(17.dp),
                )
            }
        },
        expandableSection = { sectionModifier, _ ->
            ExpandableRouteStopsListSection(
                stops = routeSelection.stops,
                stopEtas = stopEtas,
                selectedStopId = selectedStopId,
                isRouteLoading = isRouteLoading,
                stopsListState = stopsListState,
                onSelectStop = onSelectStop,
                onViewedStopChanged = onViewedStopChanged,
                initialScrollStopId = routeSelection.initialScrollStopId,
                modifier = sectionModifier,
            )
        },
    ) {
        RouteDirectionTabs(
            goTabName = goTabName,
            backTabName = backTabName,
            isGoSelected = isGoSelected,
            onSelectDirection = { targetGoBack ->
                val viewedStop = resolveCurrentViewedStop(
                    stops = routeSelection.stops,
                    selectedStopId = selectedStopId,
                    initialScrollStopId = routeSelection.initialScrollStopId,
                    listState = stopsListState,
                )
                onSelectDirection(targetGoBack, viewedStop)
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

fun resolveCurrentViewedStop(
    stops: List<BusStop>,
    selectedStopId: Int?,
    initialScrollStopId: Int?,
    listState: LazyListState,
): BusStop? {
    if (stops.isEmpty()) return null
    val visibleItems = listState.layoutInfo.visibleItemsInfo
    if (visibleItems.isNotEmpty()) {
        if (selectedStopId != null) {
            val selectedVisible = visibleItems.firstOrNull { item ->
                stops.getOrNull(item.index)?.id == selectedStopId
            }
            if (selectedVisible != null) {
                return stops.getOrNull(selectedVisible.index)
            }
        }
        val firstItem = visibleItems.first()
        if (firstItem.index == 0 && listState.firstVisibleItemScrollOffset < (firstItem.size / 2).coerceAtLeast(1)) {
            return stops.first()
        }
        if (!listState.canScrollForward) {
            return stops.last()
        }
        val referenceIndex = visibleItems.getOrNull(1)?.index ?: firstItem.index
        return stops.getOrNull(referenceIndex.coerceIn(0, stops.lastIndex))
    }

    if (selectedStopId != null) {
        stops.firstOrNull { it.id == selectedStopId }?.let { return it }
    }
    if (listState.firstVisibleItemIndex > 0) {
        val idx = (listState.firstVisibleItemIndex + 1).coerceIn(0, stops.lastIndex)
        return stops.getOrNull(idx)
    }
    if (initialScrollStopId != null) {
        stops.firstOrNull { it.id == initialScrollStopId }?.let { return it }
    }
    return stops.firstOrNull()
}

@Composable
fun RouteNameBadge(
    routeName: String,
    containerColor: Color,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val fontSize = when {
        routeName.length >= 8 -> 13.sp
        routeName.length >= 5 -> 16.sp
        else -> 20.sp
    }
    val lineHeight = when {
        routeName.length >= 8 -> 16.sp
        routeName.length >= 5 -> 19.sp
        else -> 24.sp
    }
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .widthIn(min = 52.dp, max = 116.dp)
            .clip(RoundedCornerShape(12.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        Text(
            text = routeName,
            color = Color.White,
            fontSize = fontSize,
            lineHeight = lineHeight,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
        )
    }
}

@Composable
fun RouteDirectionTabs(
    goTabName: String,
    backTabName: String,
    isGoSelected: Boolean,
    onSelectDirection: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        DirectionTabButton(
            text = goTabName,
            isSelected = isGoSelected,
            onClick = { onSelectDirection("0") },
            modifier = Modifier.weight(1f),
        )
        DirectionTabButton(
            text = backTabName,
            isSelected = !isGoSelected,
            onClick = { onSelectDirection("1") },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
fun ExpandableRouteStopsListSection(
    stops: List<BusStop>,
    stopEtas: Map<Int, StopEtaInfo>,
    selectedStopId: Int?,
    isRouteLoading: Boolean,
    stopsListState: LazyListState,
    onSelectStop: (BusStop) -> Unit,
    onViewedStopChanged: (BusStop?) -> Unit = {},
    initialScrollStopId: Int? = null,
    modifier: Modifier = Modifier,
) {
    val currentOnViewedStopChanged by rememberUpdatedState(onViewedStopChanged)
    LaunchedEffect(stops, selectedStopId, initialScrollStopId, stopsListState) {
        snapshotFlow {
            resolveCurrentViewedStop(
                stops = stops,
                selectedStopId = selectedStopId,
                initialScrollStopId = initialScrollStopId,
                listState = stopsListState,
            )
        }
            .distinctUntilChanged { a, b -> a?.id == b?.id && a?.seqNo == b?.seqNo }
            .collect { stop ->
                currentOnViewedStopChanged(stop)
            }
    }

    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(Res.string.route_stops_header_count, stops.size),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
            )
            if (isRouteLoading) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(12.dp),
                        strokeWidth = 1.5.dp,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(Res.string.loading_short),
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

        if (stops.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(
                        if (isRouteLoading) Res.string.route_stops_loading else Res.string.route_stops_empty,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                state = stopsListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            ) {
                itemsIndexed(
                    items = stops,
                    key = { _, stop ->
                        (stop.id.toLong() shl 32) or (stop.seqNo.toLong() and 0xFFFFFFFFL)
                    },
                    contentType = { _, _ -> "vertical_route_stop" },
                ) { index, stop ->
                    StopVerticalTimelineItem(
                        stop = stop,
                        etaInfo = stopEtas[stop.id],
                        isSelected = stop.id == selectedStopId,
                        isFirst = index == 0,
                        isLast = index == stops.lastIndex,
                        onClick = { onSelectStop(stop) },
                    )
                }
            }
        }
    }
}

@Composable
private fun DirectionTabButton(
    text: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = isAppInDarkTheme()
    Surface(
        onClick = onClick,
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
            BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        },
        modifier = modifier.height(38.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 8.dp),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun StopVerticalTimelineItem(
    stop: BusStop,
    etaInfo: StopEtaInfo?,
    isSelected: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit,
) {
    val isArriving = etaInfo?.category == EtaStatusCategory.ARRIVING
    val isSoon = etaInfo?.category == EtaStatusCategory.SOON

    val lineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    val nodeColor = when {
        isSelected -> MaterialTheme.colorScheme.primary
        isArriving -> EtaArrivingRed
        isSoon -> EtaSoonOrange
        else -> MaterialTheme.colorScheme.outline
    }

    Surface(
        onClick = onClick,
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        } else {
            Color.Transparent
        },
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp, horizontal = 4.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(28.dp)
                    .height(44.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (!isFirst) {
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .height(22.dp)
                            .align(Alignment.TopCenter)
                            .background(lineColor),
                    )
                }
                if (!isLast) {
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .height(22.dp)
                            .align(Alignment.BottomCenter)
                            .background(lineColor),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(if (isSelected || isArriving) 14.dp else 10.dp)
                        .background(nodeColor, CircleShape)
                        .then(
                            if (isSelected) {
                                Modifier.border(
                                    2.dp,
                                    MaterialTheme.colorScheme.surface,
                                    CircleShape,
                                )
                            } else {
                                Modifier
                            },
                        ),
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            Text(
                text = "${stop.seqNo}.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.widthIn(min = 22.dp),
            )

            Text(
                text = stop.nameZh,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                color = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )

            Spacer(modifier = Modifier.width(8.dp))

            StopEtaBadge(etaInfo = etaInfo)
        }
    }
}

@Composable
internal fun StopEtaBadge(
    etaInfo: StopEtaInfo?,
) {
    val etaText = etaInfo?.displayText() ?: stringResource(Res.string.loading_short)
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
