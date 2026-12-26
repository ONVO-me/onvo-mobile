package me.onvo.feature.compose.story

import kotlin.math.roundToInt

/** Where the thumbnails of a new story stand, in dp from the left edge in every language, like the finger that moves them. */
data class StoryStrip(
    val count: Int,
    /** The first photo stands on the right. */
    val isRightToLeft: Boolean,
) {
    val width: Float get() = if (count == 0) 0f else count * STEP - SPACING

    /** The left edge of a thumbnail. */
    fun left(place: Int): Float = (if (isRightToLeft) count - 1 - place else place) * STEP

    /** The place that is nearest to a thumbnail with this left edge. */
    fun place(left: Float): Int {
        val column = (left / STEP).roundToInt().coerceIn(0, (count - 1).coerceAtLeast(0))
        return if (isRightToLeft) count - 1 - column else column
    }

    /** Nobody can pull a thumbnail out of its row. */
    fun held(left: Float): Float = left.coerceIn(-SPACING, width - THUMB_WIDTH + SPACING)

    companion object {
        const val THUMB_WIDTH = 54f
        const val THUMB_HEIGHT = 96f
        const val SPACING = 8f
        private const val STEP = THUMB_WIDTH + SPACING
    }
}
