package me.onvo.design.glass

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.IntSize

/**
 * The part of a scene that lies behind one glass, drawn once more with an effect. Android follows the
 * content of the scene by itself, so a new recording is only needed when the way to it has changed.
 */
internal class Backdrop {
    var coordinates: LayoutCoordinates? = null
    private val transform = Matrix()
    private val lastTransform = Matrix()
    private var layer: GraphicsLayer? = null

    /** The glass or the scene stands in another place than in the last recording. */
    fun hasMoved(sources: List<GlassSourceNode>): Boolean {
        val source = sources.firstOrNull()?.coordinates ?: return false
        return locate(source) && !transform.values.contentEquals(lastTransform.values)
    }

    /** Sets [transform] to the way from the source to this glass, under any scroll, scale or rotation. */
    private fun locate(source: LayoutCoordinates): Boolean {
        val own = coordinates ?: return false
        if (!own.isAttached || !source.isAttached) return false
        transform.reset()
        own.transformFrom(source, transform)
        return true
    }

    /**
     * Records [sources] into a layer that is [margin] larger than the glass on every side and [shrink]
     * times smaller than on the screen. Returns null as long as there is nothing to show.
     */
    fun record(
        scope: DrawScope,
        context: GraphicsContext,
        sources: List<GlassSourceNode>,
        page: Color,
        size: IntSize,
        margin: Float,
        shrink: Float,
        effect: RenderEffect,
    ): GraphicsLayer? {
        if (sources.none { it.layer != null }) return null
        val backdrop = layer ?: context.createGraphicsLayer().also { layer = it }
        backdrop.renderEffect = effect
        var isDrawn = false
        with(scope) {
            backdrop.record(size = size) {
                drawRect(page)
                for (index in sources.indices) {
                    val source = sources[index]
                    val content = source.layer ?: continue
                    if (content.isReleased || !locate(source.coordinates ?: continue)) continue
                    if (index == 0) transform.values.copyInto(lastTransform.values)
                    withTransform({
                        scale(1f / shrink, 1f / shrink, Offset.Zero)
                        translate(margin, margin)
                        transform(transform)
                    }) { drawLayer(content) }
                    isDrawn = true
                }
            }
        }
        return backdrop.takeIf { isDrawn }
    }

    /** Releases only the GPU offscreen layer while preserving layout coordinates for instant rebuild. */
    fun releaseLayer(context: GraphicsContext) {
        layer?.let { context.releaseGraphicsLayer(it) }
        layer = null
    }

    fun release(context: GraphicsContext) {
        coordinates = null
        releaseLayer(context)
    }
}
