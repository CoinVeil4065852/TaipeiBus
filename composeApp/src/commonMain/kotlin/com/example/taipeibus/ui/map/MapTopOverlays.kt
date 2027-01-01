package com.example.taipeibus.ui.map

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.taipeibus.platform.webOverlayHitTarget
import com.example.taipeibus.ui.AppIcons
import com.example.taipeibus.ui.theme.BusPrimaryBlue
import com.example.taipeibus.ui.theme.PinnedPurple
import com.example.taipeibus.ui.theme.YouBikeGreenLight
import org.jetbrains.compose.resources.stringResource
import taipeibus.composeapp.generated.resources.Res
import taipeibus.composeapp.generated.resources.cd_follow_my_location
import taipeibus.composeapp.generated.resources.cd_map_layers
import taipeibus.composeapp.generated.resources.cd_open_arrival_history
import taipeibus.composeapp.generated.resources.cd_open_collections
import taipeibus.composeapp.generated.resources.cd_open_settings
import taipeibus.composeapp.generated.resources.cd_search_bus_or_plate
import taipeibus.composeapp.generated.resources.cd_stop_follow_my_location
import taipeibus.composeapp.generated.resources.loading_initial_bus_and_map
import taipeibus.composeapp.generated.resources.map_layer_all_stops
import taipeibus.composeapp.generated.resources.map_layer_all_stops_hint
import taipeibus.composeapp.generated.resources.map_layer_buses
import taipeibus.composeapp.generated.resources.map_layer_metro
import taipeibus.composeapp.generated.resources.map_layer_youbike
import taipeibus.composeapp.generated.resources.map_layers_refresh
import taipeibus.composeapp.generated.resources.map_layers_title

@Composable
fun TopRightIconButtonsRow(
    isFollowingUser: Boolean,
    isLayersMenuOpen: Boolean,
    pinnedCount: Int,
    onOpenSearch: () -> Unit,
    onLocationClick: () -> Unit,
    onToggleLayersMenu: () -> Unit,
    onOpenCollections: () -> Unit,
    onOpenHistory: () -> Unit = {},
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
        tonalElevation = 4.dp,
        shadowElevation = 6.dp,
        modifier = modifier.webOverlayHitTarget("top_buttons"),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp),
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
                icon = AppIcons.Layers,
                contentDescription = stringResource(Res.string.cd_map_layers),
                isActive = isLayersMenuOpen,
                onClick = onToggleLayersMenu,
            )

            Box(contentAlignment = Alignment.Center) {
                MapOverlayIconButton(
                    icon = AppIcons.Bookmarks,
                    contentDescription = stringResource(Res.string.cd_open_collections),
                    isActive = pinnedCount > 0,
                    activeContainerColor = PinnedPurple,
                    onClick = onOpenCollections,
                )
                if (pinnedCount > 0) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.error,
                        contentColor = Color.White,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 1.dp, end = 1.dp)
                            .widthIn(min = 16.dp)
                            .height(16.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        ) {
                            Text(
                                text = if (pinnedCount > 99) "99+" else pinnedCount.toString(),
                                fontSize = 9.sp,
                                lineHeight = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }
                    }
                }
            }

            MapOverlayIconButton(
                icon = AppIcons.History,
                contentDescription = stringResource(Res.string.cd_open_arrival_history),
                isActive = false,
                onClick = onOpenHistory,
            )

            MapOverlayIconButton(
                icon = AppIcons.Settings,
                contentDescription = stringResource(Res.string.cd_open_settings),
                isActive = false,
                onClick = onOpenSettings,
            )
        }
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
                Color.Transparent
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
fun MapLayersPopoverCard(
    isBusEnabled: Boolean,
    isAllBusStopsEnabled: Boolean,
    isMetroEnabled: Boolean,
    isYouBikeEnabled: Boolean,
    isRefreshing: Boolean,
    onToggleBus: () -> Unit,
    onToggleAllBusStops: () -> Unit,
    onToggleMetro: () -> Unit,
    onToggleYouBike: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 6.dp,
        shadowElevation = 10.dp,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = modifier
            .width(264.dp)
            .webOverlayHitTarget("map_layers_menu"),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(Res.string.map_layers_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                TextButton(
                    onClick = onRefresh,
                    enabled = !isRefreshing,
                    modifier = Modifier.height(30.dp),
                ) {
                    if (isRefreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(13.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = AppIcons.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(Res.string.map_layers_refresh),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                MapLayerToggleTile(
                    icon = AppIcons.DirectionsBus,
                    label = stringResource(Res.string.map_layer_buses),
                    isEnabled = isBusEnabled,
                    activeColor = BusPrimaryBlue,
                    onClick = onToggleBus,
                    modifier = Modifier.weight(1f),
                )
                MapLayerToggleTile(
                    icon = AppIcons.LocationOn,
                    label = stringResource(Res.string.map_layer_all_stops),
                    hint = stringResource(Res.string.map_layer_all_stops_hint),
                    isEnabled = isAllBusStopsEnabled,
                    activeColor = MaterialTheme.colorScheme.primary,
                    onClick = onToggleAllBusStops,
                    modifier = Modifier.weight(1f),
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                MapLayerToggleTile(
                    icon = AppIcons.Subway,
                    label = stringResource(Res.string.map_layer_metro),
                    isEnabled = isMetroEnabled,
                    activeColor = MaterialTheme.colorScheme.secondary,
                    onClick = onToggleMetro,
                    modifier = Modifier.weight(1f),
                )
                MapLayerToggleTile(
                    icon = AppIcons.PedalBike,
                    label = stringResource(Res.string.map_layer_youbike),
                    isEnabled = isYouBikeEnabled,
                    activeColor = YouBikeGreenLight,
                    onClick = onToggleYouBike,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun MapLayerToggleTile(
    icon: ImageVector,
    label: String,
    isEnabled: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
    hint: String? = null,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isEnabled) {
            activeColor.copy(alpha = 0.14f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        },
        border = BorderStroke(
            width = if (isEnabled) 1.dp else 0.5.dp,
            color = if (isEnabled) {
                activeColor.copy(alpha = 0.7f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            },
        ),
        modifier = modifier
            .height(64.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isEnabled) activeColor else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (isEnabled) FontWeight.Bold else FontWeight.Medium,
                color = if (isEnabled) activeColor else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!hint.isNullOrBlank()) {
                Text(
                    text = hint,
                    fontSize = 9.sp,
                    lineHeight = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun MapTopBannersColumn(
    errorMessage: String?,
    modifier: Modifier = Modifier,
) {
    if (errorMessage == null) return
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier.webOverlayHitTarget("top_banners"),
    ) {
        MapErrorBanner(errorMessage = errorMessage)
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
