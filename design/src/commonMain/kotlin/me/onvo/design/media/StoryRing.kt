package me.onvo.design.media

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.roundToInt
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoTheme

enum class StoryRingState {
    /** The person has no story. */
    None,
    Unseen,
    Seen,

    /** The reader's own place without a story yet: no ring, and a plus to add one. */
    Own,
}

/** The ring of a person with a story. `Avatar(…, ring = …)` draws it around a face. */
@Composable
fun StoryRing(
    state: StoryRingState,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val colors = OnvoTheme.colors
    val color by animateColorAsState(
        when (state) {
            StoryRingState.Unseen -> colors.ring
            StoryRingState.Seen -> colors.hairline
            StoryRingState.None, StoryRingState.Own -> Color.Transparent
        },
        OnvoMotion.fade(),
    )
    Canvas(modifier.size(size)) {
        val width = storyRingWidth(size).toPx()
        drawCircle(color, radius = (this.size.minDimension - width) / 2, style = Stroke(width))
    }
}

private fun storyRingWidth(size: Dp): Dp = if (size >= 90.dp) 3.dp else 2.dp

/** The space between the outside of the ring and the face. */
internal fun storyRingInset(size: Dp): Dp = storyRingWidth(size) + max(2, (size.value * 0.045f).roundToInt()).dp
