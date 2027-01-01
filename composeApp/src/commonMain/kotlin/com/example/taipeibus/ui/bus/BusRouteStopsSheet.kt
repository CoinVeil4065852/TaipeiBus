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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.taipeibus.data.BusInfo
import com.example.taipeibus.data.BusRouteMeta
import com.example.taipeibus.data.BusStop
import com.example.taipeibus.data.EtaStatusCategory
import com.example.taipeibus.data.SelectedBusRouteOverlay
import com.example.taipeibus.data.StopEtaInfo
import com.example.taipeibus.platform.WebFullscreenOverlayGuard
import com.example.taipeibus.ui.AppIcons
import com.example.taipeibus.ui.components.BaseMapBottomDrawer
import com.example.taipeibus.ui.components.MapBottomDrawerDetent
import com.example.taipeibus.ui.components.SheetActionChip
import com.example.taipeibus.ui.theme.BusBadgeOrange
import com.example.taipeibus.ui.theme.BusFilterOrange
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
import com.example.taipeibus.ui.util.label
import kotlinx.coroutines.flow.distinctUntilChanged
import org.jetbrains.compose.resources.stringResource
import taipeibus.composeapp.generated.resources.Res
import taipeibus.composeapp.generated.resources.bus_default_route_title
import taipeibus.composeapp.generated.resources.bus_direction_inbound
import taipeibus.composeapp.generated.resources.bus_direction_outbound
import taipeibus.composeapp.generated.resources.bus_direction_to
import taipeibus.composeapp.generated.resources.cd_expand_buses_at_position
import taipeibus.composeapp.generated.resources.cd_favorite_line
import taipeibus.composeapp.generated.resources.cd_fit_entire_route
import taipeibus.composeapp.generated.resources.cd_pin_line
import taipeibus.composeapp.generated.resources.cd_unfavorite_line
import taipeibus.composeapp.generated.resources.cd_unpin_line
import taipeibus.composeapp.generated.resources.loading_short
import taipeibus.composeapp.generated.resources.route_bus_more_count
import taipeibus.composeapp.generated.resources.route_buses_popup_at_stop_title
import taipeibus.composeapp.generated.resources.route_buses_popup_between_stops_title
import taipeibus.composeapp.generated.resources.route_buses_popup_close
import taipeibus.composeapp.generated.resources.route_stops_empty
import taipeibus.composeapp.generated.resources.route_stops_header_count
import taipeibus.composeapp.generated.resources.route_stops_loading
import taipeibus.composeapp.generated.resources.same_line_bus_count
import taipeibus.composeapp.generated.resources.sheet_action_favorite
import taipeibus.composeapp.generated.resources.sheet_action_favorited
import taipeibus.composeapp.generated.resources.sheet_action_fit_route
import taipeibus.composeapp.generated.resources.sheet_action_pin
import taipeibus.composeapp.generated.resources.sheet_action_pinned

@Composable
fun BusLineDrawer(
    routeSelection: SelectedBusRouteOverlay,
    allRoutes: List<BusRouteMeta>,
    sameLineBusCount: Int,
    isLinePinned: Boolean,
    isLineFavorited: Boolean,
    stopEtas: Map<Int, StopEtaInfo>,
    selectedStopId: Int?,
    isRouteLoading: Boolean,
    onToggleFavoriteLine: () -> Unit,
    onTogglePinLine: () -> Unit,
    onSelectDirection: (String, BusStop?) -> Unit,
    onSelectStop: (BusStop) -> Unit,
    onViewedStopChanged: (BusStop?) -> Unit = {},
    onFitRoute: () -> Unit,
    onDismiss: () -> Unit,
    routeBuses: List<BusInfo> = emptyList(),
    highlightedBusId: String? = null,
    onSelectBus: (String) -> Unit = {},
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
        headerFixedReserveHeight = 168.dp,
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
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            val endpoints = matchingRouteMeta?.endpointsLabel() ?: effectiveBus.endpointsLabel()
            if (endpoints.isNotBlank() || sameLineBusCount > 0) {
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (endpoints.isNotBlank()) {
                        Text(
                            text = endpoints,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    if (sameLineBusCount > 0) {
                        if (endpoints.isNotBlank()) {
                            Text(
                                text = "·",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = stringResource(Res.string.same_line_bus_count, sameLineBusCount),
                            color = if (isAppInDarkTheme()) BusSameLineAmberDarkText else BusFilterOrange,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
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
                routeBuses = routeBuses,
                lineKey = routeSelection.bus.lineKey,
                goBack = routeSelection.bus.goBack,
                highlightedBusId = highlightedBusId,
                onSelectBus = onSelectBus,
                modifier = sectionModifier,
            )
        },
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 6.dp),
        ) {
            SheetActionChip(
                label = stringResource(
                    if (isLineFavorited) Res.string.sheet_action_favorited else Res.string.sheet_action_favorite,
                ),
                icon = if (isLineFavorited) AppIcons.Star else AppIcons.StarBorder,
                contentDescription = stringResource(
                    if (isLineFavorited) Res.string.cd_unfavorite_line else Res.string.cd_favorite_line,
                ),
                isActive = isLineFavorited,
                containerColor = if (isLineFavorited) {
                    PinnedAccentYellow.copy(alpha = 0.20f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                contentColor = if (isLineFavorited) {
                    PinnedAccentYellow
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                onClick = onToggleFavoriteLine,
                modifier = Modifier.weight(1f),
            )
            SheetActionChip(
                label = stringResource(
                    if (isLinePinned) Res.string.sheet_action_pinned else Res.string.sheet_action_pin,
                ),
                icon = if (isLinePinned) AppIcons.PushPin else AppIcons.PushPinOutlined,
                contentDescription = stringResource(
                    if (isLinePinned) Res.string.cd_unpin_line else Res.string.cd_pin_line,
                ),
                isActive = isLinePinned,
                containerColor = if (isLinePinned) {
                    PinnedPurple
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                contentColor = if (isLinePinned) {
                    PinnedAccentYellow
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                onClick = onTogglePinLine,
                modifier = Modifier.weight(1f),
            )
            SheetActionChip(
                label = stringResource(Res.string.sheet_action_fit_route),
                icon = AppIcons.ZoomOutMap,
                contentDescription = stringResource(Res.string.cd_fit_entire_route),
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                onClick = onFitRoute,
                modifier = Modifier.weight(1f),
            )
        }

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
                .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 8.dp),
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

private data class RouteBusPopupTarget(
    val stopIndex: Int,
    val isBetween: Boolean,
)

private val STOP_BAND_HEIGHT = 34.dp
private val INTER_STOP_BAND_HEIGHT = 22.dp
private val BUS_INDICATOR_WIDTH = 108.dp
private val BUS_INDICATOR_HEIGHT = 20.dp
private val ETA_BADGE_COLUMN_WIDTH = 68.dp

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
    routeBuses: List<BusInfo> = emptyList(),
    lineKey: String = "",
    goBack: String = "",
    highlightedBusId: String? = null,
    onSelectBus: (String) -> Unit = {},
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

    val busPositions = remember(stops, routeBuses, lineKey, goBack, highlightedBusId) {
        computeRouteStopBusPositions(
            stops = stops,
            routeBuses = routeBuses,
            lineKey = lineKey,
            goBack = goBack,
            highlightedBusId = highlightedBusId,
        )
    }

    var popupTarget by remember(lineKey, goBack) { mutableStateOf<RouteBusPopupTarget?>(null) }
    val activePopupTarget = popupTarget
    val popupBuses = remember(activePopupTarget, busPositions) {
        when {
            activePopupTarget == null -> emptyList()
            activePopupTarget.isBetween -> busPositions.betweenStops[activePopupTarget.stopIndex].orEmpty()
            else -> busPositions.atStop[activePopupTarget.stopIndex].orEmpty()
        }
    }
    LaunchedEffect(activePopupTarget, popupBuses) {
        if (activePopupTarget != null && popupBuses.isEmpty()) {
            popupTarget = null
        }
    }

    if (activePopupTarget != null && popupBuses.isNotEmpty()) {
        val fromStopName = stops.getOrNull(activePopupTarget.stopIndex)?.nameZh.orEmpty()
        val toStopName = if (activePopupTarget.isBetween) {
            stops.getOrNull(activePopupTarget.stopIndex + 1)?.nameZh.orEmpty()
        } else {
            ""
        }
        RoutePositionBusesDialog(
            isBetween = activePopupTarget.isBetween,
            fromStopName = fromStopName,
            toStopName = toStopName,
            buses = popupBuses,
            highlightedBusId = highlightedBusId,
            onSelectBus = { busId ->
                popupTarget = null
                onSelectBus(busId)
            },
            onDismiss = { popupTarget = null },
        )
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
                        showBusColumn = busPositions.hasAnyBus,
                        atStopBuses = busPositions.atStop[index].orEmpty(),
                        betweenBuses = busPositions.betweenStops[index].orEmpty(),
                        highlightedBusId = highlightedBusId,
                        onSelectBus = onSelectBus,
                        onExpandAtStop = {
                            popupTarget = RouteBusPopupTarget(stopIndex = index, isBetween = false)
                        },
                        onExpandBetween = {
                            popupTarget = RouteBusPopupTarget(stopIndex = index, isBetween = true)
                        },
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
        modifier = modifier.height(34.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 8.dp),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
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
    showBusColumn: Boolean,
    atStopBuses: List<BusInfo>,
    betweenBuses: List<BusInfo>,
    highlightedBusId: String?,
    onSelectBus: (String) -> Unit,
    onExpandAtStop: () -> Unit,
    onExpandBetween: () -> Unit,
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

    val totalHeight = if (isLast) STOP_BAND_HEIGHT else STOP_BAND_HEIGHT + INTER_STOP_BAND_HEIGHT

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(totalHeight),
    ) {
        Surface(
            onClick = onClick,
            color = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            } else {
                Color.Transparent
            },
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(STOP_BAND_HEIGHT),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(28.dp)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!isFirst) {
                        Box(
                            modifier = Modifier
                                .width(2.dp)
                                .height(STOP_BAND_HEIGHT / 2)
                                .align(Alignment.TopCenter)
                                .background(lineColor),
                        )
                    }
                    if (!isLast) {
                        Box(
                            modifier = Modifier
                                .width(2.dp)
                                .height(STOP_BAND_HEIGHT / 2)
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

                if (showBusColumn) {
                    Spacer(modifier = Modifier.width(6.dp))
                    RouteStopBusPositionIndicator(
                        buses = atStopBuses,
                        highlightedBusId = highlightedBusId,
                        onSelectBus = onSelectBus,
                        onExpandBuses = onExpandAtStop,
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                StopEtaBadge(
                    etaInfo = etaInfo,
                    modifier = Modifier.width(ETA_BADGE_COLUMN_WIDTH),
                )
            }
        }

        if (!isLast) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(INTER_STOP_BAND_HEIGHT)
                    .padding(horizontal = 4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(28.dp)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .fillMaxHeight()
                            .background(lineColor),
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                if (showBusColumn) {
                    RouteStopBusPositionIndicator(
                        buses = betweenBuses,
                        highlightedBusId = highlightedBusId,
                        onSelectBus = onSelectBus,
                        onExpandBuses = onExpandBetween,
                    )
                    Spacer(modifier = Modifier.width(6.dp + ETA_BADGE_COLUMN_WIDTH))
                }
            }
        }
    }
}

@Composable
private fun RouteStopBusPositionIndicator(
    buses: List<BusInfo>,
    highlightedBusId: String?,
    onSelectBus: (String) -> Unit,
    onExpandBuses: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.CenterEnd,
        modifier = Modifier
            .width(BUS_INDICATOR_WIDTH)
            .height(BUS_INDICATOR_HEIGHT),
    ) {
        if (buses.isEmpty()) return@Box

        val primaryBus = buses[0]
        val isHighlighted = buses.any { it.busId == highlightedBusId }
        val (bgColor, textColor) = occupancyBadgeColors(primaryBus.occupancyLevel)
        val borderColor = if (isHighlighted) {
            MaterialTheme.colorScheme.primary
        } else {
            textColor.copy(alpha = 0.35f)
        }
        val borderWidth = if (isHighlighted) 1.dp else 0.5.dp

        if (buses.size == 1) {
            Surface(
                onClick = { onSelectBus(primaryBus.busId) },
                shape = RoundedCornerShape(6.dp),
                color = bgColor,
                border = BorderStroke(borderWidth, borderColor),
                modifier = Modifier
                    .height(BUS_INDICATOR_HEIGHT)
                    .widthIn(max = BUS_INDICATOR_WIDTH),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.padding(horizontal = 4.dp),
                ) {
                    Text(
                        text = primaryBus.busId,
                        color = textColor,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp,
                        lineHeight = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    val occupancyLevel = primaryBus.occupancyLevel
                    if (occupancyLevel != null) {
                        Text(
                            text = occupancyLevel.label(),
                            color = textColor,
                            fontSize = 9.sp,
                            lineHeight = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        } else {
            val expandCd = stringResource(Res.string.cd_expand_buses_at_position)
            val dotColor = occupancyDotColor(primaryBus.occupancyLevel)
            val moreBg = if (isHighlighted) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            }
            val moreText = if (isHighlighted) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }

            Surface(
                onClick = onExpandBuses,
                shape = RoundedCornerShape(6.dp),
                color = moreBg,
                border = BorderStroke(borderWidth, borderColor),
                modifier = Modifier
                    .height(BUS_INDICATOR_HEIGHT)
                    .widthIn(max = BUS_INDICATOR_WIDTH)
                    .semantics { contentDescription = expandCd },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.padding(horizontal = 4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(dotColor, CircleShape),
                    )
                    Text(
                        text = primaryBus.busId,
                        color = moreText,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp,
                        lineHeight = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Text(
                        text = stringResource(Res.string.route_bus_more_count, buses.size - 1),
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 9.sp,
                        lineHeight = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun RoutePositionBusesDialog(
    isBetween: Boolean,
    fromStopName: String,
    toStopName: String,
    buses: List<BusInfo>,
    highlightedBusId: String?,
    onSelectBus: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    WebFullscreenOverlayGuard(active = true)

    val title = if (isBetween) {
        stringResource(
            Res.string.route_buses_popup_between_stops_title,
            fromStopName,
            toStopName,
            buses.size,
        )
    } else {
        stringResource(
            Res.string.route_buses_popup_at_stop_title,
            fromStopName,
            buses.size,
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                for (bus in buses) {
                    val isHighlighted = bus.busId == highlightedBusId
                    Surface(
                        onClick = { onSelectBus(bus.busId) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isHighlighted) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        },
                        border = if (isHighlighted) {
                            BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                        } else {
                            BorderStroke(
                                0.5.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            TaiwanBusLicensePlateBadge(plateNumber = bus.busId)
                            BusOccupancyPill(
                                occupancyLevel = bus.occupancyLevel,
                                passengerCount = null,
                                showPassengerCount = false,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.route_buses_popup_close))
            }
        },
    )
}

@Composable
internal fun StopEtaBadge(
    etaInfo: StopEtaInfo?,
    modifier: Modifier = Modifier.widthIn(min = 60.dp),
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
        modifier = modifier,
    ) {
        Text(
            text = etaText,
            color = textColor,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
        )
    }
}
