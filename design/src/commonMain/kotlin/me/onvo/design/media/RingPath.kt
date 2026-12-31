package me.onvo.design.media

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import me.onvo.core.stories.RingStyle

/**
 * Pure Compose geometry builders for all 14 ONVO 4.0.1 circular [RingStyle.Pattern] shapes and
 * business `SquareRing` stroke styles, matching iOS `RingPath.swift`.
 *
 * Callers build these inside `drawWithCache` so paths are allocated once per size/pattern change.
 */
internal object RingPath {
    sealed interface Geometry {
        data class Filled(
            val path: Path,
        ) : Geometry

        data class Stroked(
            val path: Path,
            val stroke: Stroke,
        ) : Geometry

        data class Multi(
            val parts: List<Geometry>,
        ) : Geometry
    }

    fun buildCircular(
        pattern: RingStyle.Pattern,
        side: Float,
        holeRatio: Float,
    ): Geometry {
        val cx = side / 2f
        val cy = side / 2f
        val outerR = side / 2f
        val innerR = (outerR * holeRatio).coerceIn(0f, outerR * 0.96f)
        val depth = (outerR - innerR).coerceAtLeast(1f)

        return when (pattern) {
            RingStyle.Pattern.Wave ->
                Geometry.Filled(band(cx, cy, outerR, innerR) { a -> (1.0 - 0.026 + 0.026 * cos(a * 16.0)).toFloat() })

            RingStyle.Pattern.Round ->
                Geometry.Filled(annulus(cx, cy, innerR + depth * 0.5f, depth * 0.36f))

            RingStyle.Pattern.Double ->
                Geometry.Multi(
                    listOf(
                        Geometry.Filled(annulus(cx, cy, innerR + depth * 0.14f, depth * 0.13f)),
                        Geometry.Filled(annulus(cx, cy, innerR + depth * 0.78f, depth * 0.13f)),
                    ),
                )

            RingStyle.Pattern.Dash -> {
                val r = innerR + depth * 0.5f
                val one = (2.0 * PI * r / 14.0).toFloat()
                val circle = Path().apply { addOval(Rect(cx - r, cy - r, cx + r, cy + r)) }
                Geometry.Stroked(
                    path = circle,
                    stroke =
                        Stroke(
                            width = depth * 0.6f,
                            cap = StrokeCap.Round,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(one * 0.46f, one * 0.54f)),
                        ),
                )
            }

            RingStyle.Pattern.Beads ->
                Geometry.Filled(
                    marks(cx, cy, innerR + depth * 0.5f, depth, count = 24) { p, px, py, _, s ->
                        val r = s * 0.4f
                        p.addOval(Rect(px - r, py - r, px + r, py + r))
                    },
                )

            RingStyle.Pattern.Hearts ->
                Geometry.Filled(
                    marks(cx, cy, innerR + depth * 0.5f, depth, count = 16) { p, px, py, rot, s ->
                        addTransformedHeart(p, px, py, rot, s)
                    },
                )

            RingStyle.Pattern.Stars ->
                Geometry.Filled(
                    marks(cx, cy, innerR + depth * 0.5f, depth, count = 16) { p, px, py, rot, s ->
                        addTransformedStar(p, px, py, rot, s)
                    },
                )

            RingStyle.Pattern.Bloom ->
                Geometry.Filled(band(cx, cy, outerR, innerR) { a -> (1.0 - 0.085 + 0.085 * abs(cos(a * 6.0))).toFloat() })

            RingStyle.Pattern.Burst ->
                Geometry.Filled(
                    band(cx, cy, outerR, innerR) { a ->
                        val turn = ((a / (2.0 * PI) * 26.0) % 1.0 + 1.0) % 1.0
                        (1.0 - 0.095 * (1.0 - abs(turn * 2.0 - 1.0))).toFloat()
                    },
                )

            RingStyle.Pattern.Pixel -> {
                val cell = side / 30f
                val path = Path()
                for (row in 0 until 30) {
                    val y = (row + 0.5f) * cell - cy
                    for (col in 0 until 30) {
                        val x = (col + 0.5f) * cell - cx
                        val dist = hypot(x, y)
                        if (dist > innerR + cell * 0.42f && dist < outerR - cell * 0.1f) {
                            path.addRect(Rect(col * cell, row * cell, (col + 1) * cell, (row + 1) * cell))
                        }
                    }
                }
                Geometry.Filled(path)
            }

            RingStyle.Pattern.Orbit -> {
                val track = Geometry.Filled(annulus(cx, cy, innerR + depth * 0.46f, depth * 0.1f))
                val moons =
                    Geometry.Filled(
                        marks(cx, cy, innerR + depth * 0.5f, depth, count = 3, startTurn = -0.125) { p, px, py, _, s ->
                            val r = s * 0.56f
                            p.addOval(Rect(px - r, py - r, px + r, py + r))
                        },
                    )
                Geometry.Multi(listOf(track, moons))
            }

            RingStyle.Pattern.Twist -> {
                val stroke = Stroke(width = depth * 0.26f, join = StrokeJoin.Round, cap = StrokeCap.Round)
                Geometry.Multi(
                    listOf(
                        Geometry.Stroked(twistStrand(cx, cy, innerR, depth, +1f), stroke),
                        Geometry.Stroked(twistStrand(cx, cy, innerR, depth, -1f), stroke),
                    ),
                )
            }

            RingStyle.Pattern.Comet -> Geometry.Filled(cometPath(cx, cy, innerR, depth))

            RingStyle.Pattern.Laurel -> {
                val stem = Geometry.Filled(annulus(cx, cy, innerR + depth * 0.3f, depth * 0.065f))
                val leaves = Geometry.Filled(laurelLeaves(cx, cy, innerR, depth))
                Geometry.Multi(listOf(stem, leaves))
            }
        }
    }

    fun DrawScope.drawGeometry(
        geometry: Geometry,
        brush: Brush,
    ) {
        when (geometry) {
            is Geometry.Filled -> drawPath(geometry.path, brush)
            is Geometry.Stroked -> drawPath(geometry.path, brush, style = geometry.stroke)
            is Geometry.Multi -> geometry.parts.forEach { drawGeometry(it, brush) }
        }
    }

    fun DrawScope.drawSquareRing(
        pattern: RingStyle.Pattern,
        brush: Brush,
        outerSide: Float,
        holeSide: Float,
    ) {
        val depth = ((outerSide - holeSide) / 2f).coerceAtLeast(1f)
        val inset = depth * 0.5f
        val side = (outerSide - depth).coerceAtLeast(1f)
        val corner = CornerRadius(side * 0.26f, side * 0.26f)
        when (pattern) {
            RingStyle.Pattern.Double, RingStyle.Pattern.Orbit, RingStyle.Pattern.Twist -> {
                val w = depth * 0.26f
                drawRoundRect(brush, Offset(w / 2f, w / 2f), Size(outerSide - w, outerSide - w), corner, style = Stroke(w))
                val innerInset = depth * 0.52f + w / 2f
                val innerSide = (outerSide - innerInset * 2f).coerceAtLeast(1f)
                val innerCorner = CornerRadius(innerSide * 0.26f, innerSide * 0.26f)
                drawRoundRect(brush, Offset(innerInset, innerInset), Size(innerSide, innerSide), innerCorner, style = Stroke(w))
            }

            RingStyle.Pattern.Dash, RingStyle.Pattern.Comet, RingStyle.Pattern.Laurel ->
                drawRoundRect(
                    brush,
                    Offset(inset, inset),
                    Size(side, side),
                    corner,
                    style =
                        Stroke(
                            width = depth * 0.66f,
                            cap = StrokeCap.Round,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(depth * 1.5f, depth * 1.5f)),
                        ),
                )

            RingStyle.Pattern.Beads, RingStyle.Pattern.Hearts, RingStyle.Pattern.Stars ->
                drawRoundRect(
                    brush,
                    Offset(inset, inset),
                    Size(side, side),
                    corner,
                    style =
                        Stroke(
                            width = depth * 0.72f,
                            cap = StrokeCap.Round,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.5f, depth * 1.3f)),
                        ),
                )

            RingStyle.Pattern.Pixel, RingStyle.Pattern.Burst ->
                drawRoundRect(
                    brush,
                    Offset(inset, inset),
                    Size(side, side),
                    corner,
                    style =
                        Stroke(
                            width = depth * 0.72f,
                            cap = StrokeCap.Butt,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(depth * 0.72f, depth * 0.5f)),
                        ),
                )

            RingStyle.Pattern.Wave, RingStyle.Pattern.Round, RingStyle.Pattern.Bloom ->
                drawRoundRect(brush, Offset(inset, inset), Size(side, side), corner, style = Stroke(depth * 0.72f))
        }
    }

    private fun band(
        cx: Float,
        cy: Float,
        outerR: Float,
        innerR: Float,
        edge: (Double) -> Float,
    ): Path {
        val outer = closedPolygon(cx, cy, 240) { a -> outerR * edge(a) }
        val inner = Path().apply { addOval(Rect(cx - innerR, cy - innerR, cx + innerR, cy + innerR)) }
        return Path().apply {
            fillType = PathFillType.EvenOdd
            op(outer, inner, PathOperation.Difference)
        }
    }

    private fun annulus(
        cx: Float,
        cy: Float,
        radius: Float,
        halfWidth: Float,
    ): Path {
        val outerR = radius + halfWidth
        val innerR = (radius - halfWidth).coerceAtLeast(0f)
        return Path().apply {
            fillType = PathFillType.EvenOdd
            addOval(Rect(cx - outerR, cy - outerR, cx + outerR, cy + outerR))
            addOval(Rect(cx - innerR, cy - innerR, cx + innerR, cy + innerR))
        }
    }

    private fun closedPolygon(
        cx: Float,
        cy: Float,
        steps: Int,
        radiusAt: (Double) -> Float,
    ): Path = Path().apply {
        for (i in 0 until steps) {
            val a = i.toDouble() / steps * 2.0 * PI
            val r = radiusAt(a)
            val x = cx + (cos(a) * r).toFloat()
            val y = cy + (sin(a) * r).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }

    private fun marks(
        cx: Float,
        cy: Float,
        radius: Float,
        depth: Float,
        count: Int,
        startTurn: Double = 0.0,
        drawMark: (Path, Float, Float, Double, Float) -> Unit,
    ): Path = Path().apply {
        for (step in 0 until count) {
            val angle = (step.toDouble() / count + startTurn) * 2.0 * PI - PI / 2.0
            val px = cx + (cos(angle) * radius).toFloat()
            val py = cy + (sin(angle) * radius).toFloat()
            drawMark(this, px, py, angle + PI / 2.0, depth)
        }
    }

    private fun twistStrand(
        cx: Float,
        cy: Float,
        innerR: Float,
        depth: Float,
        side: Float,
    ): Path = closedPolygon(cx, cy, 240) { a ->
        innerR + depth * (0.5f + side * 0.34f * sin(a * 9.0).toFloat())
    }

    private fun cometPath(
        cx: Float,
        cy: Float,
        innerR: Float,
        depth: Float,
    ): Path {
        val steps = 180
        val start = -PI / 2.0
        val endTurn = 0.955
        val midR = innerR + depth * 0.5f
        val outerPts = ArrayList<Offset>(steps + 1)
        val innerPts = ArrayList<Offset>(steps + 1)
        for (i in 0..steps) {
            val part = i.toDouble() / steps
            val angle = start + part * endTurn * 2.0 * PI
            val half = depth * (0.06f + 0.84f * part.toFloat()) / 2f
            val c = cos(angle).toFloat()
            val s = sin(angle).toFloat()
            outerPts += Offset(cx + c * (midR + half), cy + s * (midR + half))
            innerPts += Offset(cx + c * (midR - half), cy + s * (midR - half))
        }
        return Path().apply {
            outerPts.forEachIndexed { idx, pt -> if (idx == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y) }
            for (i in innerPts.lastIndex downTo 0) lineTo(innerPts[i].x, innerPts[i].y)
            close()
            val headAngle = start + endTurn * 2.0 * PI
            val hx = cx + (cos(headAngle) * midR).toFloat()
            val hy = cy + (sin(headAngle) * midR).toFloat()
            val hr = depth * 0.45f
            addOval(Rect(hx - hr, hy - hr, hx + hr, hy + hr))
        }
    }

    private fun laurelLeaves(
        cx: Float,
        cy: Float,
        innerR: Float,
        depth: Float,
    ): Path = Path().apply {
        val midR = innerR + depth * 0.52f
        val rx = depth * 0.82f
        val ry = depth * 0.29f
        for (side in intArrayOf(1, -1)) {
            for (step in 0 until 11) {
                val angle = PI / 2.0 - side * (0.1 + step.toDouble() / 11.0 * 2.72)
                val px = cx + (cos(angle) * midR).toFloat()
                val py = cy + (sin(angle) * midR).toFloat()
                val rot = angle - side * (PI / 2.0 - 0.42)
                addRotatedEllipse(this, px, py, rx, ry, rot)
            }
        }
    }

    private fun addRotatedEllipse(
        path: Path,
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        rot: Double,
    ) {
        val cr = cos(rot).toFloat()
        val sr = sin(rot).toFloat()
        val steps = 16
        for (i in 0 until steps) {
            val t = i.toDouble() / steps * 2.0 * PI
            val lx = cos(t).toFloat() * rx
            val ly = sin(t).toFloat() * ry
            val x = cx + lx * cr - ly * sr
            val y = cy + lx * sr + ly * cr
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
    }

    private fun addTransformedHeart(
        path: Path,
        cx: Float,
        cy: Float,
        rot: Double,
        s: Float,
    ) {
        val cr = cos(rot).toFloat()
        val sr = sin(rot).toFloat()
        fun pt(
            x: Float,
            y: Float,
        ): Offset {
            val sx = x * s
            val sy = y * s
            return Offset(cx + sx * cr - sy * sr, cy + sx * sr + sy * cr)
        }
        val p0 = pt(0f, 0.5f)
        val c1 = pt(-0.2f, 0.34f)
        val c2 = pt(-0.54f, 0.12f)
        val p1 = pt(-0.54f, -0.12f)
        val c3 = pt(-0.54f, -0.54f)
        val c4 = pt(-0.12f, -0.54f)
        val p2 = pt(0f, -0.22f)
        val c5 = pt(0.12f, -0.54f)
        val c6 = pt(0.54f, -0.54f)
        val p3 = pt(0.54f, -0.12f)
        val c7 = pt(0.54f, 0.12f)
        val c8 = pt(0.2f, 0.34f)
        path.moveTo(p0.x, p0.y)
        path.cubicTo(c1.x, c1.y, c2.x, c2.y, p1.x, p1.y)
        path.cubicTo(c3.x, c3.y, c4.x, c4.y, p2.x, p2.y)
        path.cubicTo(c5.x, c5.y, c6.x, c6.y, p3.x, p3.y)
        path.cubicTo(c7.x, c7.y, c8.x, c8.y, p0.x, p0.y)
        path.close()
    }

    private fun addTransformedStar(
        path: Path,
        cx: Float,
        cy: Float,
        rot: Double,
        s: Float,
    ) {
        val cr = cos(rot).toFloat()
        val sr = sin(rot).toFloat()
        for (step in 0 until 10) {
            val a = step.toDouble() / 10.0 * 2.0 * PI - PI / 2.0
            val reach = if (step % 2 == 0) 0.6f else 0.29f
            val lx = cos(a).toFloat() * reach * s
            val ly = sin(a).toFloat() * reach * s
            val x = cx + lx * cr - ly * sr
            val y = cy + lx * sr + ly * cr
            if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
    }
}
