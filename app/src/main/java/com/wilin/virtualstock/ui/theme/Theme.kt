package com.wilin.virtualstock.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
    primary = AccentOrange,
    onPrimary = Color(0xFF1A1208),
    primaryContainer = AccentOrangeSoft,
    onPrimaryContainer = Color(0xFFFFD9AC),
    secondary = RiseRed,
    onSecondary = Color.White,
    tertiary = InfoBlue,
    background = NightBg,
    onBackground = TextPrimary,
    surface = NightSurface,
    onSurface = TextPrimary,
    surfaceVariant = NightSurface2,
    onSurfaceVariant = TextSecondary,
    outline = NightBorder,
    outlineVariant = NightBorder,
    error = RiseRed,
    onError = Color.White
)

@Composable
fun VirtualStockTheme(
    @Suppress("UNUSED_PARAMETER") darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        typography = Typography,
        content = content
    )
}
