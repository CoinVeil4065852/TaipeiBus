package com.example.taipeibus.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.taipeibus.data.BusInfo
import com.example.taipeibus.data.BusRouteMeta
import com.example.taipeibus.data.FavoriteGroup
import com.example.taipeibus.data.FavoriteItem
import com.example.taipeibus.data.FavoriteItemType
import com.example.taipeibus.data.RouteActiveCountInfo
import com.example.taipeibus.platform.PlatformBackHandler
import com.example.taipeibus.platform.WebFullscreenOverlayGuard
import com.example.taipeibus.ui.bus.BusOccupancyPill
import com.example.taipeibus.ui.bus.TaiwanBusLicensePlateBadge
import com.example.taipeibus.ui.components.LocalIsDesktopLayout
import com.example.taipeibus.ui.theme.BusBadgeOrange
import com.example.taipeibus.ui.theme.PinnedAccentYellow
import com.example.taipeibus.ui.theme.PinnedPurple
import com.example.taipeibus.ui.theme.PinnedPurpleIconDark
import com.example.taipeibus.ui.theme.PinnedPurpleIconLight
import com.example.taipeibus.ui.theme.YouBikeGreenDark
import com.example.taipeibus.ui.theme.YouBikeGreenLight
import com.example.taipeibus.ui.theme.isAppInDarkTheme
import com.example.taipeibus.ui.util.endpointsLabel
import org.jetbrains.compose.resources.stringResource
import taipeibus.composeapp.generated.resources.Res
import taipeibus.composeapp.generated.resources.cd_back_to_map
import taipeibus.composeapp.generated.resources.cd_favorite_bus
import taipeibus.composeapp.generated.resources.cd_favorite_line
import taipeibus.composeapp.generated.resources.cd_pin_favorite_item
import taipeibus.composeapp.generated.resources.cd_remove_favorite_item
import taipeibus.composeapp.generated.resources.cd_unfavorite_bus
import taipeibus.composeapp.generated.resources.cd_unfavorite_line
import taipeibus.composeapp.generated.resources.cd_unpin_bus
import taipeibus.composeapp.generated.resources.cd_unpin_favorite_item
import taipeibus.composeapp.generated.resources.cd_unpin_line
import taipeibus.composeapp.generated.resources.collections_action_cancel
import taipeibus.composeapp.generated.resources.collections_action_confirm
import taipeibus.composeapp.generated.resources.collections_action_delete
import taipeibus.composeapp.generated.resources.collections_action_done
import taipeibus.composeapp.generated.resources.collections_action_rename
import taipeibus.composeapp.generated.resources.collections_add_group
import taipeibus.composeapp.generated.resources.collections_bus_offline
import taipeibus.composeapp.generated.resources.collections_clear_all_pinned
import taipeibus.composeapp.generated.resources.collections_favorites_empty_subtitle
import taipeibus.composeapp.generated.resources.collections_favorites_empty_title
import taipeibus.composeapp.generated.resources.collections_group_add_items
import taipeibus.composeapp.generated.resources.collections_group_add_items_button
import taipeibus.composeapp.generated.resources.collections_group_create_title
import taipeibus.composeapp.generated.resources.collections_group_delete_confirm_body
import taipeibus.composeapp.generated.resources.collections_group_delete_title
import taipeibus.composeapp.generated.resources.collections_group_empty
import taipeibus.composeapp.generated.resources.collections_group_item_count
import taipeibus.composeapp.generated.resources.collections_group_name_placeholder
import taipeibus.composeapp.generated.resources.collections_group_pin_all
import taipeibus.composeapp.generated.resources.collections_group_rename_title
import taipeibus.composeapp.generated.resources.collections_group_unpin_all
import taipeibus.composeapp.generated.resources.collections_item_type_bus
import taipeibus.composeapp.generated.resources.collections_item_type_line
import taipeibus.composeapp.generated.resources.collections_item_type_stop
import taipeibus.composeapp.generated.resources.collections_pinned_buses_section
import taipeibus.composeapp.generated.resources.collections_pinned_empty_subtitle
import taipeibus.composeapp.generated.resources.collections_pinned_empty_title
import taipeibus.composeapp.generated.resources.collections_pinned_lines_section
import taipeibus.composeapp.generated.resources.collections_tab_favorites
import taipeibus.composeapp.generated.resources.collections_tab_pinned
import taipeibus.composeapp.generated.resources.collections_title
import taipeibus.composeapp.generated.resources.favorite_picker_create_and_add
import taipeibus.composeapp.generated.resources.favorite_picker_new_group_placeholder
import taipeibus.composeapp.generated.resources.favorite_picker_title
import taipeibus.composeapp.generated.resources.search_line_active_count

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionsScreen(
    initialTab: Int,
    pinnedLineKeys: Set<String>,
    pinnedLineNames: Map<String, String>,
    pinnedBusIds: Set<String>,
    busesById: Map<String, BusInfo>,
    allRoutes: List<BusRouteMeta>,
    routeActiveCounts: Map<Int, RouteActiveCountInfo>,
    favoriteGroups: List<FavoriteGroup>,
    allFavoritedKeys: Set<String>,
    onSelectPinnedLine: (String) -> Unit,
    onUnpinLine: (String) -> Unit,
    onSelectPinnedBus: (String) -> Unit,
    onUnpinBus: (String) -> Unit,
    onTogglePinLine: (String) -> Unit,
    onTogglePinBus: (String) -> Unit,
    onClearAllPinned: () -> Unit,
    onOpenFavoritePicker: (FavoriteItem) -> Unit,
    onCreateGroup: (String) -> Unit,
    onRenameGroup: (String, String) -> Unit,
    onDeleteGroup: (String) -> Unit,
    onTogglePinGroup: (String) -> Unit,
    onRemoveItemFromGroup: (String, String) -> Unit,
    onAddItemsToGroup: (String) -> Unit,
    onOpenFavoriteItem: (FavoriteItem) -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    WebFullscreenOverlayGuard(active = true)
    PlatformBackHandler(enabled = true) {
        onNavigateBack()
    }

    val isDesktop = LocalIsDesktopLayout.current
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 1)) }
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var groupToRename by remember { mutableStateOf<FavoriteGroup?>(null) }
    var groupToDelete by remember { mutableStateOf<FavoriteGroup?>(null) }

    val totalPinnedCount = pinnedLineKeys.size + pinnedBusIds.size
    val routesByKey = remember(allRoutes) {
        allRoutes.associateBy { it.keyString }
    }

    val scaffoldContent: @Composable () -> Unit = {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(Res.string.collections_title),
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
                    actions = {
                        if (selectedTab == 0 && totalPinnedCount > 0) {
                            TextButton(onClick = onClearAllPinned) {
                                Text(stringResource(Res.string.collections_clear_all_pinned))
                            }
                        } else if (selectedTab == 1) {
                            TextButton(onClick = { showCreateGroupDialog = true }) {
                                Icon(
                                    imageVector = AppIcons.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(Res.string.collections_add_group))
                            }
                        }
                    },
                )
            },
            modifier = Modifier.fillMaxSize(),
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                PrimaryTabRow(selectedTabIndex = selectedTab) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = {
                            Text(
                                text = stringResource(
                                    Res.string.collections_tab_pinned,
                                    totalPinnedCount
                                ),
                                fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                            )
                        },
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = {
                            Text(
                                text = stringResource(
                                    Res.string.collections_tab_favorites,
                                    favoriteGroups.size,
                                ),
                                fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                            )
                        },
                    )
                }

                if (selectedTab == 0) {
                    PinnedItemsTabContent(
                        pinnedLineKeys = pinnedLineKeys,
                        pinnedLineNames = pinnedLineNames,
                        pinnedBusIds = pinnedBusIds,
                        busesById = busesById,
                        routesByKey = routesByKey,
                        routeActiveCounts = routeActiveCounts,
                        allFavoritedKeys = allFavoritedKeys,
                        onSelectPinnedLine = onSelectPinnedLine,
                        onUnpinLine = onUnpinLine,
                        onSelectPinnedBus = onSelectPinnedBus,
                        onUnpinBus = onUnpinBus,
                        onOpenFavoritePicker = onOpenFavoritePicker,
                    )
                } else {
                    FavoriteGroupsTabContent(
                        favoriteGroups = favoriteGroups,
                        pinnedLineKeys = pinnedLineKeys,
                        pinnedBusIds = pinnedBusIds,
                        onAddGroupClick = { showCreateGroupDialog = true },
                        onTogglePinGroup = onTogglePinGroup,
                        onRenameGroupClick = { groupToRename = it },
                        onDeleteGroupClick = { groupToDelete = it },
                        onOpenFavoriteItem = onOpenFavoriteItem,
                        onTogglePinLine = onTogglePinLine,
                        onTogglePinBus = onTogglePinBus,
                        onAddItemsToGroup = onAddItemsToGroup,
                        onRemoveItem = onRemoveItemFromGroup,
                    )
                }
            }
        }
    }

    if (isDesktop) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.32f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onNavigateBack,
                )
                .padding(24.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                tonalElevation = 8.dp,
                shadowElevation = 24.dp,
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .heightIn(max = 820.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            ) {
                scaffoldContent()
            }
        }
    } else {
        Surface(modifier = modifier.fillMaxSize()) {
            scaffoldContent()
        }
    }

    if (showCreateGroupDialog) {
        GroupNameInputDialog(
            title = stringResource(Res.string.collections_group_create_title),
            initialName = "",
            onConfirm = { name ->
                onCreateGroup(name)
                showCreateGroupDialog = false
            },
            onDismiss = { showCreateGroupDialog = false },
        )
    }

    val renameTarget = groupToRename
    if (renameTarget != null) {
        GroupNameInputDialog(
            title = stringResource(Res.string.collections_group_rename_title),
            initialName = renameTarget.name,
            onConfirm = { name ->
                onRenameGroup(renameTarget.id, name)
                groupToRename = null
            },
            onDismiss = { groupToRename = null },
        )
    }

    val deleteTarget = groupToDelete
    if (deleteTarget != null) {
        WebFullscreenOverlayGuard(active = true)
        AlertDialog(
            onDismissRequest = { groupToDelete = null },
            title = {
                Text(
                    text = stringResource(Res.string.collections_group_delete_title),
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Text(
                    text = stringResource(
                        Res.string.collections_group_delete_confirm_body,
                        deleteTarget.name,
                    ),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteGroup(deleteTarget.id)
                        groupToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(stringResource(Res.string.collections_action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { groupToDelete = null }) {
                    Text(stringResource(Res.string.collections_action_cancel))
                }
            },
        )
    }
}

@Composable
private fun PinnedItemsTabContent(
    pinnedLineKeys: Set<String>,
    pinnedLineNames: Map<String, String>,
    pinnedBusIds: Set<String>,
    busesById: Map<String, BusInfo>,
    routesByKey: Map<String, BusRouteMeta>,
    routeActiveCounts: Map<Int, RouteActiveCountInfo>,
    allFavoritedKeys: Set<String>,
    onSelectPinnedLine: (String) -> Unit,
    onUnpinLine: (String) -> Unit,
    onSelectPinnedBus: (String) -> Unit,
    onUnpinBus: (String) -> Unit,
    onOpenFavoritePicker: (FavoriteItem) -> Unit,
) {
    val lineList = remember(pinnedLineKeys) { pinnedLineKeys.toList() }
    val busList = remember(pinnedBusIds) { pinnedBusIds.toList() }
    val isDark = isAppInDarkTheme()
    val activeGreenText = if (isDark) YouBikeGreenDark else YouBikeGreenLight

    if (lineList.isEmpty() && busList.isEmpty()) {
        EmptyStateBlock(
            icon = AppIcons.PushPinOutlined,
            title = stringResource(Res.string.collections_pinned_empty_title),
            subtitle = stringResource(Res.string.collections_pinned_empty_subtitle),
        )
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (lineList.isNotEmpty()) {
            item(key = "header_pinned_lines") {
                Text(
                    text = stringResource(
                        Res.string.collections_pinned_lines_section,
                        lineList.size
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            items(items = lineList, key = { "pin_line_$it" }) { lineKey ->
                val meta = routesByKey[lineKey]
                val routeName = pinnedLineNames[lineKey] ?: meta?.nameZh ?: lineKey
                val endpoints = meta?.endpointsLabel().orEmpty()
                val activeCount = (meta?.id ?: lineKey.toIntOrNull())
                    ?.let { routeActiveCounts[it]?.totalCount } ?: 0
                val favItem = FavoriteItem(
                    type = FavoriteItemType.LINE,
                    key = lineKey,
                    label = routeName,
                    subtitle = endpoints,
                )
                val isFav = allFavoritedKeys.contains(favItem.uniqueId)

                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelectPinnedLine(lineKey) },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = PinnedPurple,
                        ) {
                            Text(
                                text = routeName,
                                color = Color.White,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            if (endpoints.isNotBlank()) {
                                Text(
                                    text = endpoints,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (activeCount > 0) {
                                Text(
                                    text = stringResource(
                                        Res.string.search_line_active_count,
                                        activeCount
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = activeGreenText,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        IconButton(onClick = { onOpenFavoritePicker(favItem) }) {
                            Icon(
                                imageVector = if (isFav) AppIcons.Star else AppIcons.StarBorder,
                                contentDescription = stringResource(
                                    if (isFav) Res.string.cd_unfavorite_line else Res.string.cd_favorite_line,
                                ),
                                tint = if (isFav) PinnedAccentYellow else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        IconButton(onClick = { onUnpinLine(lineKey) }) {
                            Icon(
                                imageVector = AppIcons.PushPin,
                                contentDescription = stringResource(Res.string.cd_unpin_line),
                                tint = if (isDark) PinnedPurpleIconDark else PinnedPurpleIconLight,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }

        if (busList.isNotEmpty()) {
            item(key = "header_pinned_buses") {
                Text(
                    text = stringResource(
                        Res.string.collections_pinned_buses_section,
                        busList.size
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = if (lineList.isNotEmpty()) 8.dp else 0.dp),
                )
            }
            items(items = busList, key = { "pin_bus_$it" }) { busId ->
                val bus = busesById[busId]
                val favItem = FavoriteItem(
                    type = FavoriteItemType.BUS,
                    key = busId,
                    label = busId,
                    subtitle = bus?.routeName.orEmpty(),
                )
                val isFav = allFavoritedKeys.contains(favItem.uniqueId)

                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelectPinnedBus(busId) },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                    ) {
                        TaiwanBusLicensePlateBadge(plateNumber = busId)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = bus?.routeName
                                    ?: stringResource(Res.string.collections_bus_offline),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (bus != null) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (bus != null) {
                                BusOccupancyPill(
                                    occupancyLevel = bus.occupancyLevel,
                                    passengerCount = null,
                                    showPassengerCount = false,
                                )
                            }
                        }
                        IconButton(onClick = { onOpenFavoritePicker(favItem) }) {
                            Icon(
                                imageVector = if (isFav) AppIcons.Star else AppIcons.StarBorder,
                                contentDescription = stringResource(
                                    if (isFav) Res.string.cd_unfavorite_bus else Res.string.cd_favorite_bus,
                                ),
                                tint = if (isFav) PinnedAccentYellow else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        IconButton(onClick = { onUnpinBus(busId) }) {
                            Icon(
                                imageVector = AppIcons.PushPin,
                                contentDescription = stringResource(Res.string.cd_unpin_bus),
                                tint = if (isDark) PinnedPurpleIconDark else PinnedPurpleIconLight,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FavoriteGroupsTabContent(
    favoriteGroups: List<FavoriteGroup>,
    pinnedLineKeys: Set<String>,
    pinnedBusIds: Set<String>,
    onAddGroupClick: () -> Unit,
    onTogglePinGroup: (String) -> Unit,
    onRenameGroupClick: (FavoriteGroup) -> Unit,
    onDeleteGroupClick: (FavoriteGroup) -> Unit,
    onOpenFavoriteItem: (FavoriteItem) -> Unit,
    onTogglePinLine: (String) -> Unit,
    onTogglePinBus: (String) -> Unit,
    onAddItemsToGroup: (String) -> Unit,
    onRemoveItem: (String, String) -> Unit,
) {
    if (favoriteGroups.isEmpty()) {
        EmptyStateBlock(
            icon = AppIcons.Folder,
            title = stringResource(Res.string.collections_favorites_empty_title),
            subtitle = stringResource(Res.string.collections_favorites_empty_subtitle),
            actionLabel = stringResource(Res.string.collections_add_group),
            onActionClick = onAddGroupClick,
        )
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(items = favoriteGroups, key = { it.id }) { group ->
            val fullyPinned = group.isFullyPinned(pinnedLineKeys, pinnedBusIds)
            val canBatchPin = group.pinnableCount > 0

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                border = if (fullyPinned) {
                    BorderStroke(1.dp, PinnedPurple.copy(alpha = 0.5f))
                } else {
                    null
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            imageVector = AppIcons.Folder,
                            contentDescription = null,
                            tint = if (fullyPinned) PinnedPurple else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = group.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = stringResource(
                                    Res.string.collections_group_item_count,
                                    group.items.size,
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (canBatchPin) {
                            FilledTonalButton(
                                onClick = { onTogglePinGroup(group.id) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                colors = if (fullyPinned) {
                                    ButtonDefaults.filledTonalButtonColors(
                                        containerColor = PinnedPurple,
                                        contentColor = Color.White,
                                    )
                                } else {
                                    ButtonDefaults.filledTonalButtonColors()
                                },
                                modifier = Modifier.height(32.dp),
                            ) {
                                Icon(
                                    imageVector = if (fullyPinned) AppIcons.PushPin else AppIcons.PushPinOutlined,
                                    contentDescription = null,
                                    tint = if (fullyPinned) PinnedAccentYellow else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = stringResource(
                                        if (fullyPinned) {
                                            Res.string.collections_group_unpin_all
                                        } else {
                                            Res.string.collections_group_pin_all
                                        },
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        IconButton(
                            onClick = { onAddItemsToGroup(group.id) },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                imageVector = AppIcons.Add,
                                contentDescription = stringResource(Res.string.collections_group_add_items),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        IconButton(
                            onClick = { onRenameGroupClick(group) },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                imageVector = AppIcons.Edit,
                                contentDescription = stringResource(Res.string.collections_action_rename),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                        IconButton(
                            onClick = { onDeleteGroupClick(group) },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                imageVector = AppIcons.Delete,
                                contentDescription = stringResource(Res.string.collections_action_delete),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                        thickness = 0.5.dp,
                    )

                    if (group.items.isEmpty()) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 10.dp),
                        ) {
                            Text(
                                text = stringResource(Res.string.collections_group_empty),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            FilledTonalButton(
                                onClick = { onAddItemsToGroup(group.id) },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.height(34.dp),
                            ) {
                                Icon(
                                    imageVector = AppIcons.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(Res.string.collections_group_add_items_button),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    } else {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(top = 6.dp),
                        ) {
                            for (item in group.items) {
                                FavoriteGroupItemRow(
                                    item = item,
                                    isPinned = when (item.type) {
                                        FavoriteItemType.LINE -> pinnedLineKeys.contains(item.key)
                                        FavoriteItemType.BUS -> pinnedBusIds.contains(item.key)
                                        FavoriteItemType.STOP -> false
                                    },
                                    onOpen = { onOpenFavoriteItem(item) },
                                    onTogglePin = when (item.type) {
                                        FavoriteItemType.LINE -> {
                                            { onTogglePinLine(item.key) }
                                        }

                                        FavoriteItemType.BUS -> {
                                            { onTogglePinBus(item.key) }
                                        }

                                        FavoriteItemType.STOP -> null
                                    },
                                    onRemove = { onRemoveItem(group.id, item.uniqueId) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FavoriteGroupItemRow(
    item: FavoriteItem,
    isPinned: Boolean,
    onOpen: () -> Unit,
    onTogglePin: (() -> Unit)?,
    onRemove: () -> Unit,
) {
    val isDark = isAppInDarkTheme()
    val typeLabel = when (item.type) {
        FavoriteItemType.LINE -> stringResource(Res.string.collections_item_type_line)
        FavoriteItemType.BUS -> stringResource(Res.string.collections_item_type_bus)
        FavoriteItemType.STOP -> stringResource(Res.string.collections_item_type_stop)
    }
    val badgeColor = when (item.type) {
        FavoriteItemType.LINE -> if (isPinned) PinnedPurple else BusBadgeOrange
        FavoriteItemType.BUS -> if (isPinned) PinnedPurple else MaterialTheme.colorScheme.secondary
        FavoriteItemType.STOP -> MaterialTheme.colorScheme.primary
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onOpen)
            .padding(start = 4.dp, end = 0.dp, top = 6.dp, bottom = 6.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = badgeColor,
        ) {
            Text(
                text = typeLabel,
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.subtitle.isNotBlank()) {
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (onTogglePin != null) {
            IconButton(
                onClick = onTogglePin,
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    imageVector = if (isPinned) AppIcons.PushPin else AppIcons.PushPinOutlined,
                    contentDescription = stringResource(
                        if (isPinned) Res.string.cd_unpin_favorite_item else Res.string.cd_pin_favorite_item,
                    ),
                    tint = if (isPinned) {
                        if (isDark) PinnedPurpleIconDark else PinnedPurpleIconLight
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        IconButton(
            onClick = onRemove,
            modifier = Modifier.size(34.dp),
        ) {
            Icon(
                imageVector = AppIcons.Close,
                contentDescription = stringResource(Res.string.cd_remove_favorite_item),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}

@Composable
private fun EmptyStateBlock(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
            modifier = Modifier.size(44.dp),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (actionLabel != null && onActionClick != null) {
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onActionClick) {
                Icon(
                    imageVector = AppIcons.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun GroupNameInputDialog(
    title: String,
    initialName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    WebFullscreenOverlayGuard(active = true)
    var text by remember(initialName) { mutableStateOf(initialName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(stringResource(Res.string.collections_group_name_placeholder)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(text.trim()) },
                enabled = text.isNotBlank(),
            ) {
                Text(stringResource(Res.string.collections_action_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.collections_action_cancel))
            }
        },
    )
}

@Composable
fun FavoriteGroupPickerDialog(
    item: FavoriteItem,
    groups: List<FavoriteGroup>,
    onToggleInGroup: (String, FavoriteItem) -> Unit,
    onCreateGroupAndAdd: (String, FavoriteItem) -> Unit,
    onDismiss: () -> Unit,
) {
    WebFullscreenOverlayGuard(active = true)
    var newGroupName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = stringResource(Res.string.favorite_picker_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (item.subtitle.isNotBlank()) "${item.label} · ${item.subtitle}" else item.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                for (group in groups) {
                    val isMember = group.items.any { it.uniqueId == item.uniqueId }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onToggleInGroup(group.id, item) }
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                    ) {
                        Checkbox(
                            checked = isMember,
                            onCheckedChange = { onToggleInGroup(group.id, item) },
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = group.name,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = stringResource(
                                Res.string.collections_group_item_count,
                                group.items.size,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    thickness = 0.5.dp,
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    OutlinedTextField(
                        value = newGroupName,
                        onValueChange = { newGroupName = it },
                        placeholder = {
                            Text(
                                text = stringResource(Res.string.favorite_picker_new_group_placeholder),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    FilledTonalButton(
                        onClick = {
                            val trimmed = newGroupName.trim()
                            if (trimmed.isNotEmpty()) {
                                onCreateGroupAndAdd(trimmed, item)
                                newGroupName = ""
                            }
                        },
                        enabled = newGroupName.isNotBlank(),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                    ) {
                        Text(
                            text = stringResource(Res.string.favorite_picker_create_and_add),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.collections_action_done))
            }
        },
    )
}
