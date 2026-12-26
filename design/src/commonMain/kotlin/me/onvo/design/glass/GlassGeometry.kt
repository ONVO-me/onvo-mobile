package me.onvo.design.glass

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.shadow.ShadowContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** Everything about one glass that only changes with its size, so that drawing a frame allocates nothing big. */
internal class GlassGeometry(
    private val size: Size,
    private val direction: LayoutDirection,
    density: Density,
    shape: Shape,
    tone: GlassTone,
    blur: GlassBlur,
    private val quality: GlassQuality,
    hasShadow: Boolean,
    shadows: ShadowContext,
) {
    private val pixelDensity = density.density
    private val radii: FloatArray?
    val path = Path()

    /** The blur is cheaper on a smaller picture, and nobody can see the difference in it. */
    val shrink: Float = if (blur == GlassBlur.Clear) 1f else 2f
    val margin: Float
    val layerSize: IntSize
    val effect: RenderEffect?

    private val rim: Brush
    private val rimStroke: Stroke
    private val line: Color
    private val edge: Color = Color.Black.copy(alpha = if (tone.isLight) 0.10f else 0.22f)
    private val edgeStroke: Stroke

    /** A bar at the edge of the screen has nothing to throw a shadow on. */
    private val shadow: Painter?

    init {
        when (val outline = shape.createOutline(size, direction, density)) {
            is Outline.Rectangle -> {
                path.addRect(outline.rect)
                radii = null
            }

            is Outline.Rounded -> {
                path.addRoundRect(outline.roundRect)
                radii = outline.roundRect.radii()
            }

            is Outline.Generic -> {
                path.addPath(outline.path)
                radii = null
            }
        }
        with(density) {
            val frost = if (blur == GlassBlur.Clear) 0f else ((size.minDimension / 72.dp.toPx() - 1f)).coerceIn(0f, 1f)
            val radius = if (blur == GlassBlur.Clear) 3.dp.toPx() else lerp(9.dp, 18.dp, frost).toPx()
            // The edge of a full bar would take its colors from outside of the screen.
            margin = ceil(radius / shrink) * shrink
            layerSize =
                IntSize(
                    ceil((size.width + 2 * margin) / shrink).toInt().coerceAtLeast(1),
                    ceil((size.height + 2 * margin) / shrink).toInt().coerceAtLeast(1),
                )
            val corner = radii?.min() ?: 0f
            val band = min(corner, (if (blur == GlassBlur.Clear) 14.dp else 20.dp).toPx())
            val hasLens = quality == GlassQuality.Lens && band >= 4.dp.toPx()
            effect =
                if (quality == GlassQuality.Solid || size.isEmpty()) {
                    null
                } else {
                    createGlassEffect(
                        quality,
                        GlassEffectSpec(
                            width = size.width / shrink,
                            height = size.height / shrink,
                            margin = margin / shrink,
                            radii = FloatArray(4) { (radii?.get(it) ?: 0f) / shrink },
                            blur = radius / shrink,
                            band = max(band / shrink, 0.01f),
                            bend = if (hasLens) band * 2f / shrink else 0f,
                            dispersion = if (hasLens) 0.08f else 0f,
                            tone = tone.frosted(frost),
                        ),
                    )
                }
            val white = Color.White
            rim =
                Brush.linearGradient(
                    0f to white.copy(alpha = tone.rim),
                    0.35f to white.copy(alpha = tone.rim * 0.28f),
                    0.65f to white.copy(alpha = tone.rim * 0.16f),
                    1f to white.copy(alpha = tone.rim * 0.62f),
                    start = Offset(size.width * 0.5f - size.minDimension * 0.5f, 0f),
                    end = Offset(size.width * 0.5f + size.minDimension * 0.5f, size.height),
                )
            line = if (tone.isLight) Color.Black.copy(alpha = 0.08f) else white.copy(alpha = 0.10f)
            // Half of a stroke lies outside and is clipped away.
            rimStroke = Stroke(2 * 0.9.dp.toPx())
            edgeStroke = Stroke(2 * 0.5.dp.toPx())
            shadow =
                if (radii == null || !hasShadow || !supportsDropShadow) {
                    null
                } else {
                    shadows.createDropShadowPainter(
                        shape,
                        Shadow(radius = 18.dp, color = Color.Black.copy(alpha = tone.shadow), offset = DpOffset(0.dp, 6.dp)),
                    )
                }
        }
    }

    fun fits(
        size: Size,
        direction: LayoutDirection,
        density: Float,
        quality: GlassQuality,
    ): Boolean = size == this.size && direction == this.direction && density == pixelDensity && quality == this.quality

    fun DrawScope.drawRim() {
        if (radii == null) {
            // A bar along the edge of the screen only has an end.
            val width = 1.dp.toPx()
            drawRect(line, Offset(0f, size.height - width), Size(size.width, width))
        } else {
            drawPath(path, edge, style = edgeStroke)
            drawPath(path, rim, style = rimStroke)
        }
    }

    fun DrawScope.drawShadow() {
        val shadow = shadow ?: return
        // The glass is not quite opaque without a backdrop, so the shadow stays outside of it.
        clipPath(path, ClipOp.Difference) { with(shadow) { draw(size) } }
    }
}

private fun RoundRect.radii() =
    floatArrayOf(topLeftCornerRadius.x, topRightCornerRadius.x, bottomRightCornerRadius.x, bottomLeftCornerRadius.x)
