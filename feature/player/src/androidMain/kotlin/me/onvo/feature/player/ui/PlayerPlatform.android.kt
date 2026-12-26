package me.onvo.feature.player.ui

import android.content.Context
import android.text.format.DateFormat
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext

internal actual fun Modifier.withoutEdgeGestures(): Modifier = systemGestureExclusion()

@Composable
internal actual fun rememberScreenReader(): Boolean {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager }
    var isOn by remember { mutableStateOf(manager?.isTouchExplorationEnabled == true) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { isOn = it }
        manager?.addTouchExplorationStateChangeListener(listener)
        onDispose { manager?.removeTouchExplorationStateChangeListener(listener) }
    }
    return isOn
}

@Composable
internal actual fun rememberIs24Hour(): Boolean {
    val context = LocalContext.current
    // The setting has no news of its own. A new configuration is a good moment to look again.
    return remember(LocalConfiguration.current) { DateFormat.is24HourFormat(context) }
}
