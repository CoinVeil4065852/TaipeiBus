package com.example.taipeibus.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

actual fun currentTimeMillis(): Long = WebIoBridge.nowEpochMs().toLong()

actual fun elapsedRealtimeMillis(): Long = WebIoBridge.perfNowMs().toLong()

actual val ioDispatcher: CoroutineDispatcher = Dispatchers.Default

actual class PlatformLock

actual fun <T> withPlatformLock(lock: PlatformLock, block: () -> T): T = block()

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    DisposableEffect(enabled, onBack) {
        if (enabled) {
            val handle = WebIoBridge.addEscapeListener { onBack() }
            onDispose { handle.dispose() }
        } else {
            onDispose { }
        }
    }
}

@Composable
actual fun Modifier.webOverlayHitTarget(key: String): Modifier {
    val density = LocalDensity.current.density.coerceAtLeast(0.5f)
    DisposableEffect(key) {
        onDispose {
            WebMapBridge.unregisterHitTarget(key)
        }
    }
    return this.onGloballyPositioned { coords ->
        if (coords.isAttached) {
            val bounds = coords.boundsInWindow()
            if (bounds.width > 0f && bounds.height > 0f) {
                WebMapBridge.registerHitTarget(
                    key = key,
                    l = (bounds.left / density).toDouble(),
                    t = (bounds.top / density).toDouble(),
                    r = (bounds.right / density).toDouble(),
                    b = (bounds.bottom / density).toDouble(),
                )
            } else {
                WebMapBridge.unregisterHitTarget(key)
            }
        } else {
            WebMapBridge.unregisterHitTarget(key)
        }
    }
}

@Composable
actual fun WebFullscreenOverlayGuard(active: Boolean) {
    DisposableEffect(active) {
        if (active) {
            WebMapBridge.pushFullscreenOverlay()
            onDispose {
                WebMapBridge.popFullscreenOverlay()
            }
        } else {
            onDispose { }
        }
    }
}
