package me.onvo.feature.stories.viewer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.unit.Density

/** What a finger does in the viewer: it moves the card, and then says what that meant. */
@Composable
internal fun rememberTouches(
    state: StoryViewerState,
    motion: StoryMotion,
    width: Float,
    density: Density,
    isRtl: Boolean,
    isWriting: Boolean,
    onIntent: (StoryViewerIntent) -> Unit,
    exits: StoryExits,
    cardLeft: () -> Float,
    onStopWriting: () -> Unit,
): StoryTouchHandler {
    val now by rememberUpdatedState(state)
    val writes by rememberUpdatedState(isWriting)
    val intent by rememberUpdatedState(onIntent)
    val exit by rememberUpdatedState(exits)
    val stop by rememberUpdatedState(onStopWriting)
    val left by rememberUpdatedState(cardLeft)
    return remember(motion, width, density, isRtl) {
        object : StoryTouchHandler {
            private val person get() = now.playback?.person.orEmpty()

            override val isReady: Boolean get() = !motion.isLeaving && motion.open > 0.9f

            override fun tap(x: Float) {
                if (writes) return stop()
                val isForward = StoryTouch.leadsForward(((x - left()) / width).coerceIn(0f, 1f), isRtl)
                intent(if (isForward) StoryViewerIntent.Next else StoryViewerIntent.Back)
            }

            override fun hold(isHeld: Boolean) {
                if (writes && isHeld) return
                motion.isHeld = isHeld
                intent(StoryViewerIntent.Pause(StoryPause.Hold, isHeld))
            }

            override fun drag(
                axis: StoryTouch.Axis,
                way: Float,
            ) {
                if (writes) return stop()
                intent(StoryViewerIntent.Pause(StoryPause.Drag, true))
                when (axis) {
                    StoryTouch.Axis.Horizontal -> {
                        val leadsOn = (way < 0) != isRtl
                        motion.dragTo(
                            person,
                            if ((if (leadsOn) now.after else now.before) ==
                                null
                            ) {
                                StoryTouch.resisted(way, width)
                            } else {
                                way
                            },
                        )
                    }
                    StoryTouch.Axis.Vertical -> motion.pullTo(if (way > 0) way else StoryTouch.resisted(way, width))
                }
            }

            override fun drop(
                axis: StoryTouch.Axis,
                way: Float,
                velocity: Float,
            ) = with(density) {
                if (writes) return@with cancel()
                when (axis) {
                    StoryTouch.Axis.Horizontal ->
                        when (StoryTouch.person(way.toDp().value, velocity.toDp().value, width.toDp().value, isRtl)) {
                            1 -> if (now.after == null) exit.onClose() else turn(way, velocity) { intent(StoryViewerIntent.NextPerson) }
                            -1 -> if (now.before == null) startOver() else turn(way, velocity) { intent(StoryViewerIntent.PreviousPerson) }
                            else -> cancel()
                        }
                    StoryTouch.Axis.Vertical ->
                        when (StoryTouch.pull(way.toDp().value, velocity.toDp().value)) {
                            // It stays where the finger left it and goes from there.
                            StoryTouch.Pull.Close -> exit.onClose()
                            StoryTouch.Pull.Open -> {
                                cancel()
                                intent(StoryViewerIntent.OpenBelow)
                            }
                            StoryTouch.Pull.None -> cancel()
                        }
                }
            }

            private fun turn(
                way: Float,
                velocity: Float,
                arrived: () -> Unit,
            ) = motion.commit(
                if (way <
                    0
                ) {
                    -width
                } else {
                    width
                },
                velocity,
                arrived,
            )

            private fun startOver() {
                cancel()
                intent(StoryViewerIntent.PreviousPerson)
            }

            override fun cancel() {
                motion.isHeld = false
                motion.release()
                intent(StoryViewerIntent.Pause(StoryPause.Drag, false))
            }
        }
    }
}
