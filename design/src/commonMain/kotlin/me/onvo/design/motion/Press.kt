package me.onvo.design.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoMotion

/** How far a button shrinks under the finger. */
const val PRESSED_SCALE = 0.97f

/**
 * The pressed state of a plain `clickable`: what stands behind it in the chain shrinks a little.
 * It is the default of the theme, so nothing in the app ripples. `Modifier.pressable` is the
 * better choice for anything with a background, which then shrinks as well.
 */
@Immutable
data class PressIndication(
    val scale: Float = PRESSED_SCALE,
) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = PressIndicationNode(interactionSource, scale)
}

private class PressIndicationNode(
    private val source: InteractionSource,
    private val scale: Float,
) : Modifier.Node(),
    DrawModifierNode,
    CompositionLocalConsumerModifierNode {
    private val pressed = Animatable(0f)

    override fun onAttach() {
        coroutineScope.launch { source.drivePress(pressed) }
    }

    override fun ContentDrawScope.draw() {
        val amount = pressed.value
        when {
            amount == 0f -> drawContent()
            currentValueOf(LocalReduceMotion) ->
                drawIntoCanvas { canvas ->
                    canvas.saveLayer(Rect(Offset.Zero, size), Paint().apply { alpha = 1f - REDUCED_FADE * amount })
                    drawContent()
                    canvas.restore()
                }
            else -> scale(1f - (1f - this@PressIndicationNode.scale) * amount) { this@draw.drawContent() }
        }
    }
}

/** The same for a modifier chain that reports its presses to [source]. It moves a layer and draws nothing again. */
internal data class PressScaleElement(
    private val source: InteractionSource,
    private val scale: Float,
) : ModifierNodeElement<PressScaleNode>() {
    override fun create() = PressScaleNode(source, scale)

    override fun update(node: PressScaleNode) = node.update(source, scale)

    override fun InspectorInfo.inspectableProperties() {
        name = "pressScale"
        properties["scale"] = scale
    }
}

internal class PressScaleNode(
    private var source: InteractionSource,
    private var scale: Float,
) : Modifier.Node(),
    LayoutModifierNode,
    CompositionLocalConsumerModifierNode {
    private val pressed = Animatable(0f)
    private var watching: Job? = null

    override fun onAttach() = watch()

    fun update(
        source: InteractionSource,
        scale: Float,
    ) {
        this.scale = scale
        if (source !== this.source) {
            this.source = source
            watch()
        }
    }

    private fun watch() {
        watching?.cancel()
        watching =
            coroutineScope.launch {
                pressed.snapTo(0f)
                source.drivePress(pressed)
            }
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        val isReduced = currentValueOf(LocalReduceMotion)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) {
                val amount = pressed.value
                if (isReduced) {
                    alpha = 1f - REDUCED_FADE * amount
                } else {
                    scaleX = 1f - (1f - scale) * amount
                    scaleY = scaleX
                }
            }
        }
    }
}

private const val REDUCED_FADE = 0.3f

/** Moves [progress] to 1 while something is pressed. A quick tap still shows the whole movement. */
private suspend fun InteractionSource.drivePress(progress: Animatable<Float, AnimationVector1D>) = coroutineScope {
    val presses = mutableSetOf<PressInteraction.Press>()
    var down: Job? = null
    interactions.collect { interaction ->
        when (interaction) {
            is PressInteraction.Press -> {
                presses += interaction
                down = launch { progress.animateTo(1f, tween(80)) }
            }
            is PressInteraction.Release -> presses -= interaction.press
            is PressInteraction.Cancel -> presses -= interaction.press
            else -> return@collect
        }
        if (presses.isEmpty()) {
            val before = down
            launch {
                before?.join()
                // Another finger or tap may have come in the meantime.
                if (presses.isEmpty()) progress.animateTo(0f, OnvoMotion.control())
            }
        }
    }
}
