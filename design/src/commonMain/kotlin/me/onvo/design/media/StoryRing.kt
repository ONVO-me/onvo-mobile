package me.onvo.design.media

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.roundToInt
import me.onvo.core.stories.RingStyle
import me.onvo.design.badges.BadgeArtwork
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoTheme

@Immutable
sealed interface StoryRingState {
    /** The person has no story. */
    data object None : StoryRingState

    data object Unseen : StoryRingState

    data object Seen : StoryRingState

    /** The reader's own place without a story yet: no ring, and a plus to add one. */
    data object Own : StoryRingState

    /** Custom ONVO Plus / Creator unseen story ring. */
    data class Plus(
        val mark: BadgeArtwork,
        val style: RingStyle = RingStyle.Standard,
    ) : StoryRingState
}

/** The ring of a person with a story. `Avatar(..., ring = ...)` draws it around a face. */
@Composable
fun StoryRing(
    state: StoryRingState,
    size: Dp,
    modifier: Modifier = Modifier,
    isSquare: Boolean = false,
    address: String? = null,
) {
    if (state is StoryRingState.Plus) {
        PlusRing(
            style = state.style,
            mark = state.mark,
            size = size,
            modifier = modifier,
            address = address,
            isSquare = isSquare,
        )
        return
    }
    val colors = OnvoTheme.colors
    val color by animateColorAsState(
        when (state) {
            StoryRingState.Unseen -> colors.ring
            StoryRingState.Seen -> colors.hairline
            StoryRingState.None, StoryRingState.Own, is StoryRingState.Plus -> Color.Transparent
        },
        OnvoMotion.fade(),
    )
    Canvas(modifier.size(size)) {
        val width = storyRingWidth(size).toPx()
        if (isSquare) {
            val inset = width / 2f
            val side = this.size.minDimension - width
            val radius = side * 0.26f
            drawRoundRect(
                color = color,
                topLeft = Offset(inset, inset),
                size = Size(side, side),
                cornerRadius = CornerRadius(radius, radius),
                style = Stroke(width),
            )
        } else {
            drawCircle(color, radius = (this.size.minDimension - width) / 2, style = Stroke(width))
        }
    }
}

private fun storyRingWidth(size: Dp): Dp = if (size >= 90.dp) 3.dp else 2.dp

/** The space between the outside of the ring and the face. */
internal fun storyRingInset(size: Dp): Dp = storyRingWidth(size) + max(2, (size.value * 0.045f).roundToInt()).dp
