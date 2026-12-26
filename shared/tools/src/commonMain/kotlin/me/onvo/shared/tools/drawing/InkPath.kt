package me.onvo.shared.tools.drawing

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** The shapes behind the strokes. Everything is one path, so that see-through ink stays even. */
internal object InkPath {
    /** The middle of a stroke, as curves through the points. Draw it with a round line. */
    fun centerLine(points: List<Float>): Path {
        val path = Path()
        val count = points.size / 3
        if (count == 0) return path
        path.moveTo(points[0], points[1])
        if (count == 1) {
            // A line without a length shows nothing, not even its round ends.
            path.lineTo(points[0] + 0.01f, points[1])
            return path
        }
        for (i in 1 until count - 1) {
            val x = points[i * 3]
            val y = points[i * 3 + 1]
            path.quadraticTo(x, y, (x + points[i * 3 + 3]) / 2, (y + points[i * 3 + 4]) / 2)
        }
        path.lineTo(points[count * 3 - 3], points[count * 3 - 2])
        return path
    }

    /** The outline of a stroke whose width follows the pressure. Fill it. */
    fun outline(
        points: List<Float>,
        width: Float,
    ): Path {
        val path = Path().apply { fillType = PathFillType.NonZero }
        val samples = sample(points, width)
        if (samples.size == 1) {
            val dot = samples.first()
            path.addOval(Rect(Offset(dot.x, dot.y), dot.radius))
            return path
        }
        var start = 0
        for (i in 1 until samples.lastIndex) {
            // The outline would fold over itself in a sharp corner. Two pieces with round ends do not.
            if (turnsSharply(samples[i - 1], samples[i], samples[i + 1])) {
                addPiece(path, samples, start, i)
                start = i
            }
        }
        addPiece(path, samples, start, samples.lastIndex)
        return path
    }

    private class Sample(
        val x: Float,
        val y: Float,
        val radius: Float,
    )

    private fun sample(
        points: List<Float>,
        width: Float,
    ): List<Sample> {
        val count = points.size / 3

        fun x(i: Int) = points[i * 3]

        fun y(i: Int) = points[i * 3 + 1]

        fun radius(i: Int) = width / 2 * (THINNEST + (1 - THINNEST) * points[i * 3 + 2])
        val samples = ArrayList<Sample>(count * 3)
        samples += Sample(x(0), y(0), radius(0))
        if (count == 1) return samples
        var fromX = x(0)
        var fromY = y(0)
        var fromRadius = radius(0)
        for (i in 1 until count) {
            val isLast = i == count - 1
            val toX = if (isLast) x(i) else (x(i) + x(i + 1)) / 2
            val toY = if (isLast) y(i) else (y(i) + y(i + 1)) / 2
            val toRadius = if (isLast) radius(i) else (radius(i) + radius(i + 1)) / 2
            val length = hypot(x(i) - fromX, y(i) - fromY) + hypot(toX - x(i), toY - y(i))
            val steps = ceil(length / SAMPLE_DISTANCE).toInt().coerceIn(1, 24)
            for (step in 1..steps) {
                val t = step / steps.toFloat()
                val rest = 1 - t
                samples +=
                    Sample(
                        rest * rest * fromX + 2 * rest * t * x(i) + t * t * toX,
                        rest * rest * fromY + 2 * rest * t * y(i) + t * t * toY,
                        fromRadius + (toRadius - fromRadius) * t,
                    )
            }
            fromX = toX
            fromY = toY
            fromRadius = toRadius
        }
        return samples
    }

    /** True where the line bends tighter than it is thick, so that its inner side would cross itself. */
    private fun turnsSharply(
        a: Sample,
        b: Sample,
        c: Sample,
    ): Boolean {
        val inX = b.x - a.x
        val inY = b.y - a.y
        val outX = c.x - b.x
        val outY = c.y - b.y
        val turn = abs(atan2(inX * outY - inY * outX, inX * outX + inY * outY))
        return turn > MOST_TURN || turn * b.radius > hypot(outX, outY) * 0.8f
    }

    /** All pieces run the same way around, so pieces that overlap add up instead of making holes. */
    private fun addPiece(
        path: Path,
        samples: List<Sample>,
        from: Int,
        to: Int,
    ) {
        if (to <= from) return
        val angles =
            FloatArray(to - from + 1) { index ->
                val i = from + index
                val before = samples[maxOf(from, i - 1)]
                val after = samples[minOf(to, i + 1)]
                atan2(after.y - before.y, after.x - before.x)
            }
        val first = samples[from]
        val firstAngle = angles.first() - QUARTER
        path.moveTo(first.x + cos(firstAngle) * first.radius, first.y + sin(firstAngle) * first.radius)
        for (i in from + 1..to) path.side(samples[i], angles[i - from] - QUARTER)
        path.cap(samples[to], angles.last() - QUARTER)
        for (i in to downTo from) path.side(samples[i], angles[i - from] + QUARTER)
        path.cap(first, angles.first() + QUARTER)
        path.close()
    }

    private fun Path.side(
        at: Sample,
        angle: Float,
    ) = lineTo(at.x + cos(angle) * at.radius, at.y + sin(angle) * at.radius)

    private fun Path.cap(
        at: Sample,
        fromAngle: Float,
    ) {
        for (step in 1 until CAP_STEPS) side(at, fromAngle + PI.toFloat() * step / CAP_STEPS)
    }

    private const val QUARTER = (PI / 2).toFloat()
    private const val CAP_STEPS = 10
    private const val SAMPLE_DISTANCE = 3f
    private const val THINNEST = 0.28f
    private const val MOST_TURN = 1f
}
