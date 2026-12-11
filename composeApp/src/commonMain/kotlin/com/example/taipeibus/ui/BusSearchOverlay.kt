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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.taipeibus.data.BusInfo
import com.example.taipeibus.data.BusLineSearchResult
import com.example.taipeibus.data.BusSearchResults
import com.example.taipeibus.data.BusStopSearchResult
import com.example.taipeibus.data.SearchFilterTab
import com.example.taipeibus.platform.PlatformBackHandler
import com.example.taipeibus.platform.WebFullscreenOverlayGuard
import com.example.taipeibus.platform.currentTimeMillis
import com.example.taipeibus.ui.bus.TaiwanBusLicensePlateBadge
import com.example.taipeibus.ui.components.LocalIsDesktopLayout
import com.example.taipeibus.ui.theme.BusBadgeOrange
import com.example.taipeibus.ui.theme.PinnedPurple
import com.example.taipeibus.ui.theme.PinnedPurpleIconDark
import com.example.taipeibus.ui.theme.PinnedPurpleIconLight
import com.example.taipeibus.ui.theme.YouBikeGreenDark
import com.example.taipeibus.ui.theme.YouBikeGreenLight
import com.example.taipeibus.ui.theme.isAppInDarkTheme
import com.example.taipeibus.ui.util.carTypeLabel
import com.example.taipeibus.ui.util.directionLabel
import com.example.taipeibus.ui.util.endpointsLabel
import com.example.taipeibus.ui.util.formatLocationTimeDiff
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import taipeibus.composeapp.generated.resources.Res
import taipeibus.composeapp.generated.resources.bus_direction_inbound
import taipeibus.composeapp.generated.resources.bus_direction_outbound
import taipeibus.composeapp.generated.resources.bus_direction_to_compact
import taipeibus.composeapp.generated.resources.cd_back_to_map
import taipeibus.composeapp.generated.resources.cd_clear_search_query
import taipeibus.composeapp.generated.resources.cd_pin_line
import taipeibus.composeapp.generated.resources.cd_pin_plate
import taipeibus.composeapp.generated.resources.cd_unpin_line
import taipeibus.composeapp.generated.resources.cd_unpin_plate
import taipeibus.composeapp.generated.resources.loading_short
import taipeibus.composeapp.generated.resources.search_line_active_count
import taipeibus.composeapp.generated.resources.search_line_view_route
import taipeibus.composeapp.generated.resources.search_loading_catalog
import taipeibus.composeapp.generated.resources.search_no_results
import taipeibus.composeapp.generated.resources.search_online_bus_count
import taipeibus.composeapp.generated.resources.search_placeholder
import taipeibus.composeapp.generated.resources.search_plate_speed_and_type
import taipeibus.composeapp.generated.resources.search_section_lines_count
import taipeibus.composeapp.generated.resources.search_section_pinned_and_live_plates
import taipeibus.composeapp.generated.resources.search_section_plates_count
import taipeibus.composeapp.generated.resources.search_section_popular_lines
import taipeibus.composeapp.generated.resources.search_section_popular_stops
import taipeibus.composeapp.generated.resources.search_section_stops_count
import taipeibus.composeapp.generated.resources.search_stop_route_count
import taipeibus.composeapp.generated.resources.search_stop_routes_list
import taipeibus.composeapp.generated.resources.search_stop_routes_preview
import taipeibus.composeapp.generated.resources.stop_filter_passing_placeholder
import taipeibus.composeapp.generated.resources.stop_filter_passing_search_banner
import kotlin.time.Duration.Companion.seconds

@Composable
fun BusSearchOverlay(
    query: String,
    selectedTab: SearchFilterTab,
    results: BusSearchResults,
    pinnedBusIds: Set<String>,
    totalLiveBusesCount: Int,
    onQueryChange: (String) -> Unit,
    onSelectTab: (SearchFilterTab) -> Unit,
    onSelectBusLine: (line: BusLineSearchResult, preferredGoBack: String?) -> Unit,
    onSelectStop: (stop: BusStopSearchResult) -> Unit,
    onSelectLicensePlate: (busId: String) -> Unit,
    onTogglePinLine: (lineKey: String) -> Unit,
    onTogglePinBus: (busId: String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    passingFilterOriginStopName: String? = null,
    isLoadingRemote: Boolean = false,
) {
    PlatformBackHandler(onBack = onClose)
    WebFullscreenOverlayGuard(active = true)

    val isDesktop = LocalIsDesktopLayout.current
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val statusBarTop = if (isDesktop) 0.dp else WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val isPickingPassingStop = !passingFilterOriginStopName.isNullOrBlank()

    var textFieldValue by remember {
        mutableStateOf(
            TextFieldValue(
                text = query,
                selection = TextRange(0, query.length),
            ),
        )
    }

    LaunchedEffect(query) {
        if (textFieldValue.text != query) {
            textFieldValue = TextFieldValue(
                text = query,
                selection = TextRange(query.length),
            )
        }
    }

    LaunchedEffect(Unit) {
        textFieldValue = TextFieldValue(
            text = query,
            selection = TextRange(0, query.length),
        )
        focusRequester.requestFocus()
    }

    val panelModifier = if (isDesktop) {
        Modifier
            .widthIn(max = 560.dp)
            .heightIn(max = 720.dp)
            .fillMaxSize()
            .clickable(enabled = false, onClick = {})
    } else {
        Modifier
            .fillMaxSize()
            .imePadding()
            .clickable(enabled = false, onClick = {})
    }

    Box(
        contentAlignment = if (isDesktop) Alignment.TopCenter else Alignment.TopStart,
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose,
            )
            .then(if (isDesktop) Modifier.padding(24.dp) else Modifier),
    ) {
        Surface(
            shape = if (isDesktop) {
                RoundedCornerShape(24.dp)
            } else {
                RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp)
            },
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 6.dp,
            shadowElevation = 14.dp,
            modifier = panelModifier,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = statusBarTop + if (isDesktop) 14.dp else 8.dp)
                    .then(if (isDesktop) Modifier else Modifier.navigationBarsPadding()),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    IconButton(onClick = {
                        keyboardController?.hide()
                        onClose()
                    }) {
                        Icon(
                            imageVector = if (isDesktop) AppIcons.Close else AppIcons.ArrowBack,
                            contentDescription = stringResource(Res.string.cd_back_to_map),
                        )
                    }

                    OutlinedTextField(
                        value = textFieldValue,
                        onValueChange = { newValue ->
                            val textChanged = newValue.text != textFieldValue.text
                            textFieldValue = newValue
                            if (textChanged) {
                                onQueryChange(newValue.text)
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        placeholder = {
                            Text(
                                text = stringResource(
                                    if (isPickingPassingStop) {
                                        Res.string.stop_filter_passing_placeholder
                                    } else {
                                        Res.string.search_placeholder
                                    },
                                ),
                                style = MaterialTheme.typography.bodyMedium,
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
                        trailingIcon = if (textFieldValue.text.isNotEmpty()) {
                            {
                                IconButton(
                                    onClick = {
                                        textFieldValue = TextFieldValue(
                                            text = "",
                                            selection = TextRange.Zero,
                                        )
                                        onQueryChange("")
                                    },
                                ) {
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
                                keyboardController?.hide()
                                val totalMatches =
                                    results.lines.size + results.stops.size + results.buses.size
                                if (totalMatches == 1) {
                                    val singleLine = results.lines.firstOrNull()
                                    val singleStop = results.stops.firstOrNull()
                                    val singlePlate = results.buses.firstOrNull()
                                    when {
                                        singleLine != null -> onSelectBusLine(singleLine, null)
                                        singleStop != null -> onSelectStop(singleStop)
                                        singlePlate != null -> onSelectLicensePlate(singlePlate.busId)
                                    }
                                }
                            },
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 6.dp)
                            .focusRequester(focusRequester),
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (isPickingPassingStop) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                    ) {
                        Text(
                            text = stringResource(
                                Res.string.stop_filter_passing_search_banner,
                                passingFilterOriginStopName,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                    ) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            items(
                                items = SearchFilterTab.entries,
                                key = { it.name },
                            ) { tab ->
                                val selected = selectedTab == tab
                                FilterChip(
                                    selected = selected,
                                    onClick = { onSelectTab(tab) },
                                    label = {
                                        Text(
                                            text = stringResource(tab.labelRes),
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        )
                                    },
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Text(
                            text = stringResource(
                                Res.string.search_online_bus_count,
                                totalLiveBusesCount,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                val isQueryBlank = query.isBlank()
                val hasNoMatches =
                    results.lines.isEmpty() && results.stops.isEmpty() && results.buses.isEmpty()

                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (hasNoMatches) {
                        item(
                            key = "empty_search_state",
                            contentType = "empty_state",
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 42.dp),
                            ) {
                                if (isLoadingRemote) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(28.dp),
                                        strokeWidth = 2.5.dp,
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = stringResource(Res.string.loading_short),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else {
                                    Icon(
                                        imageVector = AppIcons.Search,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                        modifier = Modifier.size(36.dp),
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = if (isQueryBlank) {
                                            stringResource(Res.string.search_loading_catalog)
                                        } else {
                                            stringResource(Res.string.search_no_results, query)
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    if (results.lines.isNotEmpty()) {
                        item(
                            key = "section_header_lines",
                            contentType = "section_header",
                        ) {
                            Text(
                                text = if (isQueryBlank) {
                                    stringResource(Res.string.search_section_popular_lines)
                                } else {
                                    stringResource(
                                        Res.string.search_section_lines_count,
                                        results.lines.size,
                                    )
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                            )
                        }

                        items(
                            items = results.lines,
                            key = { "line_${it.lineKey}" },
                            contentType = { "bus_line" },
                        ) { line ->
                            BusLineSearchResultCard(
                                line = line,
                                onSelectLine = { goBack ->
                                    keyboardController?.hide()
                                    onSelectBusLine(line, goBack)
                                },
                                onTogglePinLine = { onTogglePinLine(line.lineKey) },
                            )
                        }
                    }

                    if (results.stops.isNotEmpty()) {
                        item(
                            key = "section_header_stops",
                            contentType = "section_header",
                        ) {
                            Text(
                                text = if (isQueryBlank) {
                                    stringResource(Res.string.search_section_popular_stops)
                                } else {
                                    stringResource(
                                        Res.string.search_section_stops_count,
                                        results.stops.size,
                                    )
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                            )
                        }

                        items(
                            items = results.stops,
                            key = { "stop_${it.stopNameZh}_${it.representativeStopId}" },
                            contentType = { "bus_stop" },
                        ) { stop ->
                            BusStopSearchResultCard(
                                stop = stop,
                                onSelectStop = {
                                    keyboardController?.hide()
                                    onSelectStop(stop)
                                },
                            )
                        }
                    }

                    if (results.buses.isNotEmpty()) {
                        item(
                            key = "section_header_plates",
                            contentType = "section_header",
                        ) {
                            Text(
                                text = if (isQueryBlank) {
                                    stringResource(Res.string.search_section_pinned_and_live_plates)
                                } else {
                                    stringResource(
                                        Res.string.search_section_plates_count,
                                        results.buses.size,
                                    )
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                            )
                        }

                        items(
                            items = results.buses,
                            key = { "plate_${it.busId}" },
                            contentType = { "bus_plate" },
                        ) { bus ->
                            LicensePlateSearchResultCard(
                                bus = bus,
                                isPinned = pinnedBusIds.contains(bus.busId),
                                onSelectBus = {
                                    keyboardController?.hide()
                                    onSelectLicensePlate(bus.busId)
                                },
                                onTogglePin = { onTogglePinBus(bus.busId) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BusStopSearchResultCard(
    stop: BusStopSearchResult,
    onSelectStop: () -> Unit,
) {
    val routesPreviewText = remember(stop.sampleRouteNames) {
        stop.sampleRouteNames.joinToString("、")
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onSelectStop),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(38.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = AppIcons.DirectionsBus,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stop.stopNameZh,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (routesPreviewText.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (stop.routeCount > stop.sampleRouteNames.size) {
                            stringResource(
                                Res.string.search_stop_routes_preview,
                                routesPreviewText,
                                stop.routeCount,
                            )
                        } else {
                            stringResource(
                                Res.string.search_stop_routes_list,
                                routesPreviewText,
                            )
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else if (stop.address.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stop.address,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Text(
                    text = stringResource(Res.string.search_stop_route_count, stop.routeCount),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun BusLineSearchResultCard(
    line: BusLineSearchResult,
    onSelectLine: (preferredGoBack: String?) -> Unit,
    onTogglePinLine: () -> Unit,
) {
    val isActive = line.activeBusCount > 0
    val isPinned = line.isLinePinned || line.pinnedCount > 0
    val isDark = isAppInDarkTheme()
    val activeGreenText = if (isDark) YouBikeGreenDark else YouBikeGreenLight
    val endpoints = line.endpointsLabel()

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onSelectLine(null) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = when {
                        isPinned -> PinnedPurple
                        isActive -> BusBadgeOrange
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    },
                ) {
                    Text(
                        text = line.routeName,
                        color = if (isActive || isPinned) {
                            Color.White
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = endpoints.ifBlank { line.routeName },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (line.providerName.isNotBlank()) {
                        Text(
                            text = line.providerName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isActive) {
                        activeGreenText.copy(alpha = if (isDark) 0.22f else 0.14f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    border = if (isActive) {
                        BorderStroke(1.dp, activeGreenText.copy(alpha = 0.65f))
                    } else {
                        null
                    },
                ) {
                    Text(
                        text = if (isActive) {
                            stringResource(Res.string.search_line_active_count, line.activeBusCount)
                        } else {
                            stringResource(Res.string.search_line_view_route)
                        },
                        color = if (isActive) {
                            activeGreenText
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }

                IconButton(onClick = onTogglePinLine) {
                    Icon(
                        imageVector = if (line.isLinePinned) AppIcons.PushPin else AppIcons.PushPinOutlined,
                        contentDescription = stringResource(
                            if (line.isLinePinned) Res.string.cd_unpin_line else Res.string.cd_pin_line,
                        ),
                        tint = if (line.isLinePinned) {
                            if (isDark) PinnedPurpleIconDark else PinnedPurpleIconLight
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(19.dp),
                    )
                }
            }

            if ((line.goCount > 0 && line.backCount > 0) || !isActive) {
                Spacer(modifier = Modifier.height(6.dp))
                val goBase = if (line.destinationZh.isNotBlank()) {
                    stringResource(Res.string.bus_direction_to_compact, line.destinationZh)
                } else {
                    stringResource(Res.string.bus_direction_outbound)
                }
                val backBase = if (line.departureZh.isNotBlank()) {
                    stringResource(Res.string.bus_direction_to_compact, line.departureZh)
                } else {
                    stringResource(Res.string.bus_direction_inbound)
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(end = 8.dp),
                ) {
                    val goLabel = if (line.goCount > 0) "$goBase (${line.goCount})" else goBase
                    val backLabel =
                        if (line.backCount > 0) "$backBase (${line.backCount})" else backBase

                    DirectionQuickPill(
                        text = goLabel,
                        onClick = { onSelectLine("0") },
                    )
                    DirectionQuickPill(
                        text = backLabel,
                        onClick = { onSelectLine("1") },
                    )
                }
            }
        }
    }
}

@Composable
private fun DirectionQuickPill(
    text: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun LicensePlateSearchResultCard(
    bus: BusInfo,
    isPinned: Boolean,
    onSelectBus: () -> Unit,
    onTogglePin: () -> Unit,
) {
    val isDark = isAppInDarkTheme()

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onSelectBus),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        ) {
            TaiwanBusLicensePlateBadge(plateNumber = bus.busId)

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = bus.routeName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = bus.directionLabel(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(
                            Res.string.search_plate_speed_and_type,
                            bus.speed,
                            bus.carTypeLabel(),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LivePlateAgeLabel(bus = bus)
                }
            }

            IconButton(onClick = onTogglePin) {
                Icon(
                    imageVector = if (isPinned) AppIcons.PushPin else AppIcons.PushPinOutlined,
                    contentDescription = if (isPinned) {
                        stringResource(Res.string.cd_unpin_plate)
                    } else {
                        stringResource(Res.string.cd_pin_plate)
                    },
                    tint = if (isPinned) {
                        if (isDark) PinnedPurpleIconDark else PinnedPurpleIconLight
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }
}

@Composable
private fun LivePlateAgeLabel(bus: BusInfo) {
    val nowMillis by produceState(initialValue = currentTimeMillis(), bus.dataTimeEpochMillis) {
        while (true) {
            delay(1.seconds)
            value = currentTimeMillis()
        }
    }
    Text(
        text = bus.formatLocationTimeDiff(nowMillis),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
    )
}
