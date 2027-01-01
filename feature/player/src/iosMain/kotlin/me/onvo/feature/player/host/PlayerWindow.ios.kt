package me.onvo.feature.player.host

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import me.onvo.domain.play.PlayStage
import me.onvo.platform.system.ScreenTurning
import me.onvo.platform.system.Turning
import me.onvo.play.contract.PlayGame
import platform.UIKit.UIApplication

@Composable
actual fun PlayerWindow(
    stage: PlayStage,
    orientation: PlayGame.Orientation?,
    keepsAwake: Boolean,
    onExpand: () -> Unit,
) {
    if (stage == PlayStage.FullScreen && orientation != null) {
        val wanted =
            when (orientation) {
                PlayGame.Orientation.Portrait -> Turning.Upright
                PlayGame.Orientation.Landscape -> Turning.Landscape
                PlayGame.Orientation.Any -> Turning.Free
            }
        DisposableEffect(wanted) {
            val ticket = ScreenTurning.request(wanted)
            onDispose { ticket.close() }
        }
    }
    DisposableEffect(keepsAwake) {
        if (keepsAwake) UIApplication.sharedApplication.idleTimerDisabled = true
        onDispose {
            if (keepsAwake) UIApplication.sharedApplication.idleTimerDisabled = false
        }
    }
}
