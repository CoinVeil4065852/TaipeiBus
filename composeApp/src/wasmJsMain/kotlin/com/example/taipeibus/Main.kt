@file:OptIn(
    androidx.compose.ui.ExperimentalComposeUiApi::class,
    ExperimentalWasmJsInterop::class,
)

package com.example.taipeibus

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.window.ComposeViewport
import com.example.taipeibus.data.WebIndexedDbCacheStore
import com.example.taipeibus.data.WebLocalStorageSettingsStore
import com.example.taipeibus.data.WebMetroDataSource
import com.example.taipeibus.data.WebPlatformHttpClient
import com.example.taipeibus.data.WebPlatformLiveStreamClient
import com.example.taipeibus.map.WebMapStyleProvider
import com.example.taipeibus.platform.PlatformAppDeps
import com.example.taipeibus.platform.WebIoBridge
import com.example.taipeibus.platform.toByteArray
import kotlinx.coroutines.await
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.configureWebResources
import org.khronos.webgl.Uint8Array

fun main() {
    configureWebResources {
        resourcePathMapping { path ->
            val normalized = if (path.startsWith("./") || path.startsWith("/")) path else "./$path"
            val sep = if (normalized.contains('?')) "&" else "?"
            "$normalized${sep}v=$WEB_RESOURCES_HASH"
        }
    }

    ComposeViewport(viewportContainerId = "compose-root") {
        val deps = remember {
            val baseUrl = WebIoBridge.resolveBackendOrigin()
            PlatformAppDeps(
                httpClient = WebPlatformHttpClient(baseUrl = baseUrl),
                liveStreamClient = WebPlatformLiveStreamClient(baseUrl = baseUrl),
                localCacheStore = WebIndexedDbCacheStore(),
                settingsStore = WebLocalStorageSettingsStore(),
                metroDataSource = WebMetroDataSource(),
                mapStyleProvider = WebMapStyleProvider(),
                appVersionName = "Web",
            )
        }

        var cjkFontFamily by remember { mutableStateOf<FontFamily?>(null) }

        LaunchedEffect(Unit) {
            launch {
                val fontBytes = runCatching {
                    WebIoBridge.loadWebCjkFontBytes().await<Uint8Array?>()?.toByteArray()
                }.getOrNull()
                if (fontBytes != null && fontBytes.isNotEmpty()) {
                    runCatching {
                        FontFamily(
                            Font(
                                identity = "NotoSansTC-400",
                                data = fontBytes,
                                weight = FontWeight.Normal,
                                style = FontStyle.Normal,
                                variationSettings = FontVariation.Settings(
                                    FontWeight.Normal,
                                    FontStyle.Normal,
                                ),
                            ),
                            Font(
                                identity = "NotoSansTC-700",
                                data = fontBytes,
                                weight = FontWeight.Bold,
                                style = FontStyle.Normal,
                                variationSettings = FontVariation.Settings(
                                    FontWeight.Bold,
                                    FontStyle.Normal,
                                ),
                            ),
                        )
                    }.getOrNull()?.let { cjkFontFamily = it }
                }
            }
            WebIoBridge.removeLoadingOverlay()
        }

        TaipeiBusApp(
            deps = deps,
            fontFamily = cjkFontFamily,
            onDarkThemeChanged = { isDarkTheme ->
                WebIoBridge.setHtmlTheme(isDarkTheme)
            },
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    // ComposeViewport's SkiaLayer clears the WebGL2 framebuffer to opaque white each frame.
                    // Clear back to (0, 0, 0, 0) using an opaque source color (avoiding any zero-alpha
                    // draw-skip) so #map-root (MapLibre GL JS) renders directly beneath Compose overlays.
                    drawRect(
                        color = Color.Black,
                        blendMode = BlendMode.Clear,
                    )
                },
        )
    }
}
