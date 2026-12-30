package me.onvo.design.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.node.traverseAncestors
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import me.onvo.design.theme.OnvoMotion

internal class GlassNode(
    private var tone: GlassTone,
    private var blur: GlassBlur,
    private var shape: Shape,
    private var page: Color,
    isInteractive: Boolean,
    private var quality: GlassQuality,
    private var hasShadow: Boolean,
) : DelegatingNode(),
    DrawModifierNode,
    GlobalPositionAwareModifierNode,
    CompositionLocalConsumerModifierNode,
    TraversableNode,
    GlassViewer {
    override val traverseKey: Any get() = GlassNodeKey

    private var scene: GlassState? = null

    /** The scene while this glass needs its picture. Solid glass must not make a page record itself. */
    private var state: GlassState? = null

    /** The scene cannot be drawn into a part of itself, and glass does not go on glass. */
    private var isInsideSource = false
    private var isOnGlass = false

    private val backdrop = Backdrop()
    private var geometry: GlassGeometry? = null

    private var touch by mutableStateOf(Offset.Zero)
    private val press = Animatable(0f)
    private val presses = SuspendingPointerInputModifierNode { trackPresses() }

    init {
        if (isInteractive) delegate(presses)
    }

    private var isInteractive = isInteractive

    fun update(
        tone: GlassTone,
        blur: GlassBlur,
        shape: Shape,
        page: Color,
        isInteractive: Boolean,
        quality: GlassQuality,
        hasShadow: Boolean,
    ) {
        val visualsChanged =
            this.tone != tone ||
                this.blur != blur ||
                this.shape != shape ||
                this.page != page ||
                this.quality != quality ||
                this.hasShadow != hasShadow
        this.tone = tone
        this.blur = blur
        this.shape = shape
        this.page = page
        this.quality = quality
        this.hasShadow = hasShadow
        if (isInteractive != this.isInteractive) {
            this.isInteractive = isInteractive
            if (isInteractive) delegate(presses) else undelegate(presses)
        }
        if (visualsChanged) {
            geometry = null
            if (isAttached) follow()
            invalidateDraw()
        }
    }

    override fun onAttach() {
        val found = currentValueOf(LocalGlassState)
        isInsideSource = false
        isOnGlass = false
        traverseAncestors(GlassSourceKey) {
            isInsideSource = isInsideSource || (it as GlassSourceNode).state === found
            !isInsideSource
        }
        traverseAncestors(GlassNodeKey) {
            isOnGlass = true
            false
        }
        scene = found.takeUnless { isInsideSource || isOnGlass }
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
        backdrop.release(requireGraphicsContext())
    }

    override fun redraw() {
        if (isAttached) invalidateDraw()
    }

    override fun releaseLayer() {
        if (isAttached) backdrop.releaseLayer(requireGraphicsContext())
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        backdrop.coordinates = coordinates
        if (state?.sources?.let(backdrop::hasMoved) == true) invalidateDraw()
    }

    override fun ContentDrawScope.draw() {
        if (size.isEmpty()) {
            drawContent()
            return
        }
        val shown = if (canDrawEffects()) quality else GlassQuality.Solid
        val geometry =
            geometry?.takeIf { it.fits(size, layoutDirection, density, shown) }
                ?: GlassGeometry(
                    size,
                    layoutDirection,
                    this,
                    shape,
                    tone,
                    blur,
                    shown,
                    hasShadow,
                    requireGraphicsContext().shadowContext,
                ).also {
                    geometry =
                        it
                }
        if (!isOnGlass) with(geometry) { drawShadow() }
        clipPath(geometry.path) {
            val hasBackdrop = shown != GlassQuality.Solid && drawBackdrop(geometry)
            if (!hasBackdrop) drawPath(geometry.path, if (isOnGlass) tone.solid.copy(alpha = ON_GLASS_ALPHA) else tone.solid)
            with(geometry) { drawRim() }
            this@draw.drawContent()
            if (press.value > 0f) drawGlow()
        }
    }

    /** Draws the scene behind the glass, or returns false when there is none yet. */
    private fun DrawScope.drawBackdrop(geometry: GlassGeometry): Boolean {
        val currentState = state ?: return false
        if (currentState.isOccluded) return false
        val sources = currentState.sources
        if (sources.isEmpty()) return false
        val effect = geometry.effect ?: return false
        val layer =
            backdrop.record(
                this,
                requireGraphicsContext(),
                sources,
                page,
                geometry.layerSize,
                geometry.margin,
                geometry.shrink,
                effect,
            ) ?: return false
        withTransform({
            translate(-geometry.margin, -geometry.margin)
            scale(geometry.shrink, geometry.shrink, Offset.Zero)
        }) { drawLayer(layer) }
        return true
    }

    private fun DrawScope.drawGlow() {
        val strength = press.value * if (tone.isLight) 0.5f else 0.22f
        val radius = size.maxDimension.coerceIn(40.dp.toPx(), 120.dp.toPx())
        drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = strength), Color.White.copy(alpha = 0f)), touch, radius))
    }

    private suspend fun PointerInputScope.trackPresses() {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            touch = down.position
            coroutineScope.launch { press.animateTo(1f, OnvoMotion.control()) }
            do {
                val event = awaitPointerEvent(PointerEventPass.Final)
                event.changes.firstOrNull { it.id == down.id }?.let { touch = it.position }
            } while (event.changes.any { it.pressed })
            coroutineScope.launch { press.animateTo(0f, OnvoMotion.layout()) }
        }
    }

    private companion object {
        const val ON_GLASS_ALPHA = 0.35f
    }
}

private object GlassNodeKey
