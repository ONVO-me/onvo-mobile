package me.onvo.play.session

import kotlin.math.sqrt

/** Voice that fades with distance, with the same curve as the browser player. */
object SpatialMix {
    /**
     * Volume of one speaker between 0 and 1. A speaker without a position is silent. Without the
     * listener's own position nothing changes, which is null.
     */
    fun volume(
        listener: List<Double>?,
        speaker: List<Double>?,
        range: Double,
    ): Double? {
        if (!(range > 0) || listener == null || !isPosition(listener)) return null
        if (speaker == null || !isPosition(speaker)) return 0.0
        val dx = speaker[0] - listener[0]
        val dy = speaker[1] - listener[1]
        val dz = speaker.getOrElse(2) { 0.0 } - listener.getOrElse(2) { 0.0 }
        val x = minOf(1.0, sqrt(dx * dx + dy * dy + dz * dz) / range)
        return 1 - x * x * (3 - 2 * x)
    }

    private fun isPosition(point: List<Double>) = point.size in 2..3 && point.all { it.isFinite() }
}
