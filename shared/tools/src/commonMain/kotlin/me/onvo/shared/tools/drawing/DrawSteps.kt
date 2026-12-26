package me.onvo.shared.tools.drawing

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/** Highlighters are see-through on top of the opacity that somebody chose. */
private const val HIGHLIGHTER = 0.38f

/** Draws ink and shapes. The eraser needs a layer of its own below it, else it clears the screen. */
internal fun DrawScope.drawStep(step: DrawingStep) {
    when (step) {
        is DrawingStep.Ink -> drawInk(step)
        is DrawingStep.Shape -> drawShape(step)
        is DrawingStep.Fill, is DrawingStep.Paper, DrawingStep.Clear -> Unit
    }
}

private fun DrawScope.drawInk(ink: DrawingStep.Ink) {
    if (ink.points.size < 3) return
    val color = Color(ink.color).copy(alpha = ink.opacity)
    val round = Stroke(ink.width, cap = StrokeCap.Round, join = StrokeJoin.Round)
    when (ink.tool) {
        InkTool.Pen -> drawPath(InkPath.outline(ink.points, ink.width), color)
        InkTool.Marker -> drawPath(InkPath.centerLine(ink.points), color, style = round)
        InkTool.Highlighter ->
            drawPath(InkPath.centerLine(ink.points), color.copy(alpha = ink.opacity * HIGHLIGHTER), style = round)
        InkTool.Eraser ->
            drawPath(InkPath.centerLine(ink.points), Color.Black, style = round, blendMode = BlendMode.Clear)
    }
}

private fun DrawScope.drawShape(shape: DrawingStep.Shape) {
    val color = Color(shape.color).copy(alpha = shape.opacity)
    val style = Stroke(shape.width, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val from = Offset(shape.fromX, shape.fromY)
    val to = Offset(shape.toX, shape.toY)
    val corner = Offset(min(from.x, to.x), min(from.y, to.y))
    val size = Size(abs(to.x - from.x), abs(to.y - from.y))
    when (shape.kind) {
        ShapeKind.Line -> drawLine(color, from, to, shape.width, StrokeCap.Round)
        ShapeKind.Arrow -> drawPath(arrow(from, to, shape.width), color, style = style)
        ShapeKind.Rectangle -> drawRect(color, corner, size, style = style)
        ShapeKind.Ellipse -> drawOval(color, corner, size, style = style)
    }
}

private fun arrow(
    from: Offset,
    to: Offset,
    width: Float,
): Path {
    val length = hypot(to.x - from.x, to.y - from.y)
    val head = min(length * 0.6f, width * 3 + 24f)
    val angle = atan2(to.y - from.y, to.x - from.x)
    val spread = (PI / 6).toFloat()
    return Path().apply {
        moveTo(from.x, from.y)
        lineTo(to.x, to.y)
        moveTo(to.x - cos(angle - spread) * head, to.y - sin(angle - spread) * head)
        lineTo(to.x, to.y)
        lineTo(to.x - cos(angle + spread) * head, to.y - sin(angle + spread) * head)
    }
}
