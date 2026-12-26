package me.onvo.domain.posts

import kotlin.time.Duration
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Which cards of a feed are on screen, and for how long.
 *
 * The screen reports what it sees. This turns it into one impression per card and the time between
 * arriving and leaving. While something covers the feed no time passes.
 */
class FeedVisits(
    private val clock: TimeSource = TimeSource.Monotonic,
    private val onImpression: (messageId: String) -> Unit,
    private val onDwell: (messageId: String, time: Duration) -> Unit,
) {
    constructor(engagement: EngagementRepository) : this(
        onImpression = engagement::impression,
        onDwell = { id, time -> engagement.dwell(id, time.inWholeMilliseconds) },
    )

    private val visible = mutableMapOf<String, TimeMark?>()

    /** The feed itself is what the person sees: no sheet, no other tab, app in front. */
    var isWatched: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            visible.keys.toList().forEach { if (value) begin(it) else end(it) }
        }

    /** The cards that are on screen now, see [isSeen]. */
    fun show(ids: Set<String>) {
        (visible.keys - ids).forEach {
            if (isWatched) end(it)
            visible -= it
        }
        (ids - visible.keys).forEach {
            visible[it] = null
            if (isWatched) begin(it)
        }
    }

    private fun begin(id: String) {
        visible[id] = clock.markNow()
        onImpression(id)
    }

    private fun end(id: String) {
        val start = visible[id] ?: return
        visible[id] = null
        onDwell(id, start.elapsedNow())
    }

    companion object {
        /**
         * Half of the card is on screen, or the card fills half of the screen. Without the second
         * rule a card taller than two screens could never be seen.
         */
        fun isSeen(
            top: Int,
            height: Int,
            screen: Int,
        ): Boolean {
            if (height <= 0 || screen <= 0) return false
            val shown = minOf(top + height, screen) - maxOf(top, 0)
            return shown >= minOf(height, screen) / 2f
        }
    }
}
