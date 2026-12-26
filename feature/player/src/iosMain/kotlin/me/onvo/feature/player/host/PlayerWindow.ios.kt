package me.onvo.feature.player.host

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import me.onvo.domain.play.PlayStage
import me.onvo.play.contract.PlayGame
import platform.UIKit.UIApplication

@Composable
actual fun PlayerWindow(
    stage: PlayStage,
    orientation: PlayGame.Orientation?,
    keepsAwake: Boolean,
    onExpand: () -> Unit,
) {
    DisposableEffect(keepsAwake) {
        if (keepsAwake) UIApplication.sharedApplication.idleTimerDisabled = true
        onDispose {
            if (keepsAwake) UIApplication.sharedApplication.idleTimerDisabled = false
        }
    }
}
