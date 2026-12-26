package me.onvo.design.controls

import androidx.compose.runtime.Composable

@Composable
actual fun SystemBack(
    enabled: Boolean,
    onProgress: (Float) -> Unit,
    onCancel: () -> Unit,
    onBack: () -> Unit,
) {
    // iOS back navigation is handled by interactive edge gestures and top bar buttons.
}
