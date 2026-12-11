package com.example.taipeibus.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.taipeibus.shared.TaipeiTimeUtils
import kotlinx.coroutines.CoroutineDispatcher
import kotlin.math.abs
import kotlin.math.roundToLong

expect fun currentTimeMillis(): Long

expect fun elapsedRealtimeMillis(): Long

expect val ioDispatcher: CoroutineDispatcher

expect class PlatformLock()

expect fun <T> withPlatformLock(lock: PlatformLock, block: () -> T): T

@Composable
expect fun PlatformBackHandler(enabled: Boolean = true, onBack: () -> Unit)

@Composable
expect fun Modifier.webOverlayHitTarget(key: String): Modifier

@Composable
expect fun WebFullscreenOverlayGuard(active: Boolean)

fun formatOneDecimal(value: Double): String {
    if (!value.isFinite()) return "0.0"
    var scaled = (value * 10.0).roundToLong()
    val sign = if (scaled < 0L) "-" else ""
    scaled = abs(scaled)
    return "$sign${scaled / 10L}.${scaled % 10L}"
}

fun formatEpochTaipeiSlash(epochMillis: Long): String {
    return TaipeiTimeUtils.formatTaipeiDataTime(epochMillis).replace('-', '/')
}
