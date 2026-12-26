package me.onvo.design.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import me.onvo.design.theme.LocalOnvoColors

/**
 * Makes a row of a list tappable. The full width lights up under the finger, because a row that
 * shrinks would pull away from its neighbours. Everything smaller than a row uses `pressable`.
 */
fun Modifier.pressableRow(
    enabled: Boolean = true,
    actionLabel: String? = null,
    role: Role? = Role.Button,
    interactionSource: MutableInteractionSource? = null,
    longClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = combinedClickable(
    interactionSource = interactionSource,
    indication = RowIndication,
    enabled = enabled,
    onClickLabel = actionLabel,
    role = role,
    onLongClickLabel = longClickLabel,
    onLongClick = onLongClick,
    onClick = onClick,
)

internal object RowIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = RowPressNode(interactionSource)

    override fun equals(other: Any?) = other === this

    override fun hashCode() = 7
}

private class RowPressNode(
    private val source: InteractionSource,
) : Modifier.Node(),
    DrawModifierNode,
    CompositionLocalConsumerModifierNode {
    private val pressed = Animatable(0f)
    private var isFocused = false

    override fun onAttach() {
        coroutineScope.launch {
            var down: Job? = null
            source.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> down = launch { pressed.animateTo(1f, tween(60)) }
                    is PressInteraction.Release, is PressInteraction.Cancel -> {
                        val before = down
                        launch {
                            // A quick tap still lights the row up.
                            before?.join()
                            pressed.animateTo(0f, tween(180))
                        }
                    }
                    is FocusInteraction.Focus -> focus(true)
                    is FocusInteraction.Unfocus -> focus(false)
                }
            }
        }
    }

    private fun focus(isOn: Boolean) {
        isFocused = isOn
        invalidateDraw()
    }

    override fun ContentDrawScope.draw() {
        val colors = currentValueOf(LocalOnvoColors)
        if (pressed.value > 0f) drawRect(colors.fill, alpha = pressed.value)
        drawContent()
        // Only keyboards, remotes and switches move the focus here, so touch never shows it.
        if (isFocused) {
            val line = 2.dp.toPx()
            drawRoundRect(
                color = colors.ring,
                topLeft = Offset(line, line),
                size = Size(size.width - line * 2, size.height - line * 2),
                cornerRadius = CornerRadius(12.dp.toPx()),
                style = Stroke(line),
            )
        }
    }
}

/** What TalkBack calls a button that has no text of its own. */
internal fun Modifier.named(name: String): Modifier = semantics { contentDescription = name }
