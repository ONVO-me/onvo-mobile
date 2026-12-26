package me.onvo.feature.player.host

import androidx.compose.runtime.Composable
import me.onvo.domain.play.PlayStage
import me.onvo.play.contract.PlayGame

/** The window of a desktop stays as it is. */
@Composable
actual fun PlayerWindow(
    stage: PlayStage,
    orientation: PlayGame.Orientation?,
    keepsAwake: Boolean,
    onExpand: () -> Unit,
) = Unit
