package me.onvo.feature.share.link

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import platform.UIKit.UIScreen

@Composable
internal actual fun BrightScreen(isOn: Boolean) {
    DisposableEffect(isOn) {
        val screen = UIScreen.mainScreen
        val previous = screen.brightness
        if (isOn) screen.brightness = 1.0
        onDispose {
            if (isOn) screen.brightness = previous
        }
    }
}
