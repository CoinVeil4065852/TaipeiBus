package com.example.taipeibus.ui.bus

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.taipeibus.R
import com.example.taipeibus.data.BusInfo
import com.example.taipeibus.ui.AppIcons
import com.example.taipeibus.ui.components.BaseMapBottomDrawer
import com.example.taipeibus.ui.theme.BusBadgeOrange
import com.example.taipeibus.ui.theme.BusFilterOrange
import com.example.taipeibus.ui.theme.BusSameLineAmberBg
import com.example.taipeibus.ui.theme.BusSameLineAmberDarkText
import com.example.taipeibus.ui.theme.PinnedAccentYellow
import com.example.taipeibus.ui.theme.PinnedPurple
import com.example.taipeibus.ui.theme.isAppInDarkTheme
import com.example.taipeibus.ui.util.carTypeLabel
import com.example.taipeibus.ui.util.directionLabel
import com.example.taipeibus.ui.util.endpointsLabel
import com.example.taipeibus.ui.util.formatLocationTimeDiff
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

@Composable
fun SelectedBusInfoCard(
    bus: BusInfo,
    sameLineBusCount: Int,
    isFilteringSelectedLineOnly: Boolean,
    isPinned: Boolean,
    isFollowingBus: Boolean,
    onToggleFilterSelectedLineOnly: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleFollowBus: () -> Unit,
    onOpenRouteDrawer: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isLiveBus = !bus.isInactiveRoutePlaceholder

    BaseMapBottomDrawer(
        onDismiss = onDismiss,
        onPullUpToExpand = onOpenRouteDrawer,
        modifier = modifier,
        leadingBadge = {
            Surface(
                color = if (isPinned) PinnedPurple else BusBadgeOrange,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenRouteDrawer),
            ) {
                Text(
                    text = bus.routeName,
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        },
        titleContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = bus.directionLabel(),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )

                if (sameLineBusCount > 0) {
                    Surface(
                        color = BusSameLineAmberBg.copy(alpha = 0.20f),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.same_line_bus_count, sameLineBusCount),
                            color = if (isAppInDarkTheme()) BusSameLineAmberDarkText else BusFilterOrange,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            val endpoints = bus.endpointsLabel()
            if (endpoints.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = endpoints,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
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
                            R.string.cd_disable_filter_line_only
                        } else {
                            R.string.cd_enable_filter_line_only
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
                            if (isPinned) R.string.cd_unpin_bus else R.string.cd_pin_bus,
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
                            if (isFollowingBus) R.string.cd_stop_follow_bus else R.string.cd_follow_bus,
                        ),
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 14.dp),
        ) {
            if (isLiveBus) {
                BusLiveMetadataRow(bus = bus)
            } else {
                Text(
                    text = stringResource(R.string.bus_inactive_route_hint),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Surface(
                onClick = onOpenRouteDrawer,
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.DirectionsBus,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = stringResource(R.string.bus_open_route_stops_cta),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Icon(
                        imageVector = AppIcons.ChevronRight,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * Isolated leaf composable for the 1-second timestamp counter so that only this Text row
 * recomposes every second, avoiding recomposing the entire sheet.
 */
@Composable
private fun BusLiveMetadataRow(bus: BusInfo) {
    val nowMillis by produceState(
        initialValue = System.currentTimeMillis(),
        bus.dataTimeEpochMillis
    ) {
        while (true) {
            delay(1.seconds)
            value = System.currentTimeMillis()
        }
    }
    val timeDiffText = bus.formatLocationTimeDiff(nowMillis)

    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.horizontalScroll(rememberScrollState()),
    ) {
        Text(
            text = stringResource(R.string.bus_plate_prefix, bus.busId),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = stringResource(R.string.bus_car_type_bullet, bus.carTypeLabel()),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.bus_speed_bullet, bus.speed),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.bus_azimuth_bullet, bus.azimuth.toInt()),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            ) {
                Icon(
                    imageVector = AppIcons.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(12.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(
                        R.string.bus_located_at_format,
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
}
