package me.onvo.feature.player.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSLocale
import platform.Foundation.currentLocale
import platform.UIKit.UIAccessibilityIsVoiceOverRunning

internal actual fun Modifier.withoutEdgeGestures(): Modifier = this

@Composable
internal actual fun rememberScreenReader(): Boolean = UIAccessibilityIsVoiceOverRunning()

@Composable
internal actual fun rememberIs24Hour(): Boolean {
    val fmt = NSDateFormatter.dateFormatFromTemplate("j", options = 0u, locale = NSLocale.currentLocale)
    return fmt != null && !fmt.contains('a')
}
