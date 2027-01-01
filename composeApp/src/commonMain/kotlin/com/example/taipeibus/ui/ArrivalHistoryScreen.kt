package com.example.taipeibus.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.taipeibus.data.ArrivalBusSuggestionItem
import com.example.taipeibus.data.ArrivalHistoryDayOption
import com.example.taipeibus.data.ArrivalHistoryMode
import com.example.taipeibus.data.ArrivalHistoryUiState
import com.example.taipeibus.data.BusArrivalHistoryItem
import com.example.taipeibus.data.BusInfo
import com.example.taipeibus.data.BusOccupancyLevel
import com.example.taipeibus.data.BusStopSearchResult
import com.example.taipeibus.data.FavoriteGroup
import com.example.taipeibus.data.FavoriteItemType
import com.example.taipeibus.data.buildArrivalHistoryDayOptions
import com.example.taipeibus.platform.PlatformBackHandler
import com.example.taipeibus.platform.WebFullscreenOverlayGuard
import com.example.taipeibus.platform.currentTimeMillis
import com.example.taipeibus.shared.TaipeiTimeUtils
import com.example.taipeibus.ui.bus.TaiwanBusLicensePlateBadge
import com.example.taipeibus.ui.components.LocalIsDesktopLayout
import com.example.taipeibus.ui.theme.BusBadgeOrange
import com.example.taipeibus.ui.theme.OccupancyComfortableBgDark
import com.example.taipeibus.ui.theme.OccupancyComfortableBgLight
import com.example.taipeibus.ui.theme.OccupancyComfortableTextDark
import com.example.taipeibus.ui.theme.OccupancyComfortableTextLight
import com.example.taipeibus.ui.theme.OccupancyCrowdedBgDark
import com.example.taipeibus.ui.theme.OccupancyCrowdedBgLight
import com.example.taipeibus.ui.theme.OccupancyCrowdedTextDark
import com.example.taipeibus.ui.theme.OccupancyCrowdedTextLight
import com.example.taipeibus.ui.theme.OccupancyNormalBgDark
import com.example.taipeibus.ui.theme.OccupancyNormalBgLight
import com.example.taipeibus.ui.theme.OccupancyNormalTextDark
import com.example.taipeibus.ui.theme.OccupancyNormalTextLight
import com.example.taipeibus.ui.theme.isAppInDarkTheme
import com.example.taipeibus.ui.util.label
import org.jetbrains.compose.resources.stringResource
import taipeibus.composeapp.generated.resources.Res
import taipeibus.composeapp.generated.resources.cd_back_to_map
import taipeibus.composeapp.generated.resources.cd_clear_search_query
import taipeibus.composeapp.generated.resources.cd_refresh_history
import taipeibus.composeapp.generated.resources.history_bus_search_placeholder
import taipeibus.composeapp.generated.resources.history_bus_summary_format
import taipeibus.composeapp.generated.resources.history_bus_summary_more_format
import taipeibus.composeapp.generated.resources.history_bus_summary_no_count
import taipeibus.composeapp.generated.resources.history_change_target
import taipeibus.composeapp.generated.resources.history_day_all_7
import taipeibus.composeapp.generated.resources.history_day_all_days_format
import taipeibus.composeapp.generated.resources.history_day_all_weeks_format
import taipeibus.composeapp.generated.resources.history_day_today
import taipeibus.composeapp.generated.resources.history_day_yesterday
import taipeibus.composeapp.generated.resources.history_direction_inbound
import taipeibus.composeapp.generated.resources.history_direction_other
import taipeibus.composeapp.generated.resources.history_direction_outbound
import taipeibus.composeapp.generated.resources.history_empty_prompt_bus
import taipeibus.composeapp.generated.resources.history_empty_prompt_station
import taipeibus.composeapp.generated.resources.history_empty_records
import taipeibus.composeapp.generated.resources.history_error_format
import taipeibus.composeapp.generated.resources.history_filter_all_platforms
import taipeibus.composeapp.generated.resources.history_filter_all_routes
import taipeibus.composeapp.generated.resources.history_filter_platform_format
import taipeibus.composeapp.generated.resources.history_load_more
import taipeibus.composeapp.generated.resources.history_loading_more
import taipeibus.composeapp.generated.resources.history_online_buses_section
import taipeibus.composeapp.generated.resources.history_pick_date
import taipeibus.composeapp.generated.resources.history_pick_date_close
import taipeibus.composeapp.generated.resources.history_pick_date_title
import taipeibus.composeapp.generated.resources.history_pick_date_week_format
import taipeibus.composeapp.generated.resources.history_quick_section_pinned
import taipeibus.composeapp.generated.resources.history_retry
import taipeibus.composeapp.generated.resources.history_search_plate_direct_format
import taipeibus.composeapp.generated.resources.history_station_search_placeholder
import taipeibus.composeapp.generated.resources.history_station_summary_format
import taipeibus.composeapp.generated.resources.history_station_summary_more_format
import taipeibus.composeapp.generated.resources.history_station_summary_no_count
import taipeibus.composeapp.generated.resources.history_suggestion_count_format
import taipeibus.composeapp.generated.resources.history_suggestions_bus_section
import taipeibus.composeapp.generated.resources.history_suggestions_station_section
import taipeibus.composeapp.generated.resources.history_tab_bus
import taipeibus.composeapp.generated.resources.history_tab_station
import taipeibus.composeapp.generated.resources.history_title_days_format
import taipeibus.composeapp.generated.resources.history_title_weeks_format

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArrivalHistoryScreen(
    state: ArrivalHistoryUiState,
    allStops: List<BusStopSearchResult>,
    liveBuses: List<BusInfo> = emptyList(),
    pinnedBusIds: Set<String>,
    favoriteGroups: List<FavoriteGroup>,
    onSelectMode: (ArrivalHistoryMode) -> Unit,
    onQueryChange: (String) -> Unit,
    onSelectBus: (String) -> Unit,
    onSelectStation: (stopNameZh: String, preferredClusterCode: String?) -> Unit,
    onClearTarget: () -> Unit,
    onSelectDayIndex: (Int) -> Unit,
    onSelectClusterCode: (String?) -> Unit,
    onSelectRouteFilter: (Int?) -> Unit,
    onLoadMore: () -> Unit,
    onRefresh: () -> Unit,
    onRetryBusSuggestions: () -> Unit = {},
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PlatformBackHandler(onBack = onNavigateBack)
    WebFullscreenOverlayGuard(active = true)

    val isDesktop = LocalIsDesktopLayout.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val retentionDays = state.retentionDays.coerceAtLeast(1)
    val useWeeks = retentionDays >= 7 && retentionDays % 7 == 0
    val screenTitle = if (useWeeks) {
        stringResource(Res.string.history_title_weeks_format, retentionDays / 7)
    } else {
        stringResource(Res.string.history_title_days_format, retentionDays)
    }
    val allRangeLabel = if (useWeeks) {
        stringResource(Res.string.history_day_all_weeks_format, retentionDays / 7)
    } else {
        stringResource(Res.string.history_day_all_days_format, retentionDays)
    }
    val all7Label = stringResource(Res.string.history_day_all_7)
    val todayLabel = stringResource(Res.string.history_day_today)
    val yesterdayLabel = stringResource(Res.string.history_day_yesterday)
    val dayOptions = remember(retentionDays, allRangeLabel, all7Label, todayLabel, yesterdayLabel) {
        buildArrivalHistoryDayOptions(
            nowEpochMs = currentTimeMillis(),
            retentionDays = retentionDays,
            allRangeLabel = allRangeLabel,
            last7DaysLabel = all7Label,
            todayLabel = todayLabel,
            yesterdayLabel = yesterdayLabel,
        )
    }
    val dayListState = rememberLazyListState()
    var showDatePicker by remember { mutableStateOf(false) }

    LaunchedEffect(state.selectedDayIndex, dayOptions.size) {
        if (state.selectedDayIndex in dayOptions.indices) {
            dayListState.animateScrollToItem(state.selectedDayIndex)
        }
    }

    val quickBusIds = remember(pinnedBusIds, favoriteGroups) {
        val set = LinkedHashSet<String>()
        set.addAll(pinnedBusIds)
        for (group in favoriteGroups) {
            for (item in group.items) {
                if (item.type == FavoriteItemType.BUS) set.add(item.key)
            }
        }
        set.take(12)
    }

    val quickStopNames = remember(favoriteGroups) {
        val set = LinkedHashSet<String>()
        for (group in favoriteGroups) {
            for (item in group.items) {
                if (item.type == FavoriteItemType.STOP) set.add(item.key)
            }
        }
        set.take(12)
    }

    val matchedStops = remember(allStops, state.query, state.mode) {
        if (state.mode != ArrivalHistoryMode.STATION) {
            emptyList()
        } else {
            val q = state.query.trim().replace('臺', '台')
            if (q.isEmpty()) {
                allStops.take(25)
            } else {
                allStops.filter {
                    it.stopNameZh.replace('臺', '台').contains(q, ignoreCase = true) ||
                            it.stopNameEn.contains(q, ignoreCase = true)
                }.take(30)
            }
        }
    }

    val matchedLiveBuses = remember(liveBuses, state.query, state.mode, state.busSuggestions) {
        if (state.mode != ArrivalHistoryMode.BUS) {
            emptyList()
        } else {
            val qRaw = state.query.trim()
            val qNorm = TaipeiTimeUtils.normalizePlate(qRaw)
            val suggestedIds = state.busSuggestions.mapTo(HashSet()) {
                TaipeiTimeUtils.normalizePlate(it.busId)
            }
            val limit = if (qRaw.isNotEmpty()) 12 else if (state.busSuggestions.isEmpty()) 8 else 0
            if (limit <= 0) {
                emptyList()
            } else {
                liveBuses.asSequence()
                    .filter { !it.isInactiveRoutePlaceholder }
                    .filter { !suggestedIds.contains(TaipeiTimeUtils.normalizePlate(it.busId)) }
                    .filter { bus ->
                        qRaw.isEmpty() || (qNorm.isNotEmpty() && TaipeiTimeUtils.normalizePlate(bus.busId)
                            .contains(qNorm)) ||
                                bus.routeName.contains(qRaw, ignoreCase = true)
                    }
                    .take(limit)
                    .toList()
            }
        }
    }

    val hasTarget = when (state.mode) {
        ArrivalHistoryMode.BUS -> !state.selectedBusId.isNullOrBlank()
        ArrivalHistoryMode.STATION -> !state.selectedStopName.isNullOrBlank()
    }

    val content: @Composable () -> Unit = {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = screenTitle,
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
                        if (hasTarget) {
                            IconButton(
                                onClick = onRefresh,
                                enabled = !state.isLoading,
                            ) {
                                Icon(
                                    imageVector = AppIcons.Refresh,
                                    contentDescription = stringResource(Res.string.cd_refresh_history),
                                )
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
                SecondaryTabRow(
                    selectedTabIndex = if (state.mode == ArrivalHistoryMode.BUS) 0 else 1,
                ) {
                    Tab(
                        selected = state.mode == ArrivalHistoryMode.BUS,
                        onClick = { onSelectMode(ArrivalHistoryMode.BUS) },
                        text = {
                            Text(
                                text = stringResource(Res.string.history_tab_bus),
                                fontWeight = if (state.mode == ArrivalHistoryMode.BUS) FontWeight.Bold else FontWeight.Normal,
                            )
                        },
                    )
                    Tab(
                        selected = state.mode == ArrivalHistoryMode.STATION,
                        onClick = { onSelectMode(ArrivalHistoryMode.STATION) },
                        text = {
                            Text(
                                text = stringResource(Res.string.history_tab_station),
                                fontWeight = if (state.mode == ArrivalHistoryMode.STATION) FontWeight.Bold else FontWeight.Normal,
                            )
                        },
                    )
                }

                if (!hasTarget) {
                    OutlinedTextField(
                        value = state.query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        placeholder = {
                            Text(
                                text = stringResource(
                                    if (state.mode == ArrivalHistoryMode.BUS) {
                                        Res.string.history_bus_search_placeholder
                                    } else {
                                        Res.string.history_station_search_placeholder
                                    },
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = AppIcons.Search,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        trailingIcon = if (state.query.isNotEmpty()) {
                            {
                                IconButton(onClick = { onQueryChange("") }) {
                                    Icon(
                                        imageVector = AppIcons.Close,
                                        contentDescription = stringResource(Res.string.cd_clear_search_query),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        } else {
                            null
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                if (state.mode == ArrivalHistoryMode.BUS) {
                                    val trimmed = state.query.trim()
                                    if (trimmed.isNotEmpty()) {
                                        keyboardController?.hide()
                                        onSelectBus(trimmed)
                                    }
                                } else if (matchedStops.isNotEmpty()) {
                                    keyboardController?.hide()
                                    onSelectStation(matchedStops.first().stopNameZh, null)
                                }
                            },
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    )

                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        if (state.mode == ArrivalHistoryMode.BUS) {
                            val trimmedQuery = state.query.trim()
                            if (trimmedQuery.length >= 2) {
                                item(key = "direct_plate_query") {
                                    Card(
                                        shape = RoundedCornerShape(14.dp),
                                        colors = CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable {
                                                keyboardController?.hide()
                                                onSelectBus(trimmedQuery)
                                            },
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                        ) {
                                            Icon(
                                                imageVector = AppIcons.Search,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text(
                                                text = stringResource(
                                                    Res.string.history_search_plate_direct_format,
                                                    trimmedQuery.uppercase(),
                                                ),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }

                            if (quickBusIds.isNotEmpty()) {
                                item(key = "quick_bus_header") {
                                    Text(
                                        text = stringResource(Res.string.history_quick_section_pinned),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                item(key = "quick_bus_chips") {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(items = quickBusIds, key = { it }) { plate ->
                                            FilterChip(
                                                selected = false,
                                                onClick = { onSelectBus(plate) },
                                                label = { Text(plate) },
                                            )
                                        }
                                    }
                                }
                            }

                            item(key = "bus_suggest_header") {
                                Text(
                                    text = stringResource(Res.string.history_suggestions_bus_section),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 6.dp),
                                )
                            }

                            if (state.isSuggestLoading && state.busSuggestions.isEmpty()) {
                                item(key = "suggest_loading") {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(26.dp),
                                            strokeWidth = 2.5.dp
                                        )
                                    }
                                }
                            } else if (state.suggestErrorMessage != null && state.busSuggestions.isEmpty()) {
                                item(key = "suggest_error") {
                                    Card(
                                        shape = RoundedCornerShape(14.dp),
                                        colors = CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.errorContainer,
                                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                        ),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                        ) {
                                            Text(
                                                text = stringResource(
                                                    Res.string.history_error_format,
                                                    state.suggestErrorMessage,
                                                ),
                                                style = MaterialTheme.typography.bodySmall,
                                                modifier = Modifier.weight(1f),
                                            )
                                            OutlinedButton(onClick = onRetryBusSuggestions) {
                                                Text(stringResource(Res.string.history_retry))
                                            }
                                        }
                                    }
                                }
                            } else if (state.busSuggestions.isEmpty()) {
                                item(key = "bus_prompt_empty") {
                                    Text(
                                        text = stringResource(Res.string.history_empty_prompt_bus),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = 12.dp),
                                    )
                                }
                            } else {
                                items(items = state.busSuggestions, key = { it.busId }) { item ->
                                    BusSuggestionRow(
                                        item = item,
                                        onClick = { onSelectBus(item.busId) },
                                    )
                                }
                            }

                            if (matchedLiveBuses.isNotEmpty()) {
                                item(key = "live_bus_header") {
                                    Text(
                                        text = stringResource(Res.string.history_online_buses_section),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(top = 6.dp),
                                    )
                                }
                                items(
                                    items = matchedLiveBuses,
                                    key = { "live_${it.busId}" },
                                ) { bus ->
                                    Card(
                                        shape = RoundedCornerShape(14.dp),
                                        colors = CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable { onSelectBus(bus.busId) },
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                        ) {
                                            TaiwanBusLicensePlateBadge(plateNumber = bus.busId)
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text(
                                                text = bus.routeName,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            if (quickStopNames.isNotEmpty()) {
                                item(key = "quick_stop_header") {
                                    Text(
                                        text = stringResource(Res.string.history_quick_section_pinned),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                item(key = "quick_stop_chips") {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(items = quickStopNames, key = { it }) { stopName ->
                                            FilterChip(
                                                selected = false,
                                                onClick = { onSelectStation(stopName, null) },
                                                label = { Text(stopName) },
                                            )
                                        }
                                    }
                                }
                            }

                            item(key = "station_suggest_header") {
                                Text(
                                    text = stringResource(Res.string.history_suggestions_station_section),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 6.dp),
                                )
                            }

                            if (matchedStops.isEmpty()) {
                                item(key = "station_prompt_empty") {
                                    Text(
                                        text = stringResource(Res.string.history_empty_prompt_station),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = 20.dp),
                                    )
                                }
                            } else {
                                items(
                                    items = matchedStops,
                                    key = { "${it.stopNameZh}_${it.representativeStopId}" }) { stop ->
                                    Card(
                                        shape = RoundedCornerShape(14.dp),
                                        colors = CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable { onSelectStation(stop.stopNameZh, null) },
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                        ) {
                                            Icon(
                                                imageVector = AppIcons.LocationOn,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp),
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = stop.stopNameZh,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                if (stop.sampleRouteNames.isNotEmpty()) {
                                                    Text(
                                                        text = stop.sampleRouteNames.joinToString("、"),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Target selected summary + filters + arrival timeline
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = when {
                                        state.mode == ArrivalHistoryMode.BUS &&
                                                (state.isLoading || state.errorMessage != null) &&
                                                state.events.isEmpty() -> stringResource(
                                            Res.string.history_bus_summary_no_count,
                                            state.selectedBusId.orEmpty(),
                                        )

                                        state.mode == ArrivalHistoryMode.BUS && state.hasMore -> stringResource(
                                            Res.string.history_bus_summary_more_format,
                                            state.selectedBusId.orEmpty(),
                                            state.events.size,
                                        )

                                        state.mode == ArrivalHistoryMode.BUS -> stringResource(
                                            Res.string.history_bus_summary_format,
                                            state.selectedBusId.orEmpty(),
                                            state.events.size,
                                        )

                                        (state.isLoading || state.errorMessage != null) &&
                                                state.events.isEmpty() -> stringResource(
                                            Res.string.history_station_summary_no_count,
                                            state.selectedStopName.orEmpty(),
                                        )

                                        state.hasMore -> stringResource(
                                            Res.string.history_station_summary_more_format,
                                            state.selectedStopName.orEmpty(),
                                            state.events.size,
                                        )

                                        else -> stringResource(
                                            Res.string.history_station_summary_format,
                                            state.selectedStopName.orEmpty(),
                                            state.events.size,
                                        )
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (retentionDays > 7) {
                                    TextButton(onClick = { showDatePicker = true }) {
                                        Text(stringResource(Res.string.history_pick_date))
                                    }
                                }
                                TextButton(onClick = onClearTarget) {
                                    Text(stringResource(Res.string.history_change_target))
                                }
                            }

                            LazyRow(
                                state = dayListState,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                itemsIndexed(items = dayOptions) { idx, opt ->
                                    FilterChip(
                                        selected = state.selectedDayIndex == idx,
                                        onClick = { onSelectDayIndex(idx) },
                                        label = { Text(opt.label, maxLines = 1) },
                                    )
                                }
                            }

                            if (state.mode == ArrivalHistoryMode.STATION && state.stationClusters.size > 1) {
                                Spacer(modifier = Modifier.height(4.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    item(key = "cluster_all") {
                                        FilterChip(
                                            selected = state.selectedClusterCode == null,
                                            onClick = { onSelectClusterCode(null) },
                                            label = { Text(stringResource(Res.string.history_filter_all_platforms)) },
                                        )
                                    }
                                    items(
                                        items = state.stationClusters,
                                        key = { it.code }) { cluster ->
                                        FilterChip(
                                            selected = state.selectedClusterCode == cluster.code,
                                            onClick = { onSelectClusterCode(cluster.code) },
                                            label = {
                                                Text(
                                                    stringResource(
                                                        Res.string.history_filter_platform_format,
                                                        cluster.code,
                                                    ),
                                                )
                                            },
                                        )
                                    }
                                }
                            }

                            if (state.availableRoutes.size > 1) {
                                Spacer(modifier = Modifier.height(4.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    item(key = "route_all") {
                                        FilterChip(
                                            selected = state.selectedRouteId == null,
                                            onClick = { onSelectRouteFilter(null) },
                                            label = { Text(stringResource(Res.string.history_filter_all_routes)) },
                                        )
                                    }
                                    items(
                                        items = state.availableRoutes,
                                        key = { it.routeId }) { rt ->
                                        FilterChip(
                                            selected = state.selectedRouteId == rt.routeId,
                                            onClick = { onSelectRouteFilter(rt.routeId) },
                                            label = { Text(rt.routeName) },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Box(modifier = Modifier.fillMaxSize()) {
                        when {
                            state.isLoading && state.events.isEmpty() -> {
                                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                            }

                            state.errorMessage != null && state.events.isEmpty() -> {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .padding(24.dp),
                                ) {
                                    Text(
                                        text = stringResource(
                                            Res.string.history_error_format,
                                            state.errorMessage,
                                        ),
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    Button(onClick = onRefresh) {
                                        Text(stringResource(Res.string.history_retry))
                                    }
                                }
                            }

                            state.events.isEmpty() -> {
                                Text(
                                    text = stringResource(Res.string.history_empty_records),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .padding(24.dp),
                                )
                            }

                            else -> {
                                LazyColumn(
                                    contentPadding = PaddingValues(
                                        horizontal = 16.dp,
                                        vertical = 12.dp
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    items(
                                        items = state.events,
                                        key = { "${it.id}_${it.arrivedAtMs}_${it.busId}_${it.stopId}" },
                                    ) { event ->
                                        ArrivalHistoryEventCard(
                                            event = event,
                                            mode = state.mode,
                                            onJumpToBus = { onSelectBus(event.busId) },
                                            onJumpToStation = {
                                                onSelectStation(
                                                    event.stopName,
                                                    null
                                                )
                                            },
                                        )
                                    }

                                    if (state.hasMore) {
                                        item(key = "load_more") {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 8.dp),
                                            ) {
                                                OutlinedButton(
                                                    onClick = onLoadMore,
                                                    enabled = !state.isLoadingMore,
                                                ) {
                                                    Text(
                                                        text = stringResource(
                                                            if (state.isLoadingMore) {
                                                                Res.string.history_loading_more
                                                            } else {
                                                                Res.string.history_load_more
                                                            },
                                                        ),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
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
                    .widthIn(max = 680.dp)
                    .heightIn(max = 820.dp)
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

    if (showDatePicker) {
        ArrivalHistoryDatePickerDialog(
            dayOptions = dayOptions,
            selectedDayIndex = state.selectedDayIndex,
            hasLast7DaysShortcut = retentionDays > 7,
            onSelectDayIndex = { idx ->
                showDatePicker = false
                onSelectDayIndex(idx)
            },
            onDismiss = { showDatePicker = false },
        )
    }
}

@Composable
private fun BusSuggestionRow(
    item: ArrivalBusSuggestionItem,
    onClick: () -> Unit,
) {
    val lastTime = remember(item.lastArrivedAtMs) {
        TaipeiTimeUtils.formatTaipeiMonthDayTime(item.lastArrivedAtMs)
    }
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            TaiwanBusLicensePlateBadge(plateNumber = item.busId)
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.lastRouteName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(
                        Res.string.history_suggestion_count_format,
                        item.arrivalCount,
                        lastTime,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ArrivalHistoryEventCard(
    event: BusArrivalHistoryItem,
    mode: ArrivalHistoryMode,
    onJumpToBus: () -> Unit,
    onJumpToStation: () -> Unit,
) {
    val formattedTime = remember(event.arrivedAtMs) {
        TaipeiTimeUtils.formatTaipeiMonthDayTime(event.arrivedAtMs)
    }
    val dirLabel = stringResource(
        when (event.goBack) {
            0 -> Res.string.history_direction_outbound
            1 -> Res.string.history_direction_inbound
            else -> Res.string.history_direction_other
        },
    )

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable {
                if (mode == ArrivalHistoryMode.BUS) onJumpToStation() else onJumpToBus()
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = formattedTime,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = BusBadgeOrange,
                ) {
                    Text(
                        text = event.routeName,
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                Text(
                    text = dirLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.weight(1f))
                event.occupancyLevel?.let { level ->
                    HistoryOccupancyPill(level = level)
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            if (mode == ArrivalHistoryMode.BUS) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = AppIcons.LocationOn,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = event.stopName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                TaiwanBusLicensePlateBadge(plateNumber = event.busId)
            }
        }
    }
}

@Composable
private fun HistoryOccupancyPill(level: BusOccupancyLevel) {
    val isDark = isAppInDarkTheme()
    val (bg, fg) = when (level) {
        BusOccupancyLevel.COMFORTABLE -> if (isDark) {
            OccupancyComfortableBgDark to OccupancyComfortableTextDark
        } else {
            OccupancyComfortableBgLight to OccupancyComfortableTextLight
        }

        BusOccupancyLevel.NORMAL -> if (isDark) {
            OccupancyNormalBgDark to OccupancyNormalTextDark
        } else {
            OccupancyNormalBgLight to OccupancyNormalTextLight
        }

        BusOccupancyLevel.CROWDED -> if (isDark) {
            OccupancyCrowdedBgDark to OccupancyCrowdedTextDark
        } else {
            OccupancyCrowdedBgLight to OccupancyCrowdedTextLight
        }
    }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = bg,
        border = BorderStroke(0.5.dp, fg.copy(alpha = 0.5f)),
    ) {
        Text(
            text = level.label(),
            color = fg,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArrivalHistoryDatePickerDialog(
    dayOptions: List<ArrivalHistoryDayOption>,
    selectedDayIndex: Int,
    hasLast7DaysShortcut: Boolean,
    onSelectDayIndex: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val firstDayIndex = if (hasLast7DaysShortcut) 2 else 1
    val weekGroups = remember(dayOptions, firstDayIndex) {
        val indexedDays = (firstDayIndex until dayOptions.size).map { it to dayOptions[it] }
        indexedDays.chunked(7)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(Res.string.history_pick_date_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
            ) {
                item(key = "quick_ranges") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        val shortcutCount = if (hasLast7DaysShortcut) 2 else 1
                        for (idx in 0 until minOf(shortcutCount, dayOptions.size)) {
                            FilterChip(
                                selected = selectedDayIndex == idx,
                                onClick = { onSelectDayIndex(idx) },
                                label = { Text(dayOptions[idx].label, maxLines = 1) },
                            )
                        }
                    }
                }

                itemsIndexed(items = weekGroups) { _, week ->
                    val newestMs = week.first().second.fromMs ?: 0L
                    val oldestMs = week.last().second.fromMs ?: 0L
                    val rangeHeader = stringResource(
                        Res.string.history_pick_date_week_format,
                        TaipeiTimeUtils.formatTaipeiMonthDay(oldestMs),
                        TaipeiTimeUtils.formatTaipeiMonthDay(newestMs),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = rangeHeader,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            for ((idx, opt) in week) {
                                FilterChip(
                                    selected = selectedDayIndex == idx,
                                    onClick = { onSelectDayIndex(idx) },
                                    label = { Text(opt.label, maxLines = 1) },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.history_pick_date_close))
            }
        },
    )
}
