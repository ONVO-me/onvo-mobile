package me.onvo.feature.stories.viewer

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min

/** Where the card of a story stands: 9:16, or as tall as the screen allows. */
@Immutable
internal data class StoryLayout(
    val card: DpSize,
    /** From the side where a line begins, and from the top. */
    val start: Dp,
    val top: Dp,
    /** There is room next to the card, on tablets and in landscape. */
    val hasArrows: Boolean,
    /** What can be done about the story stands next to the card, on a phone that lies on its side. */
    val isBeside: Boolean,
    /** The width of the bar when it stands beside. */
    val bar: Dp,
) {
    fun arrowBefore(gap: Dp): Dp = (start - gap - ARROW).coerceAtLeast(0.dp)

    fun arrowAfter(gap: Dp): Dp = start + card.width + gap

    companion object {
        private val PHONE = 560.dp
        private val FLAT = 480.dp
        private val ARROW = 48.dp
        private val MARGIN = 80.dp

        /**
         * @param space without the bars of the system.
         * @param bar the height of what can be done about the story, under the card.
         */
        fun of(
            space: DpSize,
            bar: Dp,
        ): StoryLayout {
            val isBeside = space.height < FLAT && space.width > space.height * 1.3f
            val height = (if (isBeside) space.height else space.height - bar).coerceAtLeast(1.dp)
            val width = space.width.coerceAtLeast(1.dp)
            val tall = width * (16f / 9f)
            val card =
                when {
                    isBeside -> DpSize(height * (9f / 16f), height)
                    tall <= height -> DpSize(width, tall)
                    // On a short phone the picture loses a little at the top, not the card its width.
                    width < PHONE -> DpSize(width, height)
                    else -> DpSize(height * (9f / 16f), height)
                }
            val free = width - card.width
            // The card stays in the middle of the screen as long as the bar has room beside it.
            val beside = min(360.dp, free - MARGIN * 2)
            return StoryLayout(
                card = card,
                start = if (isBeside) min(free / 2, free - beside - MARGIN).coerceAtLeast(0.dp) else free / 2,
                top = 0.dp,
                hasArrows = free > 200.dp,
                isBeside = isBeside,
                bar = beside,
            )
        }
    }
}
