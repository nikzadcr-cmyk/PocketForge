package com.pocketforge.app.util

import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Central haptics (spec §38): light tap for buttons, success/error/notify patterns.
 * Honors the Settings toggle via [enabled].
 */
object Haptics {
    var enabled: Boolean = true

    fun tap(view: View?) {
        if (!enabled || view == null) return
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    fun success(view: View?) {
        if (!enabled || view == null) return
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        } else {
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }
    }

    fun error(view: View?) {
        if (!enabled || view == null) return
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            view.performHapticFeedback(HapticFeedbackConstants.REJECT)
        } else {
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
    }
}
