package me.onvo.feature.stories.viewer

import kotlin.math.abs

/** What a finger on the card means. All distances are in dp, so that every screen feels the same. */
internal object StoryTouch {
    /** A finger that rests this long holds the story. */
    const val HOLD_MILLIS = 220L

    /** The share of the card that leads back, at the side where a line begins. */
    private const val BACK = 0.35f

    enum class Axis { Horizontal, Vertical }

    fun axis(
        dx: Float,
        dy: Float,
    ): Axis = if (abs(dx) > abs(dy)) Axis.Horizontal else Axis.Vertical

    /** @param x from the left edge of the card, from 0 to 1. */
    fun leadsForward(
        x: Float,
        isRtl: Boolean,
    ): Boolean = (if (isRtl) 1 - x else x) >= BACK

    /**
     * Where a swipe to the side ends.
     *
     * @return 1 for the next person, -1 for the one before, 0 when the card goes back to its place.
     */
    fun person(
        dx: Float,
        velocity: Float,
        width: Float,
        isRtl: Boolean,
    ): Int {
        val isFling = abs(velocity) > 420 && velocity * dx > 0 && abs(dx) > 12
        val isFar = abs(dx) > width * 0.32f && velocity * dx > -200 * abs(dx)
        if (!isFling && !isFar) return 0
        return if ((dx < 0) != isRtl) 1 else -1
    }

    enum class Pull { Close, Open, None }

    fun pull(
        dy: Float,
        velocity: Float,
    ): Pull = when {
        dy > 110 && velocity > -300 || dy > 24 && velocity > 900 -> Pull.Close
        dy < -70 && velocity < 300 || dy < -20 && velocity < -700 -> Pull.Open
        else -> Pull.None
    }

    /** The first and the last person give way a little, and then no more. */
    fun resisted(
        distance: Float,
        width: Float,
    ): Float {
        if (width <= 0f) return 0f
        val share = abs(distance) / width
        val shown = width * 0.32f * (1 - 1 / (share * 1.2f + 1))
        return if (distance < 0) -shown else shown
    }
}
