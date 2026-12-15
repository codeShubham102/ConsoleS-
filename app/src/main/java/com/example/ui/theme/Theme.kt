package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.example.model.ConsoleThemeId

val LocalConsolePalette = staticCompositionLocalOf { paletteForTheme(ConsoleThemeId.FLOW_BLUE, darkModeEnabled = true) }

@Composable
fun ConsoleSTheme(
    themeId: ConsoleThemeId = ConsoleThemeId.FLOW_BLUE,
    darkModeEnabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val palette = paletteForTheme(themeId, darkModeEnabled)
    val colorScheme = darkColorScheme(
        primary = palette.accent,
        onPrimary = Color(0xFF021022),
        primaryContainer = palette.wavePrimary,
        onPrimaryContainer = palette.textPrimary,
        secondary = palette.waveSecondary,
        onSecondary = Color.White,
        tertiary = palette.potatoLime,
        background = palette.bgDeep,
        onBackground = palette.textPrimary,
        surface = palette.glassSurface,
        onSurface = palette.textPrimary,
        surfaceVariant = palette.glassSurfaceElevated,
        onSurfaceVariant = palette.textSecondary,
        outline = palette.glassBorder,
        error = palette.dangerCoral
    )

    CompositionLocalProvider(LocalConsolePalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = ConsoleTypography,
            content = content
        )
    }
}
