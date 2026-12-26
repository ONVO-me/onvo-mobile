package me.onvo.shared.tools.voice

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

/** How loud a recording was over time. */
internal object Waveform {
    /** What a note carries: enough for the widest bubble, and small in a message. */
    const val BARS = 48

    /**
     * Brings any number of measurements to [bars] values. Every bar takes the loudest of its part,
     * so short sounds stay visible, and a quiet recording is raised to the full height.
     */
    fun of(
        levels: List<Float>,
        bars: Int = BARS,
    ): ImmutableList<Float> {
        if (levels.isEmpty() || bars <= 0) return emptyList<Float>().toImmutableList()
        val loudest = levels.max().coerceAtLeast(QUIET)
        return List(bars) { bar ->
            val from = bar * levels.size / bars
            val to = ((bar + 1) * levels.size / bars).coerceIn(from + 1, levels.size.coerceAtLeast(from + 1))
            val peak = (from until to).maxOf { levels[it.coerceAtMost(levels.lastIndex)] }
            (peak / loudest).coerceIn(0f, 1f)
        }.toImmutableList()
    }

    /** Noise of a silent room is not made to look like speech. */
    private const val QUIET = 0.35f
}
