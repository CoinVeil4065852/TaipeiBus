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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.taipeibus.data.AppSettings
import com.example.taipeibus.data.ThemeMode
import com.example.taipeibus.data.YouBikeColorTier
import com.example.taipeibus.map.TileBundleStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class TileUpdateProgressState(
    val isUpdating: Boolean = false,
    val completedTiles: Int = 0,
    val totalTiles: Int = 0,
    val statusMessage: String? = null,
    val isError: Boolean = false,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    currentThemeMode: ThemeMode,
    isBusEnabled: Boolean,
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "設定",
                        fontWeight = FontWeight.Bold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = AppIcons.ArrowBack,
                            contentDescription = "返回地圖",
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
                            text = "外觀與深色模式",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = "同步切換應用程式介面與 3D 向量地圖的淺色／深色主題。",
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
                                        text = mode.displayLabel,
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
                    // Taipei Bus toggle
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
                                    text = "臺北市即時公車動態",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "於地圖顯示所有營運中公車位置、行駛方向與路線站牌（亦可從地圖右上角快速切換）。",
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

                    // YouBike toggle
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
                                text = "雙北 YouBike 2.0 / 2.0E 站點",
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
                        text = "放大地圖時顯示雙北 YouBike 站點：主圓顯示一般車數、右下小圓顯示可還空位數、上方閃電顯示電輔車數，並依一般車與空位數量自動變色。",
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
                                    text = tier.statusLabel,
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
                                    text = "3D 立體建築物設定",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "自訂地圖放大時 (Zoom ≥ 13.5) 的 3D 建築物顯示、不透明度與立體高度比例。",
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
                            text = "建築物不透明度",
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
                                                "$pct% (預設)"
                                            } else {
                                                "$pct%"
                                            },
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        )
                                    },
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "建築物立體高度比例",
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
                                                "$scalePct% (標準)"
                                            } else {
                                                "$scalePct%"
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
                            text = "各項資料獨立更新頻率",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = "分別調整公車即時位置、站牌預估到站、YouBike 站點車位與使用者 GPS 定位的自動更新間隔。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    IntervalSelectorSection(
                        title = "1. 公車即時位置更新頻率",
                        subtitle = "全臺北市營運中公車 GPS 座標與車頭方向更新週期",
                        optionsSeconds = AppSettings.AVAILABLE_BUS_INTERVALS_SEC,
                        selectedSeconds = busUpdateIntervalSeconds,
                        defaultSeconds = AppSettings.DEFAULT_BUS_UPDATE_INTERVAL_SEC,
                        onSelectSeconds = onSelectBusIntervalSeconds,
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(12.dp))

                    IntervalSelectorSection(
                        title = "2. 站牌預估到站時間 (ETA) 更新頻率",
                        subtitle = "點選公車或路線時，各站牌預估進站倒數時間之更新週期",
                        optionsSeconds = AppSettings.AVAILABLE_ETA_INTERVALS_SEC,
                        selectedSeconds = etaUpdateIntervalSeconds,
                        defaultSeconds = AppSettings.DEFAULT_ETA_UPDATE_INTERVAL_SEC,
                        onSelectSeconds = onSelectEtaIntervalSeconds,
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(12.dp))

                    IntervalSelectorSection(
                        title = "3. YouBike 站點車位更新頻率",
                        subtitle = "雙北 YouBike 2.0 / 2.0E 可借車輛與可還空位更新週期",
                        optionsSeconds = AppSettings.AVAILABLE_YOUBIKE_INTERVALS_SEC,
                        selectedSeconds = youBikeUpdateIntervalSeconds,
                        defaultSeconds = AppSettings.DEFAULT_YOUBIKE_UPDATE_INTERVAL_SEC,
                        onSelectSeconds = onSelectYouBikeIntervalSeconds,
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(12.dp))

                    IntervalSelectorSection(
                        title = "4. 使用者 GPS 定位更新頻率",
                        subtitle = "裝置目前位置藍點與跟隨定位鏡頭之感測更新週期",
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
                            text = "離線地圖圖磚管理 (OpenStreetMap 3D)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = "手動從 OpenFreeMap 重新下載並更新大台北地區最新 OpenStreetMap 向量圖磚與 3D 建築物資料。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    val sizeMb = remember(tileStatus?.fileSizeBytes) {
                        val bytes = tileStatus?.fileSizeBytes ?: 0L
                        if (bytes > 0L) String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0)) else "計算中"
                    }
                    val sourceLabel = if (tileStatus?.isCustomUpdated == true) {
                        "已手動更新之最新圖磚"
                    } else {
                        "應用程式內建離線圖磚"
                    }
                    val updatedDateText = if ((tileStatus?.isCustomUpdated == true) && (tileStatus.lastUpdatedMillis > 0L)) {
                        dateFormatter.format(Date(tileStatus.lastUpdatedMillis))
                    } else {
                        "內建預設版本"
                    }

                    Text(
                        text = "目前狀態：$sourceLabel ($sizeMb)",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = "上次手動更新：$updatedDateText",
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
                                "正在下載大台北 3D 圖磚：${tileUpdateProgress.completedTiles} / ${tileUpdateProgress.totalTiles} ($pct%)"
                            } else {
                                "正在連線圖磚伺服器…"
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
                                Text("取消更新")
                            }
                        } else {
                            Button(onClick = onStartManualTileUpdate) {
                                Icon(
                                    imageVector = AppIcons.CloudDownload,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("手動更新地圖圖磚")
                            }

                            if (tileStatus?.isCustomUpdated == true) {
                                OutlinedButton(onClick = onRestoreBundledTiles) {
                                    Text("還原內建圖磚")
                                }
                            }
                        }
                    }
                }
            }
        }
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
                                "每 $sec 秒 (預設)"
                            } else {
                                "每 $sec 秒"
                            },
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        )
                    },
                )
            }
        }
    }
}
