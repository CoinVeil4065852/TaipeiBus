package com.example.taipeibus.ui.map

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.taipeibus.data.BusInfo
import com.example.taipeibus.platform.webOverlayHitTarget
import com.example.taipeibus.ui.AppIcons
import com.example.taipeibus.ui.theme.BusFilterOrange
import com.example.taipeibus.ui.theme.BusPrimaryBlue
import com.example.taipeibus.ui.theme.BusSelectedDeepOrange
import com.example.taipeibus.ui.theme.PinnedAccentYellow
import com.example.taipeibus.ui.theme.PinnedPurple
import com.example.taipeibus.ui.theme.YouBikeGreenLight
import org.jetbrains.compose.resources.stringResource
import taipeibus.composeapp.generated.resources.Res
import taipeibus.composeapp.generated.resources.banner_filter_line_only
import taipeibus.composeapp.generated.resources.cd_clear_all_pinned
import taipeibus.composeapp.generated.resources.cd_follow_my_location
import taipeibus.composeapp.generated.resources.cd_hide_bus_layer
import taipeibus.composeapp.generated.resources.cd_hide_metro_layer
import taipeibus.composeapp.generated.resources.cd_hide_youbike_stations
import taipeibus.composeapp.generated.resources.cd_open_settings
import taipeibus.composeapp.generated.resources.cd_refresh_now
import taipeibus.composeapp.generated.resources.cd_search_bus_or_plate
import taipeibus.composeapp.generated.resources.cd_show_all_buses
import taipeibus.composeapp.generated.resources.cd_show_bus_layer
import taipeibus.composeapp.generated.resources.cd_show_metro_layer
import taipeibus.composeapp.generated.resources.cd_show_youbike_stations
import taipeibus.composeapp.generated.resources.cd_stop_follow_my_location
import taipeibus.composeapp.generated.resources.cd_switch_2d
import taipeibus.composeapp.generated.resources.cd_switch_3d
import taipeibus.composeapp.generated.resources.cd_unpin_bus_id
import taipeibus.composeapp.generated.resources.cd_unpin_line_name
import taipeibus.composeapp.generated.resources.loading_initial_bus_and_map
import taipeibus.composeapp.generated.resources.pinned_bus_chip_label
import taipeibus.composeapp.generated.resources.pinned_line_chip_label

@Composable
fun TopRightIconButtonsRow(
    isBusEnabled: Boolean,
    isMetroEnabled: Boolean,
    isFollowingUser: Boolean,
    isYouBikeEnabled: Boolean,
    is3dMode: Boolean,
    isRefreshing: Boolean,
    onOpenSearch: () -> Unit,
    onToggleBus: () -> Unit,
    onToggleMetro: () -> Unit,
    onLocationClick: () -> Unit,
    onToggleYouBike: () -> Unit,
    onToggle3d: () -> Unit,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .webOverlayHitTarget("top_buttons")
            .horizontalScroll(rememberScrollState()),
    ) {
        MapOverlayIconButton(
            icon = AppIcons.Search,
            contentDescription = stringResource(Res.string.cd_search_bus_or_plate),
            isActive = false,
            onClick = onOpenSearch,
        )

        MapOverlayIconButton(
            icon = if (isFollowingUser) AppIcons.MyLocation else AppIcons.LocationSearching,
            contentDescription = stringResource(
                if (isFollowingUser) {
                    Res.string.cd_stop_follow_my_location
                } else {
                    Res.string.cd_follow_my_location
                },
            ),
            isActive = isFollowingUser,
            onClick = onLocationClick,
        )

        MapOverlayIconButton(
            icon = AppIcons.DirectionsBus,
            contentDescription = stringResource(
                if (isBusEnabled) Res.string.cd_hide_bus_layer else Res.string.cd_show_bus_layer,
            ),
            isActive = isBusEnabled,
            activeContainerColor = BusPrimaryBlue,
            onClick = onToggleBus,
        )

        MapOverlayIconButton(
            icon = AppIcons.Subway,
            contentDescription = stringResource(
                if (isMetroEnabled) Res.string.cd_hide_metro_layer else Res.string.cd_show_metro_layer,
            ),
            isActive = isMetroEnabled,
            activeContainerColor = Color(0xFF0070BD),
            onClick = onToggleMetro,
        )

        MapOverlayIconButton(
            icon = AppIcons.PedalBike,
            contentDescription = stringResource(
                if (isYouBikeEnabled) {
                    Res.string.cd_hide_youbike_stations
                } else {
                    Res.string.cd_show_youbike_stations
                },
            ),
            isActive = isYouBikeEnabled,
            activeContainerColor = YouBikeGreenLight,
            onClick = onToggleYouBike,
        )

        MapOverlayIconButton(
            icon = if (is3dMode) AppIcons.Cube3d else AppIcons.Map2d,
            contentDescription = stringResource(
                if (is3dMode) Res.string.cd_switch_2d else Res.string.cd_switch_3d,
            ),
            isActive = is3dMode,
            onClick = onToggle3d,
        )

        FilledIconButton(
            onClick = onRefresh,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
            modifier = Modifier.size(38.dp),
        ) {
            if (isRefreshing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(17.dp),
                    strokeWidth = 2.2.dp,
                )
            } else {
                Icon(
                    imageVector = AppIcons.Refresh,
                    contentDescription = stringResource(Res.string.cd_refresh_now),
                    modifier = Modifier.size(19.dp),
                )
            }
        }

        MapOverlayIconButton(
            icon = AppIcons.Settings,
            contentDescription = stringResource(Res.string.cd_open_settings),
            isActive = false,
            onClick = onOpenSettings,
        )
    }
}

@Composable
private fun MapOverlayIconButton(
    icon: ImageVector,
    contentDescription: String,
    isActive: Boolean,
    onClick: () -> Unit,
    activeContainerColor: Color = MaterialTheme.colorScheme.primary,
) {
    FilledIconButton(
        onClick = onClick,
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = if (isActive) {
                activeContainerColor
            } else {
                MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
            },
            contentColor = if (isActive) {
                Color.White
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        ),
        modifier = Modifier.size(38.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(19.dp),
        )
    }
}

@Composable
fun MapTopBannersColumn(
    isFilteringSelectedLineOnly: Boolean,
    activeRouteName: String?,
    sameLineBusCount: Int,
    pinnedLineKeys: Set<String>,
    pinnedLineNames: Map<String, String>,
    activeLineKey: String?,
    pinnedBusIds: Set<String>,
    busesById: Map<String, BusInfo>,
    selectedBusId: String?,
    onDisableFilterSelectedLineOnly: () -> Unit,
    onSelectPinnedLine: (String) -> Unit,
    onUnpinLine: (String) -> Unit,
    onSelectPinnedBus: (String) -> Unit,
    onUnpinBus: (String) -> Unit,
    onClearAllPinned: () -> Unit,
    modifier: Modifier = Modifier,
    errorMessage: String? = null,
) {
    val hasAnyContent = (isFilteringSelectedLineOnly && !activeRouteName.isNullOrBlank()) ||
        pinnedLineKeys.isNotEmpty() ||
        pinnedBusIds.isNotEmpty() ||
        !errorMessage.isNullOrBlank()

    Column(
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier.then(
            if (hasAnyContent) Modifier.webOverlayHitTarget("top_banners") else Modifier,
        ),
    ) {
        if (isFilteringSelectedLineOnly && !activeRouteName.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = BusFilterOrange,
                contentColor = Color.White,
                shadowElevation = 5.dp,
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onDisableFilterSelectedLineOnly),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(
                        start = 12.dp,
                        end = 8.dp,
                        top = 5.dp,
                        bottom = 5.dp,
                    ),
                ) {
                    Icon(
                        imageVector = AppIcons.FilterAlt,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            Res.string.banner_filter_line_only,
                            activeRouteName,
                            sameLineBusCount,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = AppIcons.Close,
                        contentDescription = stringResource(Res.string.cd_show_all_buses),
                        tint = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }

        if (pinnedLineKeys.isNotEmpty() || pinnedBusIds.isNotEmpty()) {
            PinnedItemsRow(
                pinnedLineKeys = pinnedLineKeys,
                pinnedLineNames = pinnedLineNames,
                activeLineKey = activeLineKey,
                pinnedBusIds = pinnedBusIds,
                busesById = busesById,
                selectedBusId = selectedBusId,
                onSelectPinnedLine = onSelectPinnedLine,
                onUnpinLine = onUnpinLine,
                onSelectPinnedBus = onSelectPinnedBus,
                onUnpinBus = onUnpinBus,
                onClearAllPinned = onClearAllPinned,
            )
        }

        if (!errorMessage.isNullOrBlank()) {
            MapErrorBanner(errorMessage = errorMessage)
        }
    }
}

@Composable
fun PinnedItemsRow(
    pinnedLineKeys: Set<String>,
    pinnedLineNames: Map<String, String>,
    activeLineKey: String?,
    pinnedBusIds: Set<String>,
    busesById: Map<String, BusInfo>,
    selectedBusId: String?,
    onSelectPinnedLine: (String) -> Unit,
    onUnpinLine: (String) -> Unit,
    onSelectPinnedBus: (String) -> Unit,
    onUnpinBus: (String) -> Unit,
    onClearAllPinned: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.horizontalScroll(rememberScrollState()),
    ) {
        pinnedLineKeys.forEach { lineKey ->
            val routeName = pinnedLineNames[lineKey] ?: lineKey
            val isSelected = lineKey == activeLineKey && selectedBusId == null
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (isSelected) BusSelectedDeepOrange else PinnedPurple,
                contentColor = Color.White,
                shadowElevation = 5.dp,
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { onSelectPinnedLine(lineKey) },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(
                        start = 10.dp,
                        end = 6.dp,
                        top = 5.dp,
                        bottom = 5.dp,
                    ),
                ) {
                    Icon(
                        imageVector = AppIcons.PushPin,
                        contentDescription = null,
                        tint = PinnedAccentYellow,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(Res.string.pinned_line_chip_label, routeName),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .clickable { onUnpinLine(lineKey) },
                    ) {
                        Icon(
                            imageVector = AppIcons.Close,
                            contentDescription = stringResource(
                                Res.string.cd_unpin_line_name,
                                routeName,
                            ),
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }

        pinnedBusIds.forEach { busId ->
            val bus = busesById[busId]
            val isSelected = busId == selectedBusId
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (isSelected) BusSelectedDeepOrange else PinnedPurple,
                contentColor = Color.White,
                shadowElevation = 5.dp,
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { onSelectPinnedBus(busId) },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(
                        start = 10.dp,
                        end = 6.dp,
                        top = 5.dp,
                        bottom = 5.dp,
                    ),
                ) {
                    Icon(
                        imageVector = AppIcons.PushPin,
                        contentDescription = null,
                        tint = PinnedAccentYellow,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (bus != null) {
                            stringResource(Res.string.pinned_bus_chip_label, bus.routeName, bus.busId)
                        } else {
                            busId
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .clickable { onUnpinBus(busId) },
                    ) {
                        Icon(
                            imageVector = AppIcons.Close,
                            contentDescription = stringResource(Res.string.cd_unpin_bus_id, busId),
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }

        if (pinnedLineKeys.size + pinnedBusIds.size > 1) {
            FilledIconButton(
                onClick = onClearAllPinned,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    imageVector = AppIcons.Close,
                    contentDescription = stringResource(Res.string.cd_clear_all_pinned),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
fun MapLoadingOverlayCard(modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
        modifier = modifier.webOverlayHitTarget("loading_overlay"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(24.dp),
                strokeWidth = 2.6.dp,
            )
            Spacer(modifier = Modifier.width(14.dp))
            Text(
                text = stringResource(Res.string.loading_initial_bus_and_map),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
fun MapErrorBanner(
    errorMessage: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier,
    ) {
        Text(
            text = errorMessage,
            color = MaterialTheme.colorScheme.onErrorContainer,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}
