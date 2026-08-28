package com.pocketforge.app.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

/**
 * App theme + context-aware layout direction (spec §4).
 * Global direction follows the active language; code surfaces override to LTR locally.
 */
data class PfThemeState(
    val dark: Boolean,
    val accent: PfColors.Accent,
    val fontScale: Float,
    val animations: String,
    val glass: Boolean,
    val haptics: Boolean,
)

val LocalPfTheme = staticCompositionLocalOf {
    PfThemeState(true, PfColors.purple, 1f, "normal", true, true)
}

@Composable
fun PocketForgeTheme(
    themeMode: String,
    accentName: String,
    fontScale: Float = 1f,
    animations: String = "normal",
    glass: Boolean = true,
    haptics: Boolean = true,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode.uppercase()) {
        "DARK" -> true
        "LIGHT" -> false
        else -> isSystemInDarkTheme()
    }
    val accent = PfColors.accentOf(accentName)

    val scheme = if (dark) darkColorScheme(
        primary = accent.primary,
        onPrimary = accent.onPrimary,
        secondary = PfColors.Success,
        tertiary = PfColors.Warning,
        background = PfColors.DarkBackground,
        onBackground = PfColors.DarkTextPrimary,
        surface = PfColors.DarkSurface,
        onSurface = PfColors.DarkTextPrimary,
        surfaceVariant = PfColors.DarkSurfaceHigh,
        onSurfaceVariant = PfColors.DarkTextSecondary,
        surfaceContainerLowest = PfColors.DarkBackground,
        surfaceContainerLow = PfColors.DarkSurface,
        surfaceContainer = PfColors.DarkSurfaceHigh,
        surfaceContainerHigh = PfColors.DarkSurfaceHigh,
        surfaceContainerHighest = PfColors.DarkSurfaceHighest,
        surfaceTint = Color.Transparent,
        outline = PfColors.DarkBorder,
        outlineVariant = PfColors.DarkBorder.copy(alpha = 0.55f),
        error = PfColors.Error,
        primaryContainer = accent.soft,
        onPrimaryContainer = PfColors.DarkTextPrimary,
        inverseSurface = PfColors.DarkSurfaceHighest,
        inverseOnSurface = PfColors.DarkTextPrimary,
        scrim = Color(0xE6000000),
    ) else lightColorScheme(
        primary = accent.primary,
        onPrimary = accent.onPrimary,
        secondary = PfColors.Success,
        tertiary = PfColors.Warning,
        background = PfColors.LightBackground,
        onBackground = PfColors.LightTextPrimary,
        surface = PfColors.LightSurface,
        onSurface = PfColors.LightTextPrimary,
        surfaceVariant = PfColors.LightSurfaceHigh,
        onSurfaceVariant = PfColors.LightTextSecondary,
        surfaceContainerLowest = PfColors.LightBackground,
        surfaceContainerLow = PfColors.LightSurface,
        surfaceContainer = PfColors.LightSurfaceHigh,
        surfaceContainerHigh = PfColors.LightSurfaceHigh,
        surfaceContainerHighest = PfColors.LightSurfaceHighest,
        outline = PfColors.LightBorder,
        outlineVariant = PfColors.LightBorder.copy(alpha = 0.55f),
        error = PfColors.Error,
        primaryContainer = accent.soft,
        onPrimaryContainer = PfColors.LightTextPrimary,
    )

    CompositionLocalProvider(
        LocalPfTheme provides PfThemeState(dark, accent, fontScale, animations, glass, haptics),
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = PfType.typography(fontScale),
            content = content,
        )
    }
}

/** Forces LTR inside code/terminal/path surfaces (spec §4). */
@Composable
fun ForceLtr(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Ltr,
        content = content,
    )
}

/** Forces RTL inside prose surfaces when needed (spec §16 — per-message direction). */
@Composable
fun ForceRtl(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Rtl,
        content = content,
    )
}

/** App terminal code colors always resolve against the dark terminal palette. */
@Composable
fun codeColors(): SyntaxPalette = SyntaxPalette(
    keyword = if (LocalPfTheme.current.dark) Color(0xFFC792EA) else Color(0xFF7C4DFF),
    string = if (LocalPfTheme.current.dark) Color(0xFFC3E88D) else Color(0xFF2E7D32),
    number = if (LocalPfTheme.current.dark) Color(0xFFF78C6C) else Color(0xFFD84315),
    comment = if (LocalPfTheme.current.dark) Color(0xFF5B6478) else Color(0xFF78909C),
    plain = if (LocalPfTheme.current.dark) Color(0xFFD6DBE5) else Color(0xFF263238),
    type = if (LocalPfTheme.current.dark) Color(0xFF82AAFF) else Color(0xFF1565C0),
)

data class SyntaxPalette(
    val keyword: Color,
    val string: Color,
    val number: Color,
    val comment: Color,
    val plain: Color,
    val type: Color,
)
