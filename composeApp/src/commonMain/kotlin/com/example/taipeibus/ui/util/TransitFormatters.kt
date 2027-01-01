package com.example.taipeibus.ui.util

import androidx.compose.runtime.Composable
import com.example.taipeibus.data.BusInfo
import com.example.taipeibus.data.BusLineSearchResult
import com.example.taipeibus.data.BusOccupancyLevel
import com.example.taipeibus.data.BusRouteMeta
import com.example.taipeibus.data.StopEtaInfo
import com.example.taipeibus.data.YouBikeStation
import com.example.taipeibus.shared.TaiwanYouBikeAreas
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import taipeibus.composeapp.generated.resources.Res
import taipeibus.composeapp.generated.resources.bus_car_type_dog_friendly
import taipeibus.composeapp.generated.resources.bus_car_type_low_floor
import taipeibus.composeapp.generated.resources.bus_car_type_regular
import taipeibus.composeapp.generated.resources.bus_car_type_rehab
import taipeibus.composeapp.generated.resources.bus_direction_inbound
import taipeibus.composeapp.generated.resources.bus_direction_inbound_to
import taipeibus.composeapp.generated.resources.bus_direction_operating
import taipeibus.composeapp.generated.resources.bus_direction_outbound
import taipeibus.composeapp.generated.resources.bus_direction_outbound_to
import taipeibus.composeapp.generated.resources.bus_direction_to
import taipeibus.composeapp.generated.resources.bus_endpoints_both
import taipeibus.composeapp.generated.resources.bus_occupancy_comfortable
import taipeibus.composeapp.generated.resources.bus_occupancy_crowded
import taipeibus.composeapp.generated.resources.bus_occupancy_normal
import taipeibus.composeapp.generated.resources.bus_time_hours_minutes_ago
import taipeibus.composeapp.generated.resources.bus_time_inactive_route
import taipeibus.composeapp.generated.resources.bus_time_just_now
import taipeibus.composeapp.generated.resources.bus_time_minutes_ago
import taipeibus.composeapp.generated.resources.bus_time_minutes_seconds_ago
import taipeibus.composeapp.generated.resources.bus_time_seconds_ago
import taipeibus.composeapp.generated.resources.bus_time_unknown
import taipeibus.composeapp.generated.resources.city_new_taipei
import taipeibus.composeapp.generated.resources.city_taipei
import taipeibus.composeapp.generated.resources.eta_arriving
import taipeibus.composeapp.generated.resources.eta_last_bus_passed
import taipeibus.composeapp.generated.resources.eta_minutes
import taipeibus.composeapp.generated.resources.eta_not_departed
import taipeibus.composeapp.generated.resources.eta_not_operating_today
import taipeibus.composeapp.generated.resources.eta_soon
import taipeibus.composeapp.generated.resources.eta_traffic_control
import taipeibus.composeapp.generated.resources.eta_unavailable
import taipeibus.composeapp.generated.resources.route_endpoints_both

@Composable
fun BusInfo.directionLabel(): String {
    return when (goBack) {
        "0" -> if (destinationZh.isNotBlank()) {
            stringResource(Res.string.bus_direction_outbound_to, destinationZh)
        } else {
            stringResource(Res.string.bus_direction_outbound)
        }

        "1" -> if (departureZh.isNotBlank()) {
            stringResource(Res.string.bus_direction_inbound_to, departureZh)
        } else {
            stringResource(Res.string.bus_direction_inbound)
        }

        else -> stringResource(Res.string.bus_direction_operating)
    }
}

fun BusInfo.directionLabelNonComposable(): String {
    return when (goBack) {
        "0" -> if (destinationZh.isNotBlank()) "往 $destinationZh (去程)" else "去程"
        "1" -> if (departureZh.isNotBlank()) "往 $departureZh (返程)" else "返程"
        else -> "營運中"
    }
}

@Composable
private fun formatEndpointsLabel(
    departureZh: String,
    destinationZh: String,
    providerName: String,
    bothRes: StringResource,
): String {
    return when {
        departureZh.isNotBlank() && destinationZh.isNotBlank() -> {
            stringResource(bothRes, departureZh, destinationZh)
        }

        destinationZh.isNotBlank() -> stringResource(Res.string.bus_direction_to, destinationZh)
        departureZh.isNotBlank() -> departureZh
        else -> providerName
    }
}

@Composable
fun BusInfo.endpointsLabel(): String = formatEndpointsLabel(
    departureZh = departureZh,
    destinationZh = destinationZh,
    providerName = providerName,
    bothRes = Res.string.bus_endpoints_both,
)

@Composable
fun BusRouteMeta.endpointsLabel(): String = formatEndpointsLabel(
    departureZh = departureZh,
    destinationZh = destinationZh,
    providerName = providerName,
    bothRes = Res.string.route_endpoints_both,
)

@Composable
fun BusLineSearchResult.endpointsLabel(): String = formatEndpointsLabel(
    departureZh = departureZh,
    destinationZh = destinationZh,
    providerName = providerName,
    bothRes = Res.string.route_endpoints_both,
)

@Composable
fun BusInfo.carTypeLabel(): String {
    return when (carType) {
        "1" -> stringResource(Res.string.bus_car_type_low_floor)
        "2" -> stringResource(Res.string.bus_car_type_rehab)
        "3" -> stringResource(Res.string.bus_car_type_dog_friendly)
        else -> stringResource(Res.string.bus_car_type_regular)
    }
}

fun BusInfo.carTypeLabelNonComposable(): String {
    return when (carType) {
        "1" -> "低底盤"
        "2" -> "大復康巴士"
        "3" -> "狗狗友善公車"
        else -> "一般公車"
    }
}

@Composable
fun BusInfo.formatLocationTimeDiff(nowEpochMillis: Long): String {
    if (isInactiveRoutePlaceholder) return stringResource(Res.string.bus_time_inactive_route)
    val ts = dataTimeEpochMillis
        ?: return dataTime.substringAfter(' ', dataTime).ifBlank {
            stringResource(Res.string.bus_time_unknown)
        }
    val diffSec = ((nowEpochMillis - ts) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec <= 1L -> stringResource(Res.string.bus_time_just_now)
        diffSec < 60L -> stringResource(Res.string.bus_time_seconds_ago, diffSec)
        diffSec < 3600L -> {
            val mins = diffSec / 60L
            val secs = diffSec % 60L
            if (secs == 0L) {
                stringResource(Res.string.bus_time_minutes_ago, mins)
            } else {
                stringResource(Res.string.bus_time_minutes_seconds_ago, mins, secs)
            }
        }

        else -> {
            val hours = diffSec / 3600L
            val mins = (diffSec % 3600L) / 60L
            stringResource(Res.string.bus_time_hours_minutes_ago, hours, mins)
        }
    }
}

fun BusInfo.formatLocationTimeDiffNonComposable(nowEpochMillis: Long): String {
    if (isInactiveRoutePlaceholder) return "目前無發車"
    val ts = dataTimeEpochMillis ?: return dataTime.substringAfter(' ', dataTime).ifBlank { "未知" }
    val diffSec = ((nowEpochMillis - ts) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec <= 1L -> "剛剛"
        diffSec < 60L -> "${diffSec}秒前"
        diffSec < 3600L -> {
            val mins = diffSec / 60L
            val secs = diffSec % 60L
            if (secs == 0L) "${mins}分前" else "${mins}分${secs}秒前"
        }

        else -> {
            val hours = diffSec / 3600L
            val mins = (diffSec % 3600L) / 60L
            "${hours}小時${mins}分前"
        }
    }
}

@Composable
fun StopEtaInfo.displayText(): String {
    return when {
        estimateSeconds in 0..45 -> stringResource(Res.string.eta_arriving)
        estimateSeconds in 46..119 -> stringResource(Res.string.eta_soon)
        estimateSeconds >= 120 -> stringResource(Res.string.eta_minutes, estimateSeconds / 60)
        estimateSeconds == -1 -> stringResource(Res.string.eta_not_departed)
        estimateSeconds == -2 -> stringResource(Res.string.eta_traffic_control)
        estimateSeconds == -3 -> stringResource(Res.string.eta_last_bus_passed)
        estimateSeconds == -4 -> stringResource(Res.string.eta_not_operating_today)
        else -> stringResource(Res.string.eta_unavailable)
    }
}

fun StopEtaInfo.displayTextNonComposable(): String {
    return when {
        estimateSeconds in 0..45 -> "進站中"
        estimateSeconds in 46..119 -> "即將進站"
        estimateSeconds >= 120 -> "約 ${estimateSeconds / 60} 分"
        estimateSeconds == -1 -> "尚未發車"
        estimateSeconds == -2 -> "交管不停"
        estimateSeconds == -3 -> "末班已過"
        estimateSeconds == -4 -> "今日未營"
        else -> "暫無預估"
    }
}

@Composable
fun YouBikeStation.cityNameTw(): String {
    return when (areaCode.trim().uppercase()) {
        YouBikeStation.AREA_CODE_TAIPEI -> stringResource(Res.string.city_taipei)
        YouBikeStation.AREA_CODE_NEW_TAIPEI -> stringResource(Res.string.city_new_taipei)
        else -> TaiwanYouBikeAreas.cityNameTw(areaCode)
    }
}

fun YouBikeStation.cityNameTwNonComposable(): String {
    return TaiwanYouBikeAreas.cityNameTw(areaCode)
}

@Composable
fun BusOccupancyLevel.label(): String {
    return when (this) {
        BusOccupancyLevel.COMFORTABLE -> stringResource(Res.string.bus_occupancy_comfortable)
        BusOccupancyLevel.NORMAL -> stringResource(Res.string.bus_occupancy_normal)
        BusOccupancyLevel.CROWDED -> stringResource(Res.string.bus_occupancy_crowded)
    }
}

fun BusOccupancyLevel.labelNonComposable(): String {
    return when (this) {
        BusOccupancyLevel.COMFORTABLE -> "舒適"
        BusOccupancyLevel.NORMAL -> "一般"
        BusOccupancyLevel.CROWDED -> "擁擠"
    }
}
