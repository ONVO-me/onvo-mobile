package me.onvo.design.controls

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import me.onvo.design.haptics.Haptic
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.motion.PRESSED_SCALE
import me.onvo.design.motion.PressScaleElement
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme

/**
 * Makes one button out of a card, a cover or a row. It shrinks a little under the finger instead of
 * showing a ripple, and gets a ring when the keyboard is on it.
 *
 * Things smaller than 48 dp still take touches in 48 dp around their center.
 *
 * Put it before the clip and the background, so that they shrink too.
 *
 * @param label what TalkBack says a double tap does, for example "Open game".
 * @param haptic the touch feedback of a tap, for toggles and sends. A plain button needs none.
 */
@Composable
fun Modifier.pressable(
    onClick: () -> Unit,
    label: String? = null,
    role: Role? = Role.Button,
    enabled: Boolean = true,
    scale: Float = PRESSED_SCALE,
    shape: Shape = OnvoShape.lg,
    onLongClick: (() -> Unit)? = null,
    longClickLabel: String? = null,
    interactionSource: MutableInteractionSource? = null,
    haptic: Haptic? = null,
): Modifier {
    val haptics = rememberHaptics()
    val interactions = interactionSource ?: remember { MutableInteractionSource() }
    return pressScale(interactions, scale)
        .focusRing(interactions, shape)
        .combinedClickable(
            interactionSource = interactions,
            indication = null,
            enabled = enabled,
            role = role,
            onClickLabel = label,
            onLongClick = onLongClick,
            onLongClickLabel = longClickLabel,
        ) {
            haptic?.let(haptics::play)
            onClick()
        }
}

/** Shrinks with the press of another modifier that reports to [interactions]. */
fun Modifier.pressScale(
    interactions: InteractionSource,
    scale: Float = PRESSED_SCALE,
): Modifier = this then PressScaleElement(interactions, scale)

/** The mark of keyboard and switch focus, drawn outside of the shape. */
@Composable
fun Modifier.focusRing(
    interactions: InteractionSource,
    shape: Shape,
): Modifier {
    val isFocused by interactions.collectIsFocusedAsState()
    if (!isFocused) return this
    val color = OnvoTheme.colors.ring
    return drawWithContent {
        drawContent()
        val gap = 2.dp.toPx()
        val outline = shape.createOutline(Size(size.width + 2 * gap, size.height + 2 * gap), layoutDirection, this)
        translate(-gap, -gap) { drawOutline(outline, color, style = Stroke(2.dp.toPx())) }
    }
}
