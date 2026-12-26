package me.onvo.feature.compose.parts

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable

@Composable
internal actual fun BackHandler(
    enabled: Boolean,
    onBack: () -> Unit,
) {
    // Previews have no activity.
    if (LocalOnBackPressedDispatcherOwner.current != null) {
        androidx.activity.compose.BackHandler(enabled, onBack)
    }
}
