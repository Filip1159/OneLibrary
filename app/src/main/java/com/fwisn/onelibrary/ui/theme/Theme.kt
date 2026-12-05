package com.fwisn.onelibrary.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext

/** The user's theme choice; [SYSTEM] follows the phone's dark theme setting. */
enum class ThemeMode(val label: String) {
    SYSTEM("System default"),
    LIGHT("Light"),
    DARK("Dark"),
}

@Composable
fun ThemeMode.isDark(): Boolean = when (this) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

private val DarkColorScheme = darkColorScheme(
    primary = NavyDarkPrimary,
    onPrimary = NavyDarkOnPrimary,
    primaryContainer = NavyDarkPrimaryContainer,
    onPrimaryContainer = NavyDarkOnPrimaryContainer,
    inversePrimary = NavyLightPrimary,
    secondary = LeatherDarkSecondary,
    onSecondary = LeatherDarkOnSecondary,
    secondaryContainer = LeatherDarkSecondaryContainer,
    onSecondaryContainer = LeatherDarkOnSecondaryContainer,
    tertiary = SlateDarkTertiary,
    onTertiary = SlateDarkOnTertiary,
    tertiaryContainer = SlateDarkTertiaryContainer,
    onTertiaryContainer = SlateDarkOnTertiaryContainer,
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkBackground,
    onSurface = DarkOnBackground,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceTint = NavyDarkPrimary,
    inverseSurface = DarkOnBackground,
    inverseOnSurface = LightInverseSurface,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    surfaceBright = DarkSurfaceBright,
    surfaceDim = DarkBackground,
    surfaceContainerLowest = DarkSurfaceContainerLowest,
    surfaceContainerLow = DarkSurfaceContainerLow,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    surfaceContainerHighest = DarkSurfaceContainerHighest,
)

private val LightColorScheme = lightColorScheme(
    primary = NavyLightPrimary,
    onPrimary = NavyLightOnPrimary,
    primaryContainer = NavyLightPrimaryContainer,
    onPrimaryContainer = NavyLightOnPrimaryContainer,
    inversePrimary = NavyDarkPrimary,
    secondary = LeatherLightSecondary,
    onSecondary = LeatherLightOnSecondary,
    secondaryContainer = LeatherLightSecondaryContainer,
    onSecondaryContainer = LeatherLightOnSecondaryContainer,
    tertiary = SlateLightTertiary,
    onTertiary = SlateLightOnTertiary,
    tertiaryContainer = SlateLightTertiaryContainer,
    onTertiaryContainer = SlateLightOnTertiaryContainer,
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightBackground,
    onSurface = LightOnBackground,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceTint = NavyLightPrimary,
    inverseSurface = LightInverseSurface,
    inverseOnSurface = LightInverseOnSurface,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    surfaceBright = LightBackground,
    surfaceDim = LightSurfaceDim,
    surfaceContainerLowest = LightSurfaceContainerLowest,
    surfaceContainerLow = LightSurfaceContainerLow,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    surfaceContainerHighest = LightSurfaceContainerHighest,
)

/** Colors of the app header: the top bar and the library tabs under it. */
@Immutable
data class HeaderColors(
    val container: Color,
    val content: Color,
    /** Secondary text and unselected tabs. */
    val subtle: Color,
    /** Selected-tab indicator. */
    val accent: Color,
) {
    /** Whether the status bar icons over the header must be light. */
    val needsLightIcons: Boolean get() = container.luminance() < 0.5f
}

private fun brandHeader(dark: Boolean) = HeaderColors(
    container = if (dark) HeaderDark else HeaderLight,
    content = OnHeader,
    subtle = OnHeader.copy(alpha = 0.72f),
    accent = HeaderAccent,
)

private fun ColorScheme.tonalHeader() = HeaderColors(
    container = primaryContainer,
    content = onPrimaryContainer,
    subtle = onPrimaryContainer.copy(alpha = 0.72f),
    accent = primary,
)

val LocalHeaderColors = staticCompositionLocalOf { brandHeader(dark = false) }

/** Whether wallpaper colors (Android 12+ dynamic color) can be used on this phone. */
val wallpaperColorsSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** The header colors for a theme, also needed outside the theme to style the status bar. */
fun headerColorsFor(darkTheme: Boolean, wallpaperColors: Boolean, scheme: ColorScheme?): HeaderColors =
    if (wallpaperColors && scheme != null) scheme.tonalHeader() else brandHeader(darkTheme)

private val ColorScheme.isDark: Boolean get() = surface.luminance() < 0.5f

/** Green for "available", readable on light and dark surfaces. */
val ColorScheme.available: Color get() = if (isDark) Color(0xFF81C784) else Color(0xFF1E6B26)

/** Amber badge for books due within a few days. */
val ColorScheme.dueSoonContainer: Color get() = if (isDark) Color(0xFF5C4400) else Color(0xFFFFE08A)
val ColorScheme.onDueSoonContainer: Color get() = if (isDark) Color(0xFFFFDF99) else Color(0xFF4A3800)

/**
 * The app theme: slate navy with a leather accent, or the phone's wallpaper colors when
 * [wallpaperColors] is on and the phone supports it (Android 12+).
 */
@Composable
fun OneLibraryTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    wallpaperColors: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = appColorScheme(darkTheme, wallpaperColors)
    val useWallpaper = wallpaperColors && wallpaperColorsSupported
    CompositionLocalProvider(LocalHeaderColors provides headerColorsFor(darkTheme, useWallpaper, colorScheme)) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content,
        )
    }
}

@Composable
fun appColorScheme(darkTheme: Boolean, wallpaperColors: Boolean): ColorScheme = when {
    wallpaperColors && wallpaperColorsSupported -> {
        val context = LocalContext.current
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
    darkTheme -> DarkColorScheme
    else -> LightColorScheme
}
