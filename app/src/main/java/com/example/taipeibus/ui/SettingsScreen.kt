package com.example.taipeibus.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.taipeibus.BuildConfig
import com.example.taipeibus.R
import com.example.taipeibus.data.AppSettings
import com.example.taipeibus.data.ThemeMode
import com.example.taipeibus.data.YouBikeColorTier
import com.example.taipeibus.map.TileBundleStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    currentThemeMode: ThemeMode,
    isBusEnabled: Boolean,
    isMetroEnabled: Boolean,
    isYouBikeEnabled: Boolean,
    is3dBuildingsEnabled: Boolean,
    building3dOpacityPercent: Int,
    building3dHeightScalePercent: Int,
    busUpdateIntervalSeconds: Int,
    etaUpdateIntervalSeconds: Int,
    youBikeUpdateIntervalSeconds: Int,
    userLocationUpdateIntervalSeconds: Int,
    tileStatus: TileBundleStatus?,
    tileUpdateProgress: TileUpdateProgressState,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onToggleBus: (Boolean) -> Unit,
    onToggleMetro: (Boolean) -> Unit,
    onToggleYouBike: (Boolean) -> Unit,
    onToggle3dBuildings: (Boolean) -> Unit,
    onSelectBuildingOpacityPercent: (Int) -> Unit,
    onSelectBuildingHeightScalePercent: (Int) -> Unit,
    onSelectBusIntervalSeconds: (Int) -> Unit,
    onSelectEtaIntervalSeconds: (Int) -> Unit,
    onSelectYouBikeIntervalSeconds: (Int) -> Unit,
    onSelectUserLocationIntervalSeconds: (Int) -> Unit,
    onStartManualTileUpdate: () -> Unit,
    onCancelTileUpdate: () -> Unit,
    onRestoreBundledTiles: () -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onNavigateBack)

    val dateFormatter = remember {
        SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.TAIWAN)
    }
    var showAttributionDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.settings_title),
                        fontWeight = FontWeight.Bold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = AppIcons.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back_to_map),
                        )
                    }
                },
            )
        },
        modifier = modifier.fillMaxSize(),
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
                            text = stringResource(R.string.settings_theme_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = stringResource(R.string.settings_theme_subtitle),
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
                                    text = stringResource(R.string.settings_bus_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = stringResource(R.string.settings_bus_subtitle),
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
                                imageVector = AppIcons.Subway,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = stringResource(R.string.settings_metro_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = stringResource(R.string.settings_metro_subtitle),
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
                                text = stringResource(R.string.settings_youbike_title),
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
                        text = stringResource(R.string.settings_youbike_subtitle),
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
                                    text = stringResource(R.string.settings_3d_buildings_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = stringResource(R.string.settings_3d_buildings_subtitle),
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
                            text = stringResource(R.string.settings_3d_opacity_label),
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
                                                    R.string.settings_percent_default,
                                                    pct
                                                )
                                            } else {
                                                stringResource(R.string.settings_percent_value, pct)
                                            },
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        )
                                    },
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.settings_3d_height_scale_label),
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
                                                    R.string.settings_percent_standard,
                                                    scalePct
                                                )
                                            } else {
                                                stringResource(
                                                    R.string.settings_percent_value,
                                                    scalePct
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

            // Section 4: Decoupled Individual Location & Data Update Frequencies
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
                            text = stringResource(R.string.settings_intervals_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = stringResource(R.string.settings_intervals_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    IntervalSelectorSection(
                        title = stringResource(R.string.settings_interval_bus_title),
                        subtitle = stringResource(R.string.settings_interval_bus_subtitle),
                        optionsSeconds = AppSettings.AVAILABLE_BUS_INTERVALS_SEC,
                        selectedSeconds = busUpdateIntervalSeconds,
                        defaultSeconds = AppSettings.DEFAULT_BUS_UPDATE_INTERVAL_SEC,
                        onSelectSeconds = onSelectBusIntervalSeconds,
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(12.dp))

                    IntervalSelectorSection(
                        title = stringResource(R.string.settings_interval_eta_title),
                        subtitle = stringResource(R.string.settings_interval_eta_subtitle),
                        optionsSeconds = AppSettings.AVAILABLE_ETA_INTERVALS_SEC,
                        selectedSeconds = etaUpdateIntervalSeconds,
                        defaultSeconds = AppSettings.DEFAULT_ETA_UPDATE_INTERVAL_SEC,
                        onSelectSeconds = onSelectEtaIntervalSeconds,
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(12.dp))

                    IntervalSelectorSection(
                        title = stringResource(R.string.settings_interval_youbike_title),
                        subtitle = stringResource(R.string.settings_interval_youbike_subtitle),
                        optionsSeconds = AppSettings.AVAILABLE_YOUBIKE_INTERVALS_SEC,
                        selectedSeconds = youBikeUpdateIntervalSeconds,
                        defaultSeconds = AppSettings.DEFAULT_YOUBIKE_UPDATE_INTERVAL_SEC,
                        onSelectSeconds = onSelectYouBikeIntervalSeconds,
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(12.dp))

                    IntervalSelectorSection(
                        title = stringResource(R.string.settings_interval_location_title),
                        subtitle = stringResource(R.string.settings_interval_location_subtitle),
                        optionsSeconds = AppSettings.AVAILABLE_USER_LOCATION_INTERVALS_SEC,
                        selectedSeconds = userLocationUpdateIntervalSeconds,
                        defaultSeconds = AppSettings.DEFAULT_USER_LOCATION_INTERVAL_SEC,
                        onSelectSeconds = onSelectUserLocationIntervalSeconds,
                    )
                }
            }

            // Section 5: Manual Map Tiles Update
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
                            text = stringResource(R.string.settings_tiles_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = stringResource(R.string.settings_tiles_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    val calculatingStr = stringResource(R.string.settings_tiles_size_calculating)
                    val sizeMb = remember(tileStatus?.fileSizeBytes, calculatingStr) {
                        val bytes = tileStatus?.fileSizeBytes ?: 0L
                        if (bytes > 0L) String.format(
                            Locale.US,
                            "%.2f MB",
                            bytes / (1024.0 * 1024.0)
                        ) else calculatingStr
                    }
                    val sourceLabel = if (tileStatus?.isCustomUpdated == true) {
                        stringResource(R.string.settings_tiles_source_custom)
                    } else {
                        stringResource(R.string.settings_tiles_source_bundled)
                    }
                    val updatedDateText = if ((tileStatus?.isCustomUpdated == true) && (tileStatus.lastUpdatedMillis > 0L)) {
                        dateFormatter.format(Date(tileStatus.lastUpdatedMillis))
                    } else {
                        stringResource(R.string.settings_tiles_updated_bundled_default)
                    }

                    Text(
                        text = stringResource(
                            R.string.settings_tiles_status_format,
                            sourceLabel,
                            sizeMb
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = stringResource(
                            R.string.settings_tiles_last_updated_format,
                            updatedDateText
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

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
                                    R.string.settings_tiles_downloading_format,
                                    tileUpdateProgress.completedTiles,
                                    tileUpdateProgress.totalTiles,
                                    pct,
                                )
                            } else {
                                stringResource(R.string.settings_tiles_connecting)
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

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (tileUpdateProgress.isUpdating) {
                            OutlinedButton(onClick = onCancelTileUpdate) {
                                Icon(
                                    imageVector = AppIcons.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.settings_tiles_cancel_update))
                            }
                        } else {
                            Button(onClick = onStartManualTileUpdate) {
                                Icon(
                                    imageVector = AppIcons.CloudDownload,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.settings_tiles_start_update))
                            }

                            if (tileStatus?.isCustomUpdated == true) {
                                OutlinedButton(onClick = onRestoreBundledTiles) {
                                    Text(stringResource(R.string.settings_tiles_restore_bundled))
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
                        text = stringResource(R.string.settings_about_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.settings_about_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(
                            R.string.settings_about_version_format,
                            BuildConfig.VERSION_NAME,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(onClick = { showAttributionDialog = true }) {
                        Text(stringResource(R.string.settings_about_open_attributions))
                    }
                }
            }
        }
    }

    if (showAttributionDialog) {
        AttributionAndLicensesDialog(
            onDismiss = { showAttributionDialog = false },
        )
    }
}

@Composable
private fun IntervalSelectorSection(
    title: String,
    subtitle: String,
    optionsSeconds: List<Int>,
    selectedSeconds: Int,
    defaultSeconds: Int,
    onSelectSeconds: (Int) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            optionsSeconds.forEach { sec ->
                val selected = selectedSeconds == sec
                FilterChip(
                    selected = selected,
                    onClick = { onSelectSeconds(sec) },
                    label = {
                        Text(
                            text = if (sec == defaultSeconds) {
                                stringResource(R.string.settings_interval_option_default, sec)
                            } else {
                                stringResource(R.string.settings_interval_option, sec)
                            },
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        )
                    },
                )
            }
        }
    }
}
