package com.example.taipeibus.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme(
    primary = TransitBlueDark,
    onPrimary = Color(0xFF002D52),
    primaryContainer = Color(0xFF00497E),
    onPrimaryContainer = Color(0xFFD6E7FF),
    secondary = TransitSecondaryDark,
    onSecondary = Color(0xFF1F3247),
    secondaryContainer = Color(0xFF283A4F),
    onSecondaryContainer = Color(0xFFDCE8F8),
    tertiary = TransitTertiaryDark,
    onTertiary = Color(0xFF4C1C00),
    tertiaryContainer = Color(0xFF6B2D07),
    onTertiaryContainer = Color(0xFFFFDBCB),
    background = TransitSurfaceDark,
    onBackground = Color(0xFFEDF2F8),
    surface = TransitSurfaceDark,
    onSurface = Color(0xFFEDF2F8),
    surfaceVariant = Color(0xFF273242),
    onSurfaceVariant = Color(0xFFBCC8D6),
    surfaceContainerLowest = Color(0xFF0D1219),
    surfaceContainerLow = TransitSurfaceContainerDark,
    surfaceContainer = Color(0xFF1E2734),
    surfaceContainerHigh = Color(0xFF253040),
    surfaceContainerHighest = Color(0xFF2E3B4E),
    outline = Color(0xFF7D8B9B),
    outlineVariant = Color(0xFF364354),
)

private val LightColorScheme = lightColorScheme(
    primary = TransitBlueLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E7FF),
    onPrimaryContainer = Color(0xFF001C3A),
    secondary = TransitSecondaryLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD9E4F2),
    onSecondaryContainer = Color(0xFF152334),
    tertiary = TransitTertiaryLight,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDBCB),
    onTertiaryContainer = Color(0xFF341000),
    background = TransitSurfaceLight,
    onBackground = Color(0xFF151C24),
    surface = TransitSurfaceLight,
    onSurface = Color(0xFF151C24),
    surfaceVariant = Color(0xFFE1E7EF),
    onSurfaceVariant = Color(0xFF445161),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = TransitSurfaceContainerLight,
    surfaceContainer = Color(0xFFE9EEF5),
    surfaceContainerHigh = Color(0xFFE3E9F2),
    surfaceContainerHighest = Color(0xFFDCE3ED),
)

@Composable
fun isAppInDarkTheme(): Boolean {
    return MaterialTheme.colorScheme.surface.luminance() < 0.35f
}

@Composable
fun TaipeiBusTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
    ) {
        CompositionLocalProvider(LocalContentColor provides colorScheme.onBackground) {
            content()
        }
    }
}
