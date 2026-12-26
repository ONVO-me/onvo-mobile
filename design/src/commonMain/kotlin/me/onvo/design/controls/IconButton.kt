package me.onvo.design.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.design.glass.GlassVariant
import me.onvo.design.glass.glass
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.theme.OnvoTheme

enum class IconButtonSurface {
    Plain,
    Fill,

    /** Floats over content. */
    Glass,

    /** Floats over art, video or a game. The icon is white. */
    GlassClear,

    /** Solid lemon, for the send button of a field. Gray while there is nothing to send. */
    Action,

    /** The one lemon button that floats over a page. */
    GlassAction,
}

/** How the buttons of a bar without a surface of its own look, unless they say something else. */
internal enum class BarButtons { None, Glass, Clear }

internal val LocalBarButtons = compositionLocalOf { BarButtons.None }

/** Everything in a bar floats over the page. */
private fun IconButtonSurface.within(bar: BarButtons): IconButtonSurface = when {
    bar == BarButtons.None -> this
    this == IconButtonSurface.Action -> IconButtonSurface.GlassAction
    this != IconButtonSurface.Plain && this != IconButtonSurface.Fill -> this
    bar == BarButtons.Clear -> IconButtonSurface.GlassClear
    else -> IconButtonSurface.Glass
}

/**
 * A round button with an icon. The touch target is at least 48 dp at any visual [size].
 *
 * @param label what TalkBack says.
 * @param isOn draws the solid icon and says that the button is selected.
 * @param tint color of the icon while it is on.
 */
@Composable
fun IconButton(
    icon: OnvoIcon,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    surface: IconButtonSurface = IconButtonSurface.Plain,
    isOn: Boolean = false,
    tint: Color? = null,
    badge: Int = 0,
    enabled: Boolean = true,
    size: Dp = 44.dp,
) {
    val colors = OnvoTheme.colors
    val bar = LocalBarButtons.current
    val wanted = surface.within(bar)
    val isLemon = wanted == IconButtonSurface.Action || wanted == IconButtonSurface.GlassAction
    // Faded lemon looks like a mistake, so a button that cannot be used yet is gray.
    val isResting = isLemon && !enabled
    val interactions = remember { MutableInteractionSource() }
    val isPressed by interactions.collectIsPressedAsState()
    // The circle grows with the text of the system, up to the point where a bar would overflow.
    val growth = LocalDensity.current.fontScale.coerceIn(1f, if (bar == BarButtons.None) 1.3f else 1.15f)
    val foreground =
        when {
            isResting -> colors.textTertiary
            isLemon -> colors.onAction
            wanted == IconButtonSurface.GlassClear -> if (isOn) tint ?: Color.White else Color.White
            else -> if (isOn) tint ?: colors.accent else colors.text
        }
    Box(
        modifier
            .size(size * growth)
            .alpha(if (enabled || isResting) 1f else DisabledAlpha)
            .pressable(
                onClick = onClick,
                enabled = enabled,
                scale = 0.9f,
                shape = CircleShape,
                interactionSource = interactions,
            ).semantics {
                contentDescription = label
                if (isOn) selected = true
                if (badge > 0) stateDescription = badge.toString()
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.matchParentSize().then(
                when (if (isResting) wanted.resting() else wanted) {
                    IconButtonSurface.Plain -> if (isPressed) Modifier.background(colors.fill, CircleShape) else Modifier
                    IconButtonSurface.Fill -> Modifier.background(if (isPressed) colors.fillPressed else colors.fill, CircleShape)
                    IconButtonSurface.Glass -> Modifier.glass(GlassVariant.Regular, CircleShape, isInteractive = true, hasShadow = enabled)
                    IconButtonSurface.GlassClear ->
                        Modifier.glass(
                            GlassVariant.Clear,
                            CircleShape,
                            isInteractive = true,
                            hasShadow = enabled,
                        )
                    IconButtonSurface.Action ->
                        Modifier.background(if (isPressed) colors.actionPressed else colors.action, CircleShape)
                    IconButtonSurface.GlassAction ->
                        Modifier.glass(
                            GlassVariant.Action,
                            CircleShape,
                            isInteractive = true,
                            hasShadow = enabled,
                        )
                },
            ),
        )
        val iconSize = size * growth * 0.52f
        Icon(
            icon = icon,
            label = null,
            isSolid = isOn || isLemon,
            size = iconSize,
            tint = foreground,
        )
        CornerBadge(badge, iconSize)
    }
}

/** One that floats stays on glass, or the page would show through its icon. */
private fun IconButtonSurface.resting() = if (this == IconButtonSurface.GlassAction) IconButtonSurface.Glass else IconButtonSurface.Fill

internal const val DisabledAlpha = 0.42f
