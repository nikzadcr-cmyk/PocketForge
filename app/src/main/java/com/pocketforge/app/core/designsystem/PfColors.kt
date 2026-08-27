package com.pocketforge.app.core.designsystem

import androidx.compose.ui.graphics.Color

/**
 * PocketForge color system (spec §7). Dark-first, accent-tunable.
 * No scattered hex values in UI code — everything references these tokens.
 */
object PfColors {

    // Dark theme (primary mode)
    val DarkBackground = Color(0xFF0E0F13)
    val DarkSurface = Color(0xFF15171E)
    val DarkSurfaceHigh = Color(0xFF1C1F27)
    val DarkSurfaceHighest = Color(0xFF242833)
    val DarkBorder = Color(0xFF2A2E3A)
    val DarkTextPrimary = Color(0xFFE8E9EE)
    val DarkTextSecondary = Color(0xFFA9AEBD)
    val DarkTextTertiary = Color(0xFF6B7285)

    // Light theme
    val LightBackground = Color(0xFFF7F8FB)
    val LightSurface = Color(0xFFFFFFFF)
    val LightSurfaceHigh = Color(0xFFF0F2F7)
    val LightSurfaceHighest = Color(0xFFE6E9F0)
    val LightBorder = Color(0xFFD9DDE7)
    val LightTextPrimary = Color(0xFF191C22)
    val LightTextSecondary = Color(0xFF4B5160)
    val LightTextTertiary = Color(0xFF8A90A0)

    // Accents (spec §35 user-selectable)
    data class Accent(val primary: Color, val soft: Color, val onPrimary: Color)

    val purple = Accent(Color(0xFF7C5CFF), Color(0x2E7C5CFF), Color.White)
    val green = Accent(Color(0xFF00E676), Color(0x2E00E676), Color.Black)
    val blue = Accent(Color(0xFF0098FF), Color(0x2E0098FF), Color.Black)
    val orange = Accent(Color(0xFFFF8A3D), Color(0x2EFF8A3D), Color.Black)

    fun accentOf(name: String): Accent = when (name.lowercase()) {
        "green" -> green
        "blue" -> blue
        "orange" -> orange
        else -> purple
    }

    // Semantic
    val Success = Color(0xFF2FD57B)
    val Error = Color(0xFFFF5C5C)
    val Warning = Color(0xFFFFC24B)
    val Info = Color(0xFF58A6FF)

    // Terminal (always dark, LTR)
    val TerminalBackground = Color(0xFF0B0D11)
    val TerminalGreen = Color(0xFF3DDC84)
    val TerminalWhite = Color(0xFFD6DBE5)
    val TerminalRed = Color(0xFFFF6B6B)
    val TerminalYellow = Color(0xFFFFD75F)
    val TerminalBlue = Color(0xFF6BB4FF)
    val TerminalGray = Color(0xFF5B6478)
}
