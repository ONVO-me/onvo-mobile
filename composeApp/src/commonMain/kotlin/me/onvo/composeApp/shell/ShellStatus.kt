package me.onvo.composeApp.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import me.onvo.domain.live.AccountCounts
import me.onvo.domain.people.Author
import me.onvo.domain.play.PlayStage
import me.onvo.navigation.Slot

/** What the frame of the app shows about everything that goes on. */
@Immutable
internal data class ShellStatus(
    /** Null for a guest. */
    val me: Author? = null,
    val counts: AccountCounts = AccountCounts(),
    val buildBadge: Int = 0,
    val linkBadge: Int = 0,
    val stage: PlayStage = PlayStage.None,
    val hasMusic: Boolean = false,
    val isOnline: Boolean = true,
) {
    /** What floats above the bar. The music makes room for a game. */
    val capsule: Slot?
        get() =
            when {
                stage == PlayStage.Minimized -> Slot.NowPlaying
                hasMusic && stage == PlayStage.None -> Slot.MiniMusic
                else -> null
            }
}

internal object BarSize {
    val bar = 64.dp
    val capsule = 52.dp
    val rail = 88.dp
}

/**
 * Tablets, unfolded phones and desktop windows have their tabs at the edge.
 * Phones (including a phone momentarily rotated to landscape while leaving a game) have a
 * short height (< 480 dp) and always keep the bottom tab bar so navigation never jumps to the side.
 */
@Composable
internal fun usesRail(): Boolean {
    val size = LocalWindowInfo.current.containerSize
    return with(LocalDensity.current) {
        size.width.toDp() >= 600.dp && size.height.toDp() >= 480.dp
    }
}
