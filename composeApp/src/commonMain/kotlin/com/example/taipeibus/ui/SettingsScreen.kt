package com.example.taipeibus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.taipeibus.data.AppSettings
import com.example.taipeibus.data.ThemeMode
import com.example.taipeibus.data.YouBikeColorTier
import com.example.taipeibus.map.OfflineMapTier
import com.example.taipeibus.map.TileBundleStatus
import com.example.taipeibus.platform.PlatformBackHandler
import com.example.taipeibus.platform.WebFullscreenOverlayGuard
import com.example.taipeibus.platform.formatEpochTaipeiSlash
import com.example.taipeibus.platform.formatOneDecimal
import com.example.taipeibus.ui.components.LocalIsDesktopLayout
import com.example.taipeibus.update.AppUpdateState
import com.example.taipeibus.update.AppUpdateStatus
import org.jetbrains.compose.resources.stringResource
import taipeibus.composeapp.generated.resources.Res
import taipeibus.composeapp.generated.resources.cd_back_to_map
import taipeibus.composeapp.generated.resources.settings_3d_buildings_subtitle
import taipeibus.composeapp.generated.resources.settings_3d_buildings_title
import taipeibus.composeapp.generated.resources.settings_3d_height_scale_label
import taipeibus.composeapp.generated.resources.settings_3d_opacity_label
import taipeibus.composeapp.generated.resources.settings_about_open_attributions
import taipeibus.composeapp.generated.resources.settings_about_subtitle
import taipeibus.composeapp.generated.resources.settings_about_title
import taipeibus.composeapp.generated.resources.settings_about_version_format
import taipeibus.composeapp.generated.resources.settings_all_stops_subtitle
import taipeibus.composeapp.generated.resources.settings_all_stops_title
import taipeibus.composeapp.generated.resources.settings_bus_subtitle
import taipeibus.composeapp.generated.resources.settings_bus_title
import taipeibus.composeapp.generated.resources.settings_interval_option
import taipeibus.composeapp.generated.resources.settings_interval_option_default
import taipeibus.composeapp.generated.resources.settings_intervals_subtitle
import taipeibus.composeapp.generated.resources.settings_intervals_title
import taipeibus.composeapp.generated.resources.settings_metro_subtitle
import taipeibus.composeapp.generated.resources.settings_metro_title
import taipeibus.composeapp.generated.resources.settings_percent_default
import taipeibus.composeapp.generated.resources.settings_percent_standard
import taipeibus.composeapp.generated.resources.settings_percent_value
import taipeibus.composeapp.generated.resources.settings_theme_subtitle
import taipeibus.composeapp.generated.resources.settings_theme_title
import taipeibus.composeapp.generated.resources.settings_tiles_cache_size_format
import taipeibus.composeapp.generated.resources.settings_tiles_cancel_update
import taipeibus.composeapp.generated.resources.settings_tiles_clear_cache
import taipeibus.composeapp.generated.resources.settings_tiles_connecting
import taipeibus.composeapp.generated.resources.settings_tiles_delete_offline
import taipeibus.composeapp.generated.resources.settings_tiles_downloading_format
import taipeibus.composeapp.generated.resources.settings_tiles_last_updated_format
import taipeibus.composeapp.generated.resources.settings_tiles_mode_offline_format
import taipeibus.composeapp.generated.resources.settings_tiles_mode_streaming
import taipeibus.composeapp.generated.resources.settings_tiles_size_calculating
import taipeibus.composeapp.generated.resources.settings_tiles_start_download
import taipeibus.composeapp.generated.resources.settings_tiles_start_update
import taipeibus.composeapp.generated.resources.settings_tiles_subtitle
import taipeibus.composeapp.generated.resources.settings_tiles_tier_full_3d
import taipeibus.composeapp.generated.resources.settings_tiles_tier_standard
import taipeibus.composeapp.generated.resources.settings_tiles_title
import taipeibus.composeapp.generated.resources.settings_title
import taipeibus.composeapp.generated.resources.settings_youbike_subtitle
import taipeibus.composeapp.generated.resources.settings_youbike_title
import taipeibus.composeapp.generated.resources.update_action_install
import taipeibus.composeapp.generated.resources.update_action_view_format
import taipeibus.composeapp.generated.resources.update_available_format
import taipeibus.composeapp.generated.resources.update_check_button
import taipeibus.composeapp.generated.resources.update_checking
import taipeibus.composeapp.generated.resources.update_downloading_progress_format
import taipeibus.composeapp.generated.resources.update_status_error_format
import taipeibus.composeapp.generated.resources.update_up_to_date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    currentThemeMode: ThemeMode,
    isBusEnabled: Boolean,
    isAllBusStopsEnabled: Boolean,
    isMetroEnabled: Boolean,
    isYouBikeEnabled: Boolean,
    is3dBuildingsEnabled: Boolean,
    building3dOpacityPercent: Int,
    building3dHeightScalePercent: Int,
    userLocationUpdateIntervalSeconds: Int,
    tileStatus: TileBundleStatus?,
    tileUpdateProgress: TileUpdateProgressState,
    appVersionName: String,
    supportsOfflineTileManagement: Boolean,
    supportsInAppUpdate: Boolean = false,
    appUpdateState: AppUpdateState = AppUpdateState(),
    onSelectThemeMode: (ThemeMode) -> Unit,
    onToggleBus: (Boolean) -> Unit,
    onToggleAllBusStops: (Boolean) -> Unit,
    onToggleMetro: (Boolean) -> Unit,
    onToggleYouBike: (Boolean) -> Unit,
    onToggle3dBuildings: (Boolean) -> Unit,
    onSelectBuildingOpacityPercent: (Int) -> Unit,
    onSelectBuildingHeightScalePercent: (Int) -> Unit,
    onSelectUserLocationIntervalSeconds: (Int) -> Unit,
    onStartManualTileUpdate: (OfflineMapTier) -> Unit,
    onCancelTileUpdate: () -> Unit,
    onDeleteOfflineMap: () -> Unit,
    onClearStreamedTileCache: () -> Unit = {},
    onCheckForUpdate: () -> Unit = {},
    onOpenUpdateDialog: () -> Unit = {},
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PlatformBackHandler(onBack = onNavigateBack)
    WebFullscreenOverlayGuard(active = true)

    val isDesktop = LocalIsDesktopLayout.current
    var showAttributionDialog by remember { mutableStateOf(false) }
    var selectedOfflineTier by remember(tileStatus?.offlineTier) {
        mutableStateOf(tileStatus?.offlineTier ?: OfflineMapTier.TAIWAN_STANDARD)
    }

    val content: @Composable () -> Unit = {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(Res.string.settings_title),
                            fontWeight = FontWeight.Bold,
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                imageVector = if (isDesktop) AppIcons.Close else AppIcons.ArrowBack,
                                contentDescription = stringResource(Res.string.cd_back_to_map),
                            )
                        }
                    },
                )
            },
            modifier = Modifier.fillMaxSize(),
        ) { innerPadding ->
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                // Section 1: Dark Mode / Appearance Theme
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = AppIcons.DarkMode,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(Res.string.settings_theme_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = stringResource(Res.string.settings_theme_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ThemeMode.entries.forEach { mode ->
                                val selected = currentThemeMode == mode
                                FilterChip(
                                    selected = selected,
                                    onClick = { onSelectThemeMode(mode) },
                                    label = {
                                        Text(
                                            text = stringResource(mode.labelRes),
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }

                // Section 2: Map Features (Bus & YouBike Toggles + Compact YouBike Legend)
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = AppIcons.DirectionsBus,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = stringResource(Res.string.settings_bus_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = stringResource(Res.string.settings_bus_subtitle),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(
                                checked = isBusEnabled,
                                onCheckedChange = onToggleBus,
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = AppIcons.LocationOn,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = stringResource(Res.string.settings_all_stops_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = stringResource(Res.string.settings_all_stops_subtitle),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(
                                checked = isAllBusStopsEnabled,
                                onCheckedChange = onToggleAllBusStops,
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = AppIcons.Subway,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = stringResource(Res.string.settings_metro_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = stringResource(Res.string.settings_metro_subtitle),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(
                                checked = isMetroEnabled,
                                onCheckedChange = onToggleMetro,
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = AppIcons.PedalBike,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(Res.string.settings_youbike_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Switch(
                                checked = isYouBikeEnabled,
                                onCheckedChange = onToggleYouBike,
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = stringResource(Res.string.settings_youbike_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            YouBikeColorTier.entries.forEach { tier ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(Color(tier.badgeArgb)),
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = stringResource(tier.labelRes),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                // Section 3: 3D Buildings Settings
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = AppIcons.Domain,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = stringResource(Res.string.settings_3d_buildings_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = stringResource(Res.string.settings_3d_buildings_subtitle),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(
                                checked = is3dBuildingsEnabled,
                                onCheckedChange = onToggle3dBuildings,
                            )
                        }

                        if (is3dBuildingsEnabled) {
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = stringResource(Res.string.settings_3d_opacity_label),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                AppSettings.AVAILABLE_BUILDING_OPACITIES_PERCENT.forEach { pct ->
                                    val selected = building3dOpacityPercent == pct
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onSelectBuildingOpacityPercent(pct) },
                                        label = {
                                            Text(
                                                text = if (pct == AppSettings.DEFAULT_BUILDING_OPACITY_PERCENT) {
                                                    stringResource(
                                                        Res.string.settings_percent_default,
                                                        pct,
                                                    )
                                                } else {
                                                    stringResource(Res.string.settings_percent_value, pct)
                                                },
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                            )
                                        },
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = stringResource(Res.string.settings_3d_height_scale_label),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                AppSettings.AVAILABLE_BUILDING_HEIGHT_SCALES_PERCENT.forEach { scalePct ->
                                    val selected = building3dHeightScalePercent == scalePct
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onSelectBuildingHeightScalePercent(scalePct) },
                                        label = {
                                            Text(
                                                text = if (scalePct == AppSettings.DEFAULT_BUILDING_HEIGHT_SCALE_PERCENT) {
                                                    stringResource(
                                                        Res.string.settings_percent_standard,
                                                        scalePct,
                                                    )
                                                } else {
                                                    stringResource(
                                                        Res.string.settings_percent_value,
                                                        scalePct,
                                                    )
                                                },
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                // Section 4: On-Device User GPS Location Update Frequency
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = AppIcons.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(Res.string.settings_intervals_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = stringResource(Res.string.settings_intervals_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            AppSettings.AVAILABLE_USER_LOCATION_INTERVALS_SEC.forEach { sec ->
                                val selected = userLocationUpdateIntervalSeconds == sec
                                FilterChip(
                                    selected = selected,
                                    onClick = { onSelectUserLocationIntervalSeconds(sec) },
                                    label = {
                                        Text(
                                            text = if (sec == AppSettings.DEFAULT_USER_LOCATION_INTERVAL_SEC) {
                                                stringResource(Res.string.settings_interval_option_default, sec)
                                            } else {
                                                stringResource(Res.string.settings_interval_option, sec)
                                            },
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }

                // Section 5: Manual Map Tiles Update (Android only; hidden on web live vector tiles)
                if (supportsOfflineTileManagement) {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = AppIcons.CloudDownload,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(Res.string.settings_tiles_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            Text(
                                text = stringResource(Res.string.settings_tiles_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            val calculatingStr = stringResource(Res.string.settings_tiles_size_calculating)
                            val hasOfflineMap = tileStatus?.hasOfflineMap == true
                            val offlineSizeMb =
                                remember(tileStatus?.fileSizeBytes, calculatingStr) {
                                val bytes = tileStatus?.fileSizeBytes ?: 0L
                                if (bytes > 0L) {
                                    "${formatOneDecimal(bytes / (1024.0 * 1024.0))} MB"
                                } else {
                                    calculatingStr
                                }
                            }
                            val cacheBytes = tileStatus?.streamedCacheBytes ?: 0L
                            val cacheSizeMb = remember(cacheBytes) {
                                "${formatOneDecimal(cacheBytes / (1024.0 * 1024.0))} MB"
                            }

                            if (hasOfflineMap) {
                                val tierLabel = when (tileStatus.offlineTier) {
                                    OfflineMapTier.TAIWAN_FULL_3D ->
                                        stringResource(Res.string.settings_tiles_tier_full_3d)

                                    else -> stringResource(Res.string.settings_tiles_tier_standard)
                                }
                                Text(
                                    text = stringResource(
                                        Res.string.settings_tiles_mode_offline_format,
                                        tierLabel,
                                        offlineSizeMb,
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                if (tileStatus.lastUpdatedMillis > 0L) {
                                    Text(
                                        text = stringResource(
                                            Res.string.settings_tiles_last_updated_format,
                                            formatEpochTaipeiSlash(tileStatus.lastUpdatedMillis),
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            } else {
                                Text(
                                    text = stringResource(Res.string.settings_tiles_mode_streaming),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = stringResource(
                                        Res.string.settings_tiles_cache_size_format,
                                        cacheSizeMb,
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            if (!tileUpdateProgress.isUpdating) {
                                Spacer(modifier = Modifier.height(12.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    OfflineMapTier.entries.forEach { tier ->
                                        val selected = selectedOfflineTier == tier
                                        FilterChip(
                                            selected = selected,
                                            onClick = { selectedOfflineTier = tier },
                                            label = {
                                                Text(
                                                    text = when (tier) {
                                                        OfflineMapTier.TAIWAN_STANDARD ->
                                                            stringResource(Res.string.settings_tiles_tier_standard)

                                                        OfflineMapTier.TAIWAN_FULL_3D ->
                                                            stringResource(Res.string.settings_tiles_tier_full_3d)
                                                    },
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                                )
                                            },
                                        )
                                    }
                                }
                            }

                            if (tileUpdateProgress.isUpdating) {
                                Spacer(modifier = Modifier.height(14.dp))
                                val fraction = if (tileUpdateProgress.totalTiles > 0) {
                                    (tileUpdateProgress.completedTiles.toFloat() / tileUpdateProgress.totalTiles.toFloat())
                                        .coerceIn(0f, 1f)
                                } else {
                                    0f
                                }
                                if (tileUpdateProgress.totalTiles > 0) {
                                    LinearProgressIndicator(
                                        progress = { fraction },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                } else {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                val pct = (fraction * 100f).toInt()
                                Text(
                                    text = if (tileUpdateProgress.totalTiles > 0) {
                                        stringResource(
                                            Res.string.settings_tiles_downloading_format,
                                            tileUpdateProgress.completedTiles,
                                            tileUpdateProgress.totalTiles,
                                            pct,
                                        )
                                    } else {
                                        stringResource(Res.string.settings_tiles_connecting)
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }

                            val msg = tileUpdateProgress.statusMessage
                            if (!msg.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (tileUpdateProgress.isError) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                    fontWeight = FontWeight.Medium,
                                )
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (tileUpdateProgress.isUpdating) {
                                    OutlinedButton(onClick = onCancelTileUpdate) {
                                        Icon(
                                            imageVector = AppIcons.Close,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(stringResource(Res.string.settings_tiles_cancel_update))
                                    }
                                } else {
                                    Button(onClick = { onStartManualTileUpdate(selectedOfflineTier) }) {
                                        Icon(
                                            imageVector = AppIcons.CloudDownload,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            stringResource(
                                                if (hasOfflineMap) {
                                                    Res.string.settings_tiles_start_update
                                                } else {
                                                    Res.string.settings_tiles_start_download
                                                },
                                            ),
                                        )
                                    }

                                    if (hasOfflineMap) {
                                        OutlinedButton(onClick = onDeleteOfflineMap) {
                                            Text(stringResource(Res.string.settings_tiles_delete_offline))
                                        }
                                    } else if (cacheBytes > 0L) {
                                        OutlinedButton(onClick = onClearStreamedTileCache) {
                                            Text(stringResource(Res.string.settings_tiles_clear_cache))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // About, Data Sources & Open-Source Licenses Card
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = stringResource(Res.string.settings_about_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(Res.string.settings_about_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(
                                Res.string.settings_about_version_format,
                                appVersionName,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        if (supportsInAppUpdate) {
                            Spacer(modifier = Modifier.height(6.dp))
                            when (val upd = appUpdateState.status) {
                                AppUpdateStatus.Idle -> Unit
                                AppUpdateStatus.Checking -> {
                                    Text(
                                        text = stringResource(Res.string.update_checking),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }

                                is AppUpdateStatus.UpToDate -> {
                                    Text(
                                        text = stringResource(Res.string.update_up_to_date),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }

                                is AppUpdateStatus.UpdateAvailable -> {
                                    Text(
                                        text = stringResource(
                                            Res.string.update_available_format,
                                            upd.info.tagName,
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }

                                is AppUpdateStatus.Downloading -> {
                                    val total = upd.totalBytes.coerceAtLeast(upd.info.apkSizeBytes)
                                    val pct = if (total > 0L) {
                                        ((upd.bytesDownloaded * 100L) / total).toInt()
                                            .coerceIn(0, 100)
                                    } else {
                                        0
                                    }
                                    Text(
                                        text = stringResource(
                                            Res.string.update_downloading_progress_format,
                                            "${formatOneDecimal(upd.bytesDownloaded / (1024.0 * 1024.0))} MB",
                                            "${formatOneDecimal(total / (1024.0 * 1024.0))} MB",
                                            pct,
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }

                                is AppUpdateStatus.NeedsInstallPermission,
                                is AppUpdateStatus.ReadyToInstall,
                                    -> {
                                    Text(
                                        text = stringResource(Res.string.update_action_install),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }

                                is AppUpdateStatus.Error -> {
                                    Text(
                                        text = stringResource(
                                            Res.string.update_status_error_format,
                                            upd.message,
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (supportsInAppUpdate) {
                                when (val upd = appUpdateState.status) {
                                    is AppUpdateStatus.UpdateAvailable -> {
                                        Button(onClick = onOpenUpdateDialog) {
                                            Text(
                                                stringResource(
                                                    Res.string.update_action_view_format,
                                                    upd.info.tagName,
                                                ),
                                            )
                                        }
                                    }

                                    is AppUpdateStatus.Downloading,
                                    is AppUpdateStatus.NeedsInstallPermission,
                                    is AppUpdateStatus.ReadyToInstall,
                                        -> {
                                        Button(onClick = onOpenUpdateDialog) {
                                            Text(stringResource(Res.string.update_action_install))
                                        }
                                    }

                                    else -> {
                                        Button(
                                            onClick = onCheckForUpdate,
                                            enabled = appUpdateState.status !is AppUpdateStatus.Checking,
                                        ) {
                                            Text(stringResource(Res.string.update_check_button))
                                        }
                                    }
                                }
                            }
                            OutlinedButton(onClick = { showAttributionDialog = true }) {
                                Text(stringResource(Res.string.settings_about_open_attributions))
                            }
                        }
                    }
                }
            }
        }
    }

    if (isDesktop) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.35f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onNavigateBack,
                )
                .padding(24.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 8.dp,
                shadowElevation = 18.dp,
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .heightIn(max = 780.dp)
                    .fillMaxWidth()
                    .clickable(enabled = false, onClick = {}),
            ) {
                content()
            }
        }
    } else {
        Box(modifier = modifier.fillMaxSize()) {
            content()
        }
    }

    if (showAttributionDialog) {
        AttributionAndLicensesDialog(
            appVersionName = appVersionName,
            onDismiss = { showAttributionDialog = false },
        )
    }
}
