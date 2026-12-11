package com.example.taipeibus

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.taipeibus.data.ThemeMode
import com.example.taipeibus.platform.PlatformAppDeps
import com.example.taipeibus.ui.BusMapScreen
import com.example.taipeibus.ui.BusMapViewModel
import com.example.taipeibus.ui.components.DESKTOP_BREAKPOINT
import com.example.taipeibus.ui.components.LocalIsDesktopLayout
import com.example.taipeibus.ui.theme.TaipeiBusTheme

@Composable
fun TaipeiBusApp(
    deps: PlatformAppDeps,
    fontFamily: FontFamily? = null,
    onDarkThemeChanged: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val busMapViewModel: BusMapViewModel = viewModel(key = "BusMapViewModel") {
        BusMapViewModel(deps)
    }
    val themeMode by busMapViewModel.themeModeFlow.collectAsStateWithLifecycle()
    val systemDark = isSystemInDarkTheme()
    val isDarkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    LaunchedEffect(systemDark) {
        busMapViewModel.updateSystemDarkMode(systemDark)
    }

    LaunchedEffect(isDarkTheme) {
        onDarkThemeChanged?.invoke(isDarkTheme)
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isDesktopLayout = maxWidth >= DESKTOP_BREAKPOINT
        CompositionLocalProvider(LocalIsDesktopLayout provides isDesktopLayout) {
            TaipeiBusTheme(
                darkTheme = isDarkTheme,
                fontFamily = fontFamily,
            ) {
                BusMapScreen(
                    viewModel = busMapViewModel,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
