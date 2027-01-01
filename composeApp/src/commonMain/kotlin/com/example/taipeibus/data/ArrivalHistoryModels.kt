package com.example.taipeibus.data

import com.example.taipeibus.shared.TaipeiTimeUtils

enum class ArrivalHistoryMode {
    BUS,
    STATION,
}

data class ArrivalHistoryDayOption(
    val label: String,
    val fromMs: Long?,
    val toMs: Long?,
)

data class BusArrivalHistoryItem(
    val id: Long,
    val busId: String,
    val routeId: Int,
    val routeName: String,
    val goBack: Int,
    val stopId: Int,
    val stopName: String,
    val arrivedAtMs: Long,
    val occupancyLevel: BusOccupancyLevel?,
    val passengerCount: Int?,
)

data class ArrivalBusSuggestionItem(
    val busId: String,
    val lastRouteId: Int,
    val lastRouteName: String,
    val lastArrivedAtMs: Long,
    val arrivalCount: Int,
)

data class ArrivalHistoryPage(
    val serverTimeMs: Long,
    val retentionDays: Int,
    val events: List<BusArrivalHistoryItem>,
    val hasMore: Boolean,
    val nextBeforeMs: Long?,
)

data class ArrivalHistoryRouteOption(
    val routeId: Int,
    val routeName: String,
)

data class ArrivalHistoryUiState(
    val mode: ArrivalHistoryMode = ArrivalHistoryMode.BUS,
    val query: String = "",
    val selectedBusId: String? = null,
    val selectedStopName: String? = null,
    val selectedClusterCode: String? = null,
    val stationClusters: List<StopLocationCluster> = emptyList(),
    val selectedRouteId: Int? = null,
    val availableRoutes: List<ArrivalHistoryRouteOption> = emptyList(),
    val selectedDayIndex: Int = 0,
    val events: List<BusArrivalHistoryItem> = emptyList(),
    val busSuggestions: List<ArrivalBusSuggestionItem> = emptyList(),
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isSuggestLoading: Boolean = false,
    val hasMore: Boolean = false,
    val nextBeforeMs: Long? = null,
    val retentionDays: Int = 7,
    val errorMessage: String? = null,
    val suggestErrorMessage: String? = null,
)

private const val MS_PER_DAY = 86_400_000L

fun buildLast7DaysOptions(
    nowEpochMs: Long,
    all7DaysLabel: String,
    todayLabel: String,
    yesterdayLabel: String,
): List<ArrivalHistoryDayOption> {
    val todayStartMs = TaipeiTimeUtils.taipeiDayStartMillis(nowEpochMs)
    val out = ArrayList<ArrivalHistoryDayOption>(8)
    out.add(
        ArrivalHistoryDayOption(
            label = all7DaysLabel,
            fromMs = todayStartMs - 6L * MS_PER_DAY,
            toMs = null,
        ),
    )
    for (daysAgo in 0 until 7) {
        val dayStart = todayStartMs - daysAgo.toLong() * MS_PER_DAY
        val dayEnd = dayStart + MS_PER_DAY - 1L
        val dateText = TaipeiTimeUtils.formatTaipeiMonthDay(dayStart)
        val label = when (daysAgo) {
            0 -> "$todayLabel ($dateText)"
            1 -> "$yesterdayLabel ($dateText)"
            else -> dateText
        }
        out.add(
            ArrivalHistoryDayOption(
                label = label,
                fromMs = dayStart,
                toMs = if (daysAgo == 0) null else dayEnd,
            ),
        )
    }
    return out
}
