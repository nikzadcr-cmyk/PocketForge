package com.pocketforge.app.core.designsystem

import androidx.compose.material3.Typography
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.pocketforge.app.R

/**
 * Typography (spec §5): Vazirmatn for UI (Persian + Latin), JetBrains Mono for code/terminal.
 * Full scale: Display / Headline / Title / Body / Label / Caption / Code / Terminal.
 */
val Vazirmatn = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_bold, FontWeight.Bold),
)

val JetBrainsMono = FontFamily(
    Font(R.font.jetbrainsmono_regular, FontWeight.Normal),
    Font(R.font.jetbrainsmono_medium, FontWeight.Medium),
)

private val noLigaturePlatform = PlatformTextStyle(includeFontPadding = false)

object PfType {
    fun typography(scaleFactor: Float = 1f, uiFamily: FontFamily = Vazirmatn): Typography {
        fun sp(v: Float) = (v * scaleFactor).sp
        return Typography(
            displayLarge = TextStyle(fontFamily = uiFamily, fontWeight = FontWeight.Bold, fontSize = sp(34f), lineHeight = sp(42f), platformStyle = noLigaturePlatform),
            displayMedium = TextStyle(fontFamily = uiFamily, fontWeight = FontWeight.Bold, fontSize = sp(28f), lineHeight = sp(36f), platformStyle = noLigaturePlatform),
            displaySmall = TextStyle(fontFamily = uiFamily, fontWeight = FontWeight.Bold, fontSize = sp(24f), lineHeight = sp(32f), platformStyle = noLigaturePlatform),
            headlineLarge = TextStyle(fontFamily = uiFamily, fontWeight = FontWeight.Bold, fontSize = sp(24f), lineHeight = sp(32f), platformStyle = noLigaturePlatform),
            headlineMedium = TextStyle(fontFamily = uiFamily, fontWeight = FontWeight.Bold, fontSize = sp(20f), lineHeight = sp(28f), platformStyle = noLigaturePlatform),
            headlineSmall = TextStyle(fontFamily = uiFamily, fontWeight = FontWeight.Medium, fontSize = sp(18f), lineHeight = sp(26f), platformStyle = noLigaturePlatform),
            titleLarge = TextStyle(fontFamily = uiFamily, fontWeight = FontWeight.Bold, fontSize = sp(18f), lineHeight = sp(26f), platformStyle = noLigaturePlatform),
            titleMedium = TextStyle(fontFamily = uiFamily, fontWeight = FontWeight.Medium, fontSize = sp(16f), lineHeight = sp(24f), platformStyle = noLigaturePlatform),
            titleSmall = TextStyle(fontFamily = uiFamily, fontWeight = FontWeight.Medium, fontSize = sp(14f), lineHeight = sp(20f), platformStyle = noLigaturePlatform),
            bodyLarge = TextStyle(fontFamily = uiFamily, fontWeight = FontWeight.Normal, fontSize = sp(16f), lineHeight = sp(24f), platformStyle = noLigaturePlatform),
            bodyMedium = TextStyle(fontFamily = uiFamily, fontWeight = FontWeight.Normal, fontSize = sp(14f), lineHeight = sp(21f), platformStyle = noLigaturePlatform),
            bodySmall = TextStyle(fontFamily = uiFamily, fontWeight = FontWeight.Normal, fontSize = sp(12f), lineHeight = sp(18f), platformStyle = noLigaturePlatform),
            labelLarge = TextStyle(fontFamily = uiFamily, fontWeight = FontWeight.Medium, fontSize = sp(14f), lineHeight = sp(20f), platformStyle = noLigaturePlatform),
            labelMedium = TextStyle(fontFamily = uiFamily, fontWeight = FontWeight.Medium, fontSize = sp(12f), lineHeight = sp(16f), platformStyle = noLigaturePlatform),
            labelSmall = TextStyle(fontFamily = uiFamily, fontWeight = FontWeight.Medium, fontSize = sp(11f), lineHeight = sp(14f), platformStyle = noLigaturePlatform),
        )
    }

    /** Code style used in editor, chat code blocks, diff view. */
    fun codeStyle(size: Float): TextStyle = TextStyle(
        fontFamily = JetBrainsMono,
        fontSize = size.sp,
        lineHeight = (size * 1.45f).sp,
        platformStyle = noLigaturePlatform,
    )

    /** Terminal text style — always LTR monospace. */
    fun terminalStyle(size: Float): TextStyle = TextStyle(
        fontFamily = JetBrainsMono,
        fontSize = size.sp,
        lineHeight = (size * 1.4f).sp,
        platformStyle = noLigaturePlatform,
    )
}
