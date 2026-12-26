package me.onvo.feature.stories.viewer

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.abs
import kotlin.math.sign
import me.onvo.design.theme.OnvoMotion

/** The way from one person to the next, when it did not come from a finger. */
@Stable
private class Arrival(
    val from: StoryStop?,
    val side: Int,
) {
    /** From 1, where the last person is still in front, to 0. */
    val left = Animatable(if (from == null) 0f else 1f)
}

/**
 * The card on screen and the ones next to it, as sides of a cube that turns with the finger.
 * Stories of the same person change at once.
 */
@Composable
internal fun StoryPages(
    playback: StoryPlayback,
    before: StoryStop?,
    after: StoryStop?,
    motion: StoryMotion,
    width: Float,
    modifier: Modifier = Modifier,
    card: @Composable (stop: StoryStop, isCurrent: Boolean) -> Unit,
) {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val now = playback.order[playback.index]
    val last = remember { arrayOfNulls<StoryPlayback>(1) }
    val arrival =
        remember(playback.person) {
            val old = last[0]
            val isByFinger = motion.takeCommit()
            if (old == null || isByFinger || old.person == playback.person) {
                Arrival(null, 0)
            } else {
                Arrival(StoryStop(old.current, old.person), if (playback.index > old.index) 1 else -1)
            }
        }
    SideEffect { last[0] = playback }
    LaunchedEffect(arrival) {
        if (arrival.from !=
            null
        ) {
            arrival.left.animateTo(0f, if (motion.isReduced) OnvoMotion.fade() else OnvoMotion.layout())
        }
    }

    // In widths of the card, towards the end of the line.
    fun drag() = motion.side(playback.person) / width * if (isRtl) -1 else 1
    val side by remember(playback.person, width, isRtl) { derivedStateOf { -sign(drag()).toInt() } }
    val isArriving by remember(arrival) { derivedStateOf { arrival.left.value > 0.001f } }
    val neighbour =
        when (side) {
            1 -> after
            -1 -> before
            else -> null
        }
    val pages =
        buildList {
            arrival.from?.takeIf { isArriving && it.person != neighbour?.person }?.let { from ->
                add(
                    from to { arrival.side * (arrival.left.value - 1f) + drag() },
                )
            }
            neighbour?.takeIf { it.person != now.person }?.let { next -> add(next to { drag() + side }) }
            add(now to { drag() + arrival.side * arrival.left.value })
        }
    Box(modifier) {
        for ((stop, offset) in pages) {
            key(stop.person) {
                Box(Modifier.fillMaxSize().cubeSide(isRtl, motion.isReduced, offset)) { card(stop, stop.person == now.person) }
            }
        }
    }
}

/** @param offset 0 is in front, 1 waits at the end of the line, -1 has gone. */
private fun Modifier.cubeSide(
    isRtl: Boolean,
    isReduced: Boolean,
    offset: () -> Float,
): Modifier = graphicsLayer {
    val at = offset().coerceIn(-1f, 1f) * if (isRtl) -1 else 1
    if (isReduced) {
        alpha = 1f - abs(at)
    } else {
        translationX = at * size.width
        transformOrigin = TransformOrigin(if (at > 0) 0f else 1f, 0.5f)
        rotationY = 90f * at
        // Far away, or the edges would bend out of the screen.
        cameraDistance = 22f * density
        alpha = if (abs(at) >= 1f) 0f else 1f
    }
}.drawWithContent {
    drawContent()
    val away = abs(offset())
    // The side that turns away lies in the shade.
    if (away > 0.001f && !isReduced) drawRect(Color.Black, alpha = (away * 0.6f).coerceIn(0f, 1f))
}
