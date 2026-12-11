package com.example.taipeibus.ui.bus

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.taipeibus.data.BusInfo
import com.example.taipeibus.data.BusStop
import com.example.taipeibus.data.SelectedBusRouteOverlay
import com.example.taipeibus.data.StopEtaInfo
import com.example.taipeibus.platform.currentTimeMillis
import com.example.taipeibus.ui.AppIcons
import com.example.taipeibus.ui.components.BaseMapBottomDrawer
import com.example.taipeibus.ui.components.MapBottomDrawerDetent
import com.example.taipeibus.ui.theme.BusBadgeOrange
import com.example.taipeibus.ui.theme.BusFilterOrange
import com.example.taipeibus.ui.theme.BusSameLineAmberBg
import com.example.taipeibus.ui.theme.BusSameLineAmberDarkText
import com.example.taipeibus.ui.theme.PinnedAccentYellow
import com.example.taipeibus.ui.theme.PinnedPurple
import com.example.taipeibus.ui.theme.TaiwanBusPlateBorderWhite
import com.example.taipeibus.ui.theme.TaiwanBusPlateGreen
import com.example.taipeibus.ui.theme.isAppInDarkTheme
import com.example.taipeibus.ui.util.carTypeLabel
import com.example.taipeibus.ui.util.directionLabel
import com.example.taipeibus.ui.util.endpointsLabel
import com.example.taipeibus.ui.util.formatLocationTimeDiff
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import taipeibus.composeapp.generated.resources.Res
import taipeibus.composeapp.generated.resources.bus_inactive_route_hint
import taipeibus.composeapp.generated.resources.bus_located_at_format
import taipeibus.composeapp.generated.resources.bus_speed_format
import taipeibus.composeapp.generated.resources.cd_disable_filter_line_only
import taipeibus.composeapp.generated.resources.cd_enable_filter_line_only
import taipeibus.composeapp.generated.resources.cd_follow_bus
import taipeibus.composeapp.generated.resources.cd_pin_bus
import taipeibus.composeapp.generated.resources.cd_stop_follow_bus
import taipeibus.composeapp.generated.resources.cd_unpin_bus
import taipeibus.composeapp.generated.resources.same_line_bus_count
import kotlin.time.Duration.Companion.seconds

@Composable
fun SelectedBusInfoCard(
    bus: BusInfo,
    routeOverlay: SelectedBusRouteOverlay?,
    sameLineBusCount: Int,
    isFilteringSelectedLineOnly: Boolean,
    isPinned: Boolean,
    isFollowingBus: Boolean,
    stopEtas: Map<Int, StopEtaInfo>,
    selectedStopId: Int?,
    isRouteLoading: Boolean,
    onToggleFilterSelectedLineOnly: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleFollowBus: () -> Unit,
    onSelectStop: (BusStop) -> Unit,
    onViewedStopChanged: (BusStop?) -> Unit = {},
    onOpenRouteDrawer: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isLiveBus = !bus.isInactiveRoutePlaceholder
    val stopsListState = rememberLazyListState()
    val stops = routeOverlay?.stops.orEmpty()
    val initialScrollStopId = routeOverlay?.initialScrollStopId

    LaunchedEffect(
        routeOverlay?.bus?.lineKey,
        routeOverlay?.bus?.goBack,
        initialScrollStopId,
        stops.size,
    ) {
        if (selectedStopId != null) return@LaunchedEffect
        val targetId = initialScrollStopId ?: return@LaunchedEffect
        val idx = stops.indexOfFirst { it.id == targetId }
        if (idx >= 0) {
            stopsListState.scrollToItem((idx - 1).coerceAtLeast(0))
        }
    }

    LaunchedEffect(selectedStopId, stops) {
        val targetId = selectedStopId ?: return@LaunchedEffect
        val idx = stops.indexOfFirst { it.id == targetId }
        if (idx >= 0) {
            stopsListState.animateScrollToItem((idx - 1).coerceAtLeast(0))
        }
    }

    BaseMapBottomDrawer(
        onDismiss = onDismiss,
        expandable = true,
        initialDetent = MapBottomDrawerDetent.COLLAPSED,
        fourStopsSectionHeight = 250.dp,
        headerFixedReserveHeight = 168.dp,
        autoExpandTriggerKey = selectedStopId,
        modifier = modifier,
        leadingBadge = {
            RouteNameBadge(
                routeName = bus.routeName,
                containerColor = if (isPinned) PinnedPurple else BusBadgeOrange,
                onClick = onOpenRouteDrawer,
            )
        },
        titleContent = {
            Text(
                text = bus.directionLabel(),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            val endpoints = bus.endpointsLabel()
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

            if (isLiveBus) {
                FilledIconButton(
                    onClick = onTogglePin,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (isPinned) {
                            PinnedPurple
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        contentColor = if (isPinned) {
                            PinnedAccentYellow
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    ),
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = if (isPinned) AppIcons.PushPin else AppIcons.PushPinOutlined,
                        contentDescription = stringResource(
                            if (isPinned) Res.string.cd_unpin_bus else Res.string.cd_pin_bus,
                        ),
                        modifier = Modifier.size(17.dp),
                    )
                }

                FilledIconButton(
                    onClick = onToggleFollowBus,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (isFollowingBus) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        contentColor = if (isFollowingBus) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    ),
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.Navigation,
                        contentDescription = stringResource(
                            if (isFollowingBus) Res.string.cd_stop_follow_bus else Res.string.cd_follow_bus,
                        ),
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
        },
        expandableSection = { sectionModifier, _ ->
            ExpandableRouteStopsListSection(
                stops = stops,
                stopEtas = stopEtas,
                selectedStopId = selectedStopId,
                isRouteLoading = isRouteLoading,
                stopsListState = stopsListState,
                onSelectStop = onSelectStop,
                onViewedStopChanged = onViewedStopChanged,
                initialScrollStopId = initialScrollStopId,
                modifier = sectionModifier,
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
        ) {
            if (isLiveBus) {
                BusLiveMetadataSection(
                    bus = bus,
                    sameLineBusCount = sameLineBusCount,
                )
            } else {
                Text(
                    text = stringResource(Res.string.bus_inactive_route_hint),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Taiwanese commercial bus license plate badge (營業大客車綠底白字車牌):
 * Clean green rounded rectangle with crisp white border and bold white monospace text.
 */
@Composable
fun TaiwanBusLicensePlateBadge(
    plateNumber: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = TaiwanBusPlateGreen,
        border = BorderStroke(1.5.dp, TaiwanBusPlateBorderWhite),
        shadowElevation = 2.dp,
        modifier = modifier,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
        ) {
            Text(
                text = plateNumber,
                color = Color.White,
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.8.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BusLiveMetadataSection(
    bus: BusInfo,
    sameLineBusCount: Int,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        // Line 1: Taiwanese Bus License Plate + Car Type + Speed
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            TaiwanBusLicensePlateBadge(plateNumber = bus.busId)

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Text(
                    text = bus.carTypeLabel(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Text(
                    text = stringResource(Res.string.bus_speed_format, bus.speed),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }

            if (sameLineBusCount > 0) {
                Surface(
                    color = BusSameLineAmberBg.copy(alpha = 0.20f),
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(
                        text = stringResource(Res.string.same_line_bus_count, sameLineBusCount),
                        color = if (isAppInDarkTheme()) BusSameLineAmberDarkText else BusFilterOrange,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }

        // Line 2: Live Location Timestamp Pill
        BusLiveTimestampPill(bus = bus)
    }
}

@Composable
private fun BusLiveTimestampPill(bus: BusInfo) {
    val nowMillis by produceState(
        initialValue = currentTimeMillis(),
        bus.dataTimeEpochMillis,
    ) {
        while (true) {
            delay(1.seconds)
            value = currentTimeMillis()
        }
    }
    val timeDiffText = bus.formatLocationTimeDiff(nowMillis)

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
        ) {
            Icon(
                imageVector = AppIcons.Schedule,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(13.dp),
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = stringResource(
                    Res.string.bus_located_at_format,
                    timeDiffText,
                    bus.dataTime.substringAfter(' '),
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}
