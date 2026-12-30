package me.onvo.design.glass

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Marks the content that the glass of this [GlassScene] shows blurred. Give the marked content its own
 * background, otherwise the glass takes the color of the page for empty places.
 */
fun Modifier.glassSource(): Modifier = this then GlassSourceElement

private data object GlassSourceElement : ModifierNodeElement<GlassSourceNode>() {
    override fun create() = GlassSourceNode()

    override fun update(node: GlassSourceNode) = Unit

    override fun InspectorInfo.inspectableProperties() {
        name = "glassSource"
    }
}

internal class GlassSourceNode :
    Modifier.Node(),
    DrawModifierNode,
    GlobalPositionAwareModifierNode,
    CompositionLocalConsumerModifierNode,
    TraversableNode {
    override val traverseKey: Any get() = GlassSourceKey

    var state: GlassState? = null
        private set
    var layer by mutableStateOf<GraphicsLayer?>(null)
        private set
    var coordinates: LayoutCoordinates? = null
        private set
    private var position = Offset.Unspecified
    private var trailingRedraw: Job? = null

    override fun onAttach() {
        state = currentValueOf(LocalGlassState)
        state?.sources?.add(this)
    }

    override fun onDetach() {
        trailingRedraw?.cancel()
        trailingRedraw = null
        state?.sources?.remove(this)
        state = null
        coordinates = null
        layer?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        layer = null
    }

    /** Returns the recorded offscreen layer to the graphics context while occluded or unused. */
    fun releaseLayer() {
        trailingRedraw?.cancel()
        trailingRedraw = null
        if (!isAttached) return
        layer?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        layer = null
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        this.coordinates = coordinates
        val position = coordinates.positionInRoot()
        if (position != this.position) {
            this.position = position
            trailingRedraw?.cancel()
            trailingRedraw = null
            state?.redrawGlass(force = true)
        }
    }

    override fun ContentDrawScope.draw() {
        val state = state
        if (state == null || state.glassCount == 0 || state.isOccluded || !canDrawEffects()) {
            if (layer != null) releaseLayer()
            drawContent()
            return
        }
        val layer = layer ?: requireGraphicsContext().createGraphicsLayer().also { layer = it }
        layer.record { this@draw.drawContent() }
        drawLayer(layer)
        if (layersAreCopies) {
            if (state.redrawGlass(force = false)) {
                trailingRedraw?.cancel()
                trailingRedraw = null
            } else {
                scheduleTrailingRedraw(state)
            }
        }
    }

    private fun scheduleTrailingRedraw(target: GlassState) {
        if (!isAttached) return
        trailingRedraw?.cancel()
        trailingRedraw =
            coroutineScope.launch {
                delay(SETTLE_REDRAW_DELAY_MS)
                if (isAttached && state === target && !target.isOccluded && target.glassCount > 0) {
                    target.redrawGlass(force = true)
                }
            }
    }

    companion object {
        private const val SETTLE_REDRAW_DELAY_MS = 42L
    }
}

internal object GlassSourceKey

/** True where a layer drawn in a second place keeps an old picture until it is drawn there again. */
internal expect val layersAreCopies: Boolean
