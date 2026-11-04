package com.example.taipeibus.ui.util

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.example.taipeibus.R
import com.example.taipeibus.data.BusInfo
import com.example.taipeibus.data.BusLineSearchResult
import com.example.taipeibus.data.BusRouteMeta
import com.example.taipeibus.data.StopEtaInfo
import com.example.taipeibus.data.YouBikeStation

// ---- BusInfo Display Formatters ----

@Composable
fun BusInfo.directionLabel(): String {
    return when (goBack) {
        "0" -> if (destinationZh.isNotBlank()) {
            stringResource(R.string.bus_direction_outbound_to, destinationZh)
        } else {
            stringResource(R.string.bus_direction_outbound)
        }

        "1" -> if (departureZh.isNotBlank()) {
            stringResource(R.string.bus_direction_inbound_to, departureZh)
        } else {
            stringResource(R.string.bus_direction_inbound)
        }

        else -> stringResource(R.string.bus_direction_operating)
    }
}

fun BusInfo.directionLabel(context: Context): String {
    return when (goBack) {
        "0" -> if (destinationZh.isNotBlank()) {
            context.getString(R.string.bus_direction_outbound_to, destinationZh)
        } else {
            context.getString(R.string.bus_direction_outbound)
        }

        "1" -> if (departureZh.isNotBlank()) {
            context.getString(R.string.bus_direction_inbound_to, departureZh)
        } else {
            context.getString(R.string.bus_direction_inbound)
        }

        else -> context.getString(R.string.bus_direction_operating)
    }
}

@Composable
fun BusInfo.endpointsLabel(): String {
    return when {
        departureZh.isNotBlank() && destinationZh.isNotBlank() -> {
            stringResource(R.string.bus_endpoints_both, departureZh, destinationZh)
        }

        destinationZh.isNotBlank() -> stringResource(R.string.bus_direction_to, destinationZh)
        departureZh.isNotBlank() -> departureZh
        else -> providerName
    }
}

@Composable
fun BusRouteMeta.endpointsLabel(): String {
    return when {
        departureZh.isNotBlank() && destinationZh.isNotBlank() -> {
            stringResource(R.string.route_endpoints_both, departureZh, destinationZh)
        }

        destinationZh.isNotBlank() -> stringResource(R.string.bus_direction_to, destinationZh)
        departureZh.isNotBlank() -> departureZh
        else -> providerName
    }
}

@Composable
fun BusLineSearchResult.endpointsLabel(): String {
    return when {
        departureZh.isNotBlank() && destinationZh.isNotBlank() -> {
            stringResource(R.string.route_endpoints_both, departureZh, destinationZh)
        }

        destinationZh.isNotBlank() -> stringResource(R.string.bus_direction_to, destinationZh)
        departureZh.isNotBlank() -> departureZh
        else -> providerName
    }
}

@Composable
fun BusInfo.carTypeLabel(): String {
    return when (carType) {
        "1" -> stringResource(R.string.bus_car_type_low_floor)
        "2" -> stringResource(R.string.bus_car_type_rehab)
        "3" -> stringResource(R.string.bus_car_type_dog_friendly)
        else -> stringResource(R.string.bus_car_type_regular)
    }
}

fun BusInfo.carTypeLabel(context: Context): String {
    return when (carType) {
        "1" -> context.getString(R.string.bus_car_type_low_floor)
        "2" -> context.getString(R.string.bus_car_type_rehab)
        "3" -> context.getString(R.string.bus_car_type_dog_friendly)
        else -> context.getString(R.string.bus_car_type_regular)
    }
}

@Composable
fun BusInfo.formatLocationTimeDiff(nowEpochMillis: Long): String {
    if (isInactiveRoutePlaceholder) return stringResource(R.string.bus_time_inactive_route)
    val ts = dataTimeEpochMillis
        ?: return dataTime.substringAfter(' ', dataTime).ifBlank {
            stringResource(R.string.bus_time_unknown)
        }
    val diffSec = ((nowEpochMillis - ts) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec <= 1L -> stringResource(R.string.bus_time_just_now)
        diffSec < 60L -> stringResource(R.string.bus_time_seconds_ago, diffSec)
        diffSec < 3600L -> {
            val mins = diffSec / 60L
            val secs = diffSec % 60L
            if (secs == 0L) {
                stringResource(R.string.bus_time_minutes_ago, mins)
            } else {
                stringResource(R.string.bus_time_minutes_seconds_ago, mins, secs)
            }
        }

        else -> {
            val hours = diffSec / 3600L
            val mins = (diffSec % 3600L) / 60L
            stringResource(R.string.bus_time_hours_minutes_ago, hours, mins)
        }
    }
}

fun BusInfo.formatLocationTimeDiff(nowEpochMillis: Long, context: Context?): String {
    if (isInactiveRoutePlaceholder) {
        return context?.getString(R.string.bus_time_inactive_route) ?: "目前無發車"
    }
    val ts = dataTimeEpochMillis
        ?: return dataTime.substringAfter(' ', dataTime).ifBlank {
            context?.getString(R.string.bus_time_unknown) ?: "未知"
        }
    val diffSec = ((nowEpochMillis - ts) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec <= 1L -> context?.getString(R.string.bus_time_just_now) ?: "剛剛"
        diffSec < 60L -> context?.getString(R.string.bus_time_seconds_ago, diffSec)
            ?: "${diffSec}秒前"

        diffSec < 3600L -> {
            val mins = diffSec / 60L
            val secs = diffSec % 60L
            if (secs == 0L) {
                context?.getString(R.string.bus_time_minutes_ago, mins) ?: "${mins}分前"
            } else {
                context?.getString(R.string.bus_time_minutes_seconds_ago, mins, secs)
                    ?: "${mins}分${secs}秒前"
            }
        }

        else -> {
            val hours = diffSec / 3600L
            val mins = (diffSec % 3600L) / 60L
            context?.getString(R.string.bus_time_hours_minutes_ago, hours, mins)
                ?: "${hours}小時${mins}分前"
        }
    }
}

// ---- StopEtaInfo Display Formatters ----

@Composable
fun StopEtaInfo.displayText(): String {
    return when {
        estimateSeconds in 0..45 -> stringResource(R.string.eta_arriving)
        estimateSeconds in 46..119 -> stringResource(R.string.eta_soon)
        estimateSeconds >= 120 -> stringResource(R.string.eta_minutes, estimateSeconds / 60)
        estimateSeconds == -1 -> stringResource(R.string.eta_not_departed)
        estimateSeconds == -2 -> stringResource(R.string.eta_traffic_control)
        estimateSeconds == -3 -> stringResource(R.string.eta_last_bus_passed)
        estimateSeconds == -4 -> stringResource(R.string.eta_not_operating_today)
        else -> stringResource(R.string.eta_unavailable)
    }
}

fun StopEtaInfo.displayText(context: Context?): String {
    return when {
        estimateSeconds in 0..45 -> context?.getString(R.string.eta_arriving) ?: "進站中"
        estimateSeconds in 46..119 -> context?.getString(R.string.eta_soon) ?: "即將進站"
        estimateSeconds >= 120 -> context?.getString(R.string.eta_minutes, estimateSeconds / 60)
            ?: "約 ${estimateSeconds / 60} 分"

        estimateSeconds == -1 -> context?.getString(R.string.eta_not_departed) ?: "尚未發車"
        estimateSeconds == -2 -> context?.getString(R.string.eta_traffic_control) ?: "交管不停"
        estimateSeconds == -3 -> context?.getString(R.string.eta_last_bus_passed) ?: "末班已過"
        estimateSeconds == -4 -> context?.getString(R.string.eta_not_operating_today) ?: "今日未營"
        else -> context?.getString(R.string.eta_unavailable) ?: "暫無預估"
    }
}

fun StopEtaInfo.shortMapLabel(context: Context? = null): String {
    return when {
        estimateSeconds in 0..45 -> context?.getString(R.string.eta_short_arriving) ?: "進站中"
        estimateSeconds in 46..119 -> context?.getString(R.string.eta_short_one_min) ?: "1分"
        estimateSeconds >= 120 -> context?.getString(
            R.string.eta_short_minutes,
            estimateSeconds / 60
        )
            ?: "${estimateSeconds / 60}分"

        estimateSeconds == -1 -> context?.getString(R.string.eta_short_not_departed) ?: "未發車"
        estimateSeconds == -3 -> context?.getString(R.string.eta_short_last_bus_passed) ?: "末班過"
        else -> ""
    }
}

// ---- YouBikeStation Display Formatters ----

@Composable
fun YouBikeStation.cityNameTw(): String {
    return when (areaCode) {
        YouBikeStation.AREA_CODE_TAIPEI -> stringResource(R.string.city_taipei)
        YouBikeStation.AREA_CODE_NEW_TAIPEI -> stringResource(R.string.city_new_taipei)
        else -> areaCode
    }
}

fun YouBikeStation.cityNameTw(context: Context?): String {
    return when (areaCode) {
        YouBikeStation.AREA_CODE_TAIPEI -> context?.getString(R.string.city_taipei) ?: "臺北市"
        YouBikeStation.AREA_CODE_NEW_TAIPEI -> context?.getString(R.string.city_new_taipei)
            ?: "新北市"

        else -> areaCode
    }
}
