package me.onvo.design.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.design.glass.GlassVariant
import me.onvo.design.glass.glass
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalIsOnGlow
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme

enum class ButtonKind {
    /** Lemon with ink. The one thing this screen is for. */
    Primary,

    /** A soft neutral fill. */
    Secondary,

    /** Translucent button that reads cleanly over adaptive look/theme glow backdrops. */
    OnGlow,

    /** Text only, for quiet choices next to another button. */
    Plain,
    Destructive,

    /** The strongest neutral: ink on light, white on dark. */
    Inverse,

    /** For buttons that float over content. */
    Glass,
    GlassAction,
}

enum class ButtonSize(
    internal val height: Dp,
    internal val inset: Dp,
    internal val icon: Dp,
) {
    Small(34.dp, 14.dp, 16.dp),
    Regular(44.dp, 18.dp, 19.dp),
    Large(52.dp, 24.dp, 21.dp),
}

/**
 * The button of the app. A screen has at most one [ButtonKind.Primary]; everything else is quieter.
 * While [isLoading] it keeps its width, shows a spinner and ignores taps.
 */
@Composable
fun OnvoButton(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: OnvoIcon? = null,
    kind: ButtonKind = ButtonKind.Primary,
    size: ButtonSize = ButtonSize.Regular,
    fullWidth: Boolean = false,
    isLoading: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = OnvoTheme.colors
    val isOnGlow = LocalIsOnGlow.current
    val interactions = remember { MutableInteractionSource() }
    val isPressed by interactions.collectIsPressedAsState()
    val fontScale = LocalDensity.current.fontScale
    val loading = tr("common.loading")
    // Faded lemon leaves its label unreadable, so a lemon button that cannot be used yet is gray.
    val isResting = !enabled && !isLoading && (kind == ButtonKind.Primary || kind == ButtonKind.GlassAction)
    val shown =
        when {
            !isResting -> kind
            // One that floats stays on glass, or the page would show through its label.
            kind == ButtonKind.GlassAction -> ButtonKind.Glass
            else -> ButtonKind.Secondary
        }
    val foreground =
        when (shown) {
            ButtonKind.Primary, ButtonKind.GlassAction -> colors.onAction
            ButtonKind.Secondary, ButtonKind.OnGlow, ButtonKind.Plain, ButtonKind.Glass -> if (isResting) colors.textSecondary else colors.text
            ButtonKind.Destructive -> colors.danger
            ButtonKind.Inverse -> colors.canvas
        }
    val surface =
        when (shown) {
            ButtonKind.Primary -> Modifier.background(if (isPressed) colors.actionPressed else colors.action, OnvoShape.pill)
            ButtonKind.Secondary -> Modifier.background(if (isPressed) colors.fillPressed else colors.fill, OnvoShape.pill)
            ButtonKind.OnGlow -> {
                val base = if (isOnGlow) colors.glowFill else colors.plainFill
                Modifier.background(base.copy(alpha = base.alpha * if (isPressed) 0.7f else 1f), OnvoShape.pill)
            }
            ButtonKind.Plain -> Modifier.alpha(if (isPressed) 0.6f else 1f)
            ButtonKind.Destructive -> Modifier.background(colors.dangerSoft, OnvoShape.pill)
            ButtonKind.Inverse -> Modifier.background(colors.text.copy(alpha = if (isPressed) 0.86f else 1f), OnvoShape.pill)
            ButtonKind.Glass -> Modifier.glass(GlassVariant.Regular, OnvoShape.pill, isInteractive = true, hasShadow = enabled)
            ButtonKind.GlassAction -> Modifier.glass(GlassVariant.Action, OnvoShape.pill, isInteractive = true, hasShadow = enabled)
        }
    Box(
        modifier
            .then(if (fullWidth) Modifier.fillMaxWidth() else Modifier)
            .alpha(if (enabled || isLoading || isResting) 1f else DisabledAlpha)
            .pressable(
                onClick = onClick,
                enabled = enabled && !isLoading,
                shape = OnvoShape.pill,
                interactionSource = interactions,
            ).semantics { if (isLoading) stateDescription = loading }
            .then(surface)
            // Room for large text without letting it take over the screen.
            .heightIn(min = size.height * fontScale.coerceIn(1f, 1.5f))
            .padding(horizontal = if (kind == ButtonKind.Plain) 10.dp else size.inset, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.alpha(if (isLoading) 0f else 1f),
            horizontalArrangement = Arrangement.spacedBy(if (size == ButtonSize.Small) 6.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, null, isSolid = true, size = size.icon * fontScale.coerceIn(1f, 1.5f), tint = foreground)
            }
            Text(
                text = title,
                style = size.style(),
                color = foreground,
                maxLines = if (fontScale > 1.3f) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
        if (isLoading) Spinner(size = size.icon, color = foreground)
    }
}

@Composable
private fun ButtonSize.style(): TextStyle = when (this) {
    ButtonSize.Small -> OnvoTheme.type.meta.copy(fontWeight = OnvoTheme.type.label.fontWeight)
    ButtonSize.Regular -> OnvoTheme.type.label
    ButtonSize.Large -> OnvoTheme.type.headline
}
