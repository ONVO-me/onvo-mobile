package me.onvo.shared.tools.drawing

import kotlin.math.hypot

/**
 * Turns the raw positions of a finger or stylus into the points of a stroke. It takes the shake
 * out of the hand and invents a pressure for fingers, which have none that can be trusted.
 *
 * @param smoothing 0 follows the finger exactly, 1 is very calm and trails behind.
 */
internal class InkRecorder(
    private val width: Float,
    smoothing: Float,
    private val hasPressure: Boolean,
) {
    private val follow = 1f - smoothing.coerceIn(0f, 1f) * 0.8f
    private val points = ArrayList<Float>()
    private var x = 0f
    private var y = 0f
    private var pressure = START_PRESSURE

    val isEmpty: Boolean get() = points.isEmpty()

    /** A copy, so that drawing it is safe while more points arrive. */
    fun points(): List<Float> = points.toList()

    fun add(
        rawX: Float,
        rawY: Float,
        rawPressure: Float,
    ) {
        if (!rawX.isFinite() || !rawY.isFinite()) return
        if (points.isEmpty()) {
            x = rawX
            y = rawY
            if (hasPressure) pressure = rawPressure.coerceIn(0f, 1f)
            append()
            return
        }
        val nextX = x + (rawX - x) * follow
        val nextY = y + (rawY - y) * follow
        val distance = hypot(nextX - x, nextY - y)
        // Points closer than this add nothing but noise to the direction of the line.
        if (distance < MIN_DISTANCE) return
        val wanted = if (hasPressure) rawPressure.coerceIn(0f, 1f) else 1f - (distance / (width * 2 + 16f)).coerceIn(0f, 0.75f)
        pressure += (wanted - pressure) * PRESSURE_FOLLOW
        x = nextX
        y = nextY
        append()
    }

    /** Smoothing trails behind the finger. The end of the line still has to be where the finger left. */
    fun finish(
        rawX: Float,
        rawY: Float,
    ) {
        if (points.isEmpty() || !rawX.isFinite() || !rawY.isFinite()) return
        if (hypot(rawX - x, rawY - y) < MIN_DISTANCE) return
        x = rawX
        y = rawY
        append()
    }

    private fun append() {
        points.add(x)
        points.add(y)
        points.add(pressure)
    }

    private companion object {
        const val START_PRESSURE = 0.5f
        const val PRESSURE_FOLLOW = 0.28f
        const val MIN_DISTANCE = 1.2f
    }
}
