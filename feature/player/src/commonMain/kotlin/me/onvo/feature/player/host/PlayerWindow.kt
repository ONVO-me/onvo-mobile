package me.onvo.feature.player.host

import androidx.compose.runtime.Composable
import me.onvo.domain.play.PlayStage
import me.onvo.play.contract.PlayGame

/**
 * Everything the running game needs from the window it is shown in. Put it once above the
 * screens of the app, next to the player's overlay:
 *
 * - full screen with hidden system bars while [stage] is `FullScreen`, and the bars back after it,
 * - the orientation the game was made for, and the one of the app everywhere else,
 * - a screen that stays on while somebody plays,
 * - the question for the microphone,
 * - the way from the notification back into the game.
 *
 * @param orientation of the game that is open. Null when there is none.
 * @param keepsAwake false over a message that the game did not start.
 */
@Composable
expect fun PlayerWindow(
    stage: PlayStage,
    orientation: PlayGame.Orientation?,
    keepsAwake: Boolean,
    onExpand: () -> Unit,
)
