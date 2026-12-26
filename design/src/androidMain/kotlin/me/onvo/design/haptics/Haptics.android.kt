package me.onvo.design.haptics

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

@Composable
internal actual fun rememberDeviceHaptics(): Haptics {
    val view = LocalView.current
    return remember(view) { Haptics { view.performHapticFeedback(it.constant()) } }
}

private fun Haptic.constant(): Int = when (this) {
    Haptic.Select ->
        if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK
    Haptic.Tap -> HapticFeedbackConstants.CONTEXT_CLICK
    Haptic.Thud -> HapticFeedbackConstants.LONG_PRESS
    Haptic.Success ->
        if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
    Haptic.Warning ->
        if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.GESTURE_END else HapticFeedbackConstants.LONG_PRESS
    Haptic.Failure ->
        if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
}
