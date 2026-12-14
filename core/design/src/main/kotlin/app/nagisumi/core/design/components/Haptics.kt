// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.design.components

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/** View-backed haptics that respect the user's system haptic settings. */
@Stable
class Haptics(private val view: View) {
    fun tick() = view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)

    fun confirm() = view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)

    fun reject() = view.performHapticFeedback(HapticFeedbackConstants.REJECT)

    fun press() = view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)

    fun longPress() = view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
}

@Composable
fun rememberHaptics(): Haptics {
    val view = LocalView.current
    return remember(view) { Haptics(view) }
}
