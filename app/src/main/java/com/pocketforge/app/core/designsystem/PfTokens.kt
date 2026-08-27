package com.pocketforge.app.core.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/** Central dimensions/shapes (spec §7): zero magic numbers in screens. */
object PfDimens {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp

    val iconSm = 16.dp
    val iconMd = 24.dp
    val iconLg = 32.dp

    val touchTarget = 48.dp
    val listThumbnail = 44.dp

    val bottomBarHeight = 64.dp
    val editorGutterWidth = 44.dp

    val terminalHeightExpanded = 380.dp
}

object PfShapes {
    val card = RoundedCornerShape(16.dp)
    val cardSmall = RoundedCornerShape(12.dp)
    val chip = RoundedCornerShape(8.dp)
    val dialog = RoundedCornerShape(20.dp)
    val input = RoundedCornerShape(12.dp)
    val terminal = RoundedCornerShape(14.dp)
}

/** Motion tokens (spec §37): fast, purposeful animations only. */
object PfMotion {
    const val DURATION_FAST = 140
    const val DURATION_NORMAL = 220
    const val DURATION_SLOW = 320
}
