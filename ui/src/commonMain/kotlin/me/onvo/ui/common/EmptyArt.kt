package me.onvo.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.onvo.ui.theme.OnvoColor

/** On-brand empty / error state illustrations matching iOS `EmptyArt.swift` (11 vector arts). */
enum class EmptyArt {
    Timeline,
    Inbox,
    Archive,
    Sent,
    Notifications,
    Profile,
    Bookmarks,
    Search,
    Discover,
    People,
    Offline,
}

@Composable
fun EmptyArtView(
    art: EmptyArt,
    size: Dp = 140.dp,
    modifier: Modifier = Modifier,
) {
    val brand = OnvoColor.brand
    val ink = OnvoColor.secondaryLabel

    Box(
        modifier =
            modifier
                .size(size)
                .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val scale = this.size.minDimension / 120f
            fun p(v: Float): Float = v * scale
            fun pt(x: Float, y: Float): Offset = Offset(p(x), p(y))
            val stroke3 = Stroke(width = p(3f), cap = StrokeCap.Round, join = StrokeJoin.Round)

            // Soft concentric brand halo
            drawCircle(color = brand.copy(alpha = 0.07f), radius = p(46f), center = pt(60f, 58f))
            drawCircle(color = brand.copy(alpha = 0.06f), radius = p(30f), center = pt(60f, 58f))

            fun fillStrokeRRect(
                x: Float,
                y: Float,
                w: Float,
                h: Float,
                r: Float,
                fillAlpha: Float,
                strokeAlpha: Float = 0.85f,
            ) {
                val topLeft = pt(x, y)
                val rectSize = Size(p(w), p(h))
                val cr = CornerRadius(p(r), p(r))
                if (fillAlpha > 0f) {
                    drawRoundRect(color = ink.copy(alpha = fillAlpha), topLeft = topLeft, size = rectSize, cornerRadius = cr)
                }
                if (strokeAlpha > 0f) {
                    drawRoundRect(
                        color = ink.copy(alpha = strokeAlpha),
                        topLeft = topLeft,
                        size = rectSize,
                        cornerRadius = cr,
                        style = stroke3,
                    )
                }
            }

            fun fillStrokePath(
                path: Path,
                fillAlpha: Float,
                strokeAlpha: Float = 0.85f,
            ) {
                if (fillAlpha > 0f) drawPath(path = path, color = ink.copy(alpha = fillAlpha))
                if (strokeAlpha > 0f) drawPath(path = path, color = ink.copy(alpha = strokeAlpha), style = stroke3)
            }

            fun strokeLine(
                x1: Float,
                y1: Float,
                x2: Float,
                y2: Float,
                alpha: Float = 0.85f,
                width: Float = 3f,
            ) {
                drawLine(
                    color = ink.copy(alpha = alpha),
                    start = pt(x1, y1),
                    end = pt(x2, y2),
                    strokeWidth = p(width),
                    cap = StrokeCap.Round,
                )
            }

            fun polyPath(
                points: List<Pair<Float, Float>>,
                closed: Boolean = false,
            ): Path =
                Path().apply {
                    points.firstOrNull()?.let { (fx, fy) -> moveTo(p(fx), p(fy)) }
                    points.drop(1).forEach { (px, py) -> lineTo(p(px), p(py)) }
                    if (closed) close()
                }

            fun domePath(
                cx: Float,
                cy: Float,
                r: Float,
            ): Path =
                Path().apply {
                    arcTo(
                        rect = Rect(p(cx - r), p(cy - r), p(cx + r), p(cy + r)),
                        startAngleDegrees = 180f,
                        sweepAngleDegrees = 180f,
                        forceMoveTo = true,
                    )
                    close()
                }

            fun arcPath(
                cx: Float,
                cy: Float,
                r: Float,
                startDeg: Float,
                endDeg: Float,
            ): Path =
                Path().apply {
                    arcTo(
                        rect = Rect(p(cx - r), p(cy - r), p(cx + r), p(cy + r)),
                        startAngleDegrees = startDeg,
                        sweepAngleDegrees = endDeg - startDeg,
                        forceMoveTo = true,
                    )
                }

            fun fillStrokeCircle(
                cx: Float,
                cy: Float,
                r: Float,
                fillAlpha: Float,
                strokeAlpha: Float = 0.85f,
            ) {
                if (fillAlpha > 0f) drawCircle(color = ink.copy(alpha = fillAlpha), radius = p(r), center = pt(cx, cy))
                if (strokeAlpha > 0f) {
                    drawCircle(color = ink.copy(alpha = strokeAlpha), radius = p(r), center = pt(cx, cy), style = stroke3)
                }
            }

            when (art) {
                EmptyArt.Timeline -> {
                    fillStrokeRRect(34f, 40f, 56f, 22f, 7f, fillAlpha = 0.05f, strokeAlpha = 0f)
                    fillStrokeRRect(28f, 52f, 64f, 34f, 9f, fillAlpha = 0.06f)
                    drawCircle(color = ink.copy(alpha = 0.25f), radius = p(6f), center = pt(42f, 66f))
                    strokeLine(54f, 63f, 80f, 63f, alpha = 0.70f)
                    strokeLine(54f, 72f, 70f, 72f, alpha = 0.40f)
                }

                EmptyArt.Inbox -> {
                    fillStrokeRRect(47f, 28f, 26f, 32f, 6f, fillAlpha = 0.10f)
                    fillStrokeRRect(28f, 52f, 64f, 38f, 9f, fillAlpha = 0.06f)
                    drawPath(
                        path = polyPath(listOf(30f to 56f, 60f to 76f, 90f to 56f)),
                        color = ink.copy(alpha = 0.85f),
                        style = stroke3,
                    )
                }

                EmptyArt.Archive -> {
                    fillStrokeRRect(28f, 42f, 64f, 16f, 5f, fillAlpha = 0.08f)
                    fillStrokeRRect(33f, 58f, 54f, 30f, 4f, fillAlpha = 0.05f)
                    strokeLine(52f, 68f, 68f, 68f, alpha = 0.70f)
                }

                EmptyArt.Sent -> {
                    fillStrokePath(
                        polyPath(listOf(86f to 40f, 36f to 60f, 56f to 66f, 62f to 84f), closed = true),
                        fillAlpha = 0.07f,
                    )
                    strokeLine(86f, 40f, 56f, 66f, alpha = 0.55f)
                    strokeLine(30f, 74f, 40f, 74f, alpha = 0.40f)
                    strokeLine(26f, 82f, 42f, 82f, alpha = 0.30f)
                }

                EmptyArt.Notifications -> {
                    val bell =
                        Path().apply {
                            moveTo(p(44f), p(78f))
                            lineTo(p(44f), p(58f))
                            arcTo(
                                rect = Rect(p(44f), p(42f), p(76f), p(74f)),
                                startAngleDegrees = 180f,
                                sweepAngleDegrees = 180f,
                                forceMoveTo = false,
                            )
                            lineTo(p(76f), p(78f))
                            close()
                        }
                    fillStrokePath(bell, fillAlpha = 0.06f)
                    drawPath(path = arcPath(60f, 84f, 6f, 180f, 360f), color = ink.copy(alpha = 0.85f), style = stroke3)
                }

                EmptyArt.Profile -> {
                    fillStrokeCircle(60f, 50f, 13f, fillAlpha = 0.08f)
                    fillStrokePath(domePath(60f, 86f, 22f), fillAlpha = 0.06f)
                }

                EmptyArt.Bookmarks -> {
                    fillStrokePath(
                        polyPath(listOf(40f to 34f, 80f to 34f, 80f to 86f, 60f to 73f, 40f to 86f), closed = true),
                        fillAlpha = 0.07f,
                    )
                }

                EmptyArt.Search -> {
                    fillStrokeCircle(54f, 52f, 18f, fillAlpha = 0.06f)
                    strokeLine(67f, 65f, 82f, 80f)
                }

                EmptyArt.Discover -> {
                    fillStrokeCircle(60f, 58f, 26f, fillAlpha = 0.05f)
                    val needle = polyPath(listOf(60f to 44f, 67f to 58f, 60f to 72f, 53f to 58f), closed = true)
                    drawPath(path = needle, color = brand.copy(alpha = 0.18f))
                    drawPath(path = needle, color = ink.copy(alpha = 0.85f), style = stroke3)
                    drawCircle(color = ink.copy(alpha = 0.50f), radius = p(2.5f), center = pt(60f, 58f))
                }

                EmptyArt.People -> {
                    fillStrokeCircle(78f, 50f, 9f, fillAlpha = 0.05f, strokeAlpha = 0.55f)
                    fillStrokePath(domePath(79f, 80f, 15f), fillAlpha = 0.04f, strokeAlpha = 0.55f)
                    fillStrokeCircle(48f, 50f, 11f, fillAlpha = 0.08f, strokeAlpha = 0.90f)
                    fillStrokePath(domePath(48f, 84f, 18f), fillAlpha = 0.06f, strokeAlpha = 0.90f)
                }

                EmptyArt.Offline -> {
                    drawPath(path = arcPath(60f, 80f, 32f, 222f, 318f), color = ink.copy(alpha = 0.85f), style = stroke3)
                    drawPath(path = arcPath(60f, 80f, 22f, 222f, 318f), color = ink.copy(alpha = 0.85f), style = stroke3)
                    drawPath(path = arcPath(60f, 80f, 12f, 222f, 318f), color = ink.copy(alpha = 0.85f), style = stroke3)
                    drawCircle(color = ink.copy(alpha = 0.85f), radius = p(3f), center = pt(60f, 80f))
                    strokeLine(40f, 40f, 84f, 84f, alpha = 1f, width = 4f)
                }
            }

            // Brand-colored 4-pointed sparkles
            when (art) {
                EmptyArt.Timeline -> {
                    drawSparkle(scale, 94f, 42f, 5f, brand.copy(alpha = 0.90f))
                    drawSparkle(scale, 28f, 92f, 3.5f, brand.copy(alpha = 0.60f))
                }
                EmptyArt.Inbox -> {
                    drawSparkle(scale, 94f, 46f, 5f, brand.copy(alpha = 0.90f))
                    drawSparkle(scale, 28f, 86f, 3.5f, brand.copy(alpha = 0.60f))
                }
                EmptyArt.Archive -> {
                    drawSparkle(scale, 90f, 44f, 4.5f, brand.copy(alpha = 0.85f))
                    drawSparkle(scale, 32f, 88f, 3f, brand.copy(alpha = 0.50f))
                }
                EmptyArt.Sent -> {
                    drawSparkle(scale, 90f, 62f, 4.5f, brand.copy(alpha = 0.85f))
                    drawSparkle(scale, 40f, 42f, 3f, brand.copy(alpha = 0.50f))
                }
                EmptyArt.Notifications -> {
                    drawSparkle(scale, 86f, 44f, 5f, brand.copy(alpha = 0.90f))
                    drawSparkle(scale, 34f, 50f, 3.5f, brand.copy(alpha = 0.55f))
                }
                EmptyArt.Profile -> {
                    drawSparkle(scale, 88f, 42f, 4.5f, brand.copy(alpha = 0.85f))
                    drawSparkle(scale, 32f, 56f, 3f, brand.copy(alpha = 0.50f))
                }
                EmptyArt.Bookmarks -> {
                    drawSparkle(scale, 88f, 44f, 4.5f, brand.copy(alpha = 0.85f))
                    drawSparkle(scale, 32f, 80f, 3f, brand.copy(alpha = 0.50f))
                }
                EmptyArt.Search -> {
                    drawSparkle(scale, 86f, 46f, 4.5f, brand.copy(alpha = 0.85f))
                    drawSparkle(scale, 34f, 82f, 3f, brand.copy(alpha = 0.50f))
                }
                EmptyArt.Discover -> {
                    drawSparkle(scale, 92f, 40f, 5f, brand.copy(alpha = 0.90f))
                    drawSparkle(scale, 30f, 84f, 3.5f, brand.copy(alpha = 0.55f))
                }
                EmptyArt.People -> {
                    drawSparkle(scale, 92f, 74f, 4f, brand.copy(alpha = 0.80f))
                    drawSparkle(scale, 30f, 44f, 3f, brand.copy(alpha = 0.50f))
                }
                EmptyArt.Offline -> {
                    drawSparkle(scale, 90f, 40f, 4.5f, brand.copy(alpha = 0.85f))
                }
            }
        }

        if (art == EmptyArt.Inbox) {
            Text(
                text = "?",
                color = brand.copy(alpha = 0.90f),
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * (17f / 120f)).sp,
                modifier = Modifier.offset(y = -(size * (16f / 120f))),
            )
        }
    }
}

private fun DrawScope.drawSparkle(
    scale: Float,
    x: Float,
    y: Float,
    s: Float,
    color: Color,
) {
    val cx = x * scale
    val cy = y * scale
    val r = s * scale
    val k = r * 0.28f
    val path =
        Path().apply {
            moveTo(cx, cy - r)
            cubicTo(cx + k, cy - k, cx + k, cy - k, cx + r, cy)
            cubicTo(cx + k, cy + k, cx + k, cy + k, cx, cy + r)
            cubicTo(cx - k, cy + k, cx - k, cy + k, cx - r, cy)
            cubicTo(cx - k, cy - k, cx - k, cy - k, cx, cy - r)
            close()
        }
    drawPath(path = path, color = color)
}
