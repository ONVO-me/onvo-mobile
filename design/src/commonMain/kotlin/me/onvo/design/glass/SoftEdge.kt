package me.onvo.design.glass

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.node.traverseAncestors
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import me.onvo.design.theme.OnvoTheme

/** The side of the screen where a [softEdge] is strongest. */
enum class ScreenEdge { Top, Bottom }

/**
 * Lets the page of the [GlassScene] dissolve towards an edge of the screen, behind floating buttons and a
 * title without a surface. The content gets blurred and sinks into the page color, both fade out together,
 * so there is no line where the bar ends.
 *
 * Put it on an empty box behind the controls. It reads [amount] while drawing, so it can follow a scroll.
 *
 * @param strength how much of the content the page color covers right at the edge.
 * @param amount 0 while nothing is under the bar, then 1.
 */
@Composable
fun Modifier.softEdge(
    edge: ScreenEdge,
    color: Color = OnvoTheme.colors.canvas,
    strength: Float = 0.94f,
    amount: () -> Float = { 1f },
): Modifier = this then SoftEdgeElement(edge, color, strength, LocalGlassQuality.current ?: systemGlassQuality(), amount)

private data class SoftEdgeElement(
    val edge: ScreenEdge,
    val color: Color,
    val strength: Float,
    val quality: GlassQuality,
    val amount: () -> Float,
) : ModifierNodeElement<SoftEdgeNode>() {
    override fun create() = SoftEdgeNode(edge, color, strength, quality, amount)

    override fun update(node: SoftEdgeNode) = node.update(edge, color, strength, quality, amount)

    override fun InspectorInfo.inspectableProperties() {
        name = "softEdge"
        properties["edge"] = edge
    }
}

private class SoftEdgeNode(
    private var edge: ScreenEdge,
    private var color: Color,
    private var strength: Float,
    private var quality: GlassQuality,
    private var amount: () -> Float,
) : Modifier.Node(),
    DrawModifierNode,
    GlobalPositionAwareModifierNode,
    CompositionLocalConsumerModifierNode,
    GlassViewer {
    private var scene: GlassState? = null
    private var state: GlassState? = null
    private val backdrop = Backdrop()
    private var masked: GraphicsLayer? = null
    private var brushes: Brushes? = null

    fun update(
        edge: ScreenEdge,
        color: Color,
        strength: Float,
        quality: GlassQuality,
        amount: () -> Float,
    ) {
        this.edge = edge
        this.color = color
        this.strength = strength
        this.quality = quality
        this.amount = amount
        brushes = null
        if (isAttached) follow()
        invalidateDraw()
    }

    override fun onAttach() {
        val found = currentValueOf(LocalGlassState)
        // A scene cannot be drawn into a part of itself.
        var isInsideSource = false
        traverseAncestors(GlassSourceKey) {
            isInsideSource = (it as GlassSourceNode).state === found
            !isInsideSource
        }
        scene = found.takeUnless { isInsideSource }
        follow()
    }

    private fun follow() {
        val wanted = scene.takeIf { quality != GlassQuality.Solid }
        if (wanted === state) return
        state?.remove(this)
        state = wanted
        wanted?.add(this)
    }

    override fun onDetach() {
        state?.remove(this)
        state = null
        scene = null
        brushes = null
        val context = requireGraphicsContext()
        backdrop.release(context)
        masked?.let { context.releaseGraphicsLayer(it) }
        masked = null
    }

    override fun redraw() {
        if (isAttached) invalidateDraw()
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        backdrop.coordinates = coordinates
        if (state?.sources?.let(backdrop::hasMoved) == true) invalidateDraw()
    }

    override fun ContentDrawScope.draw() {
        val shown = amount().coerceIn(0f, 1f)
        if (shown > 0f && !size.isEmpty()) {
            val brushes = brushes?.takeIf { it.size == size } ?: Brushes(size).also { brushes = it }
            if (quality != GlassQuality.Solid && canDrawEffects()) drawBlur(brushes, shown)
            drawRect(brushes.shade, alpha = shown)
        }
        drawContent()
    }

    private fun DrawScope.drawBlur(
        brushes: Brushes,
        shown: Float,
    ) {
        val sources = state?.sources ?: return
        val context = requireGraphicsContext()
        val radius = 16.dp.toPx() / SHRINK
        val effect = brushes.effect ?: BlurEffect(radius, radius, TileMode.Clamp).also { brushes.effect = it }
        val margin = ceil(radius) * SHRINK
        val small =
            IntSize(ceil((size.width + 2 * margin) / SHRINK).toInt(), ceil((size.height + 2 * margin) / SHRINK).toInt())
        val blurred = backdrop.record(this, context, sources, color, small, margin, SHRINK, effect) ?: return
        val masked =
            masked ?: context.createGraphicsLayer().also {
                it.compositingStrategy = CompositingStrategy.Offscreen
                masked = it
            }
        masked.record {
            withTransform({
                translate(-margin, -margin)
                scale(SHRINK, SHRINK, Offset.Zero)
            }) { drawLayer(blurred) }
            drawRect(brushes.mask, blendMode = BlendMode.DstIn)
        }
        masked.alpha = shown
        drawLayer(masked)
    }

    private inner class Brushes(
        val size: Size,
    ) {
        /** The blur stays whole behind the controls and is gone before the color is. */
        val mask = brush { place -> Color.Black.copy(alpha = smooth(place / 0.55f)) }
        val shade = brush { place -> color.copy(alpha = strength * smooth(place / 0.85f)) }
        var effect: RenderEffect? = null

        /** [tone] of a place from 0 at the inner end to 1 at the edge of the screen. */
        private fun brush(tone: (Float) -> Color): Brush {
            val stops =
                Array(STOPS + 1) { index ->
                    val at = index / STOPS.toFloat()
                    at to tone(if (edge == ScreenEdge.Top) 1f - at else at)
                }
            return Brush.verticalGradient(*stops, startY = 0f, endY = size.height)
        }
    }

    private companion object {
        const val SHRINK = 3f
        const val STOPS = 10

        /** Straight gradients show where they begin. */
        fun smooth(value: Float): Float = value.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
    }
}
