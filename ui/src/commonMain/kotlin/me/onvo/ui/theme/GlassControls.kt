package me.onvo.ui.theme

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.nativra.ui.button.AdaptiveButton
import io.github.nativra.ui.button.AdaptiveIconButton
import io.github.nativra.ui.button.LiquidGlassButtonColors

/**
 * Capsule button rendered in Liquid Glass with iOS spring press response.
 * - On iOS 26+: delegates to Nativra's [AdaptiveButton] with [LiquidGlassButtonColors] for
 *   native UIKit Liquid Glass.
 * - On iOS < 26, Android, and Desktop: renders the ONVO material glass fallback
 *   ([Modifier.onvoGlass]) with [Modifier.pressScale].
 */
@Composable
fun OnvoGlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: GlassVariant = GlassVariant.Regular,
    enabled: Boolean = true,
    paddingHorizontal: Dp = 18.dp,
    paddingVertical: Dp = 11.dp,
    content: @Composable RowScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val defaultContentColor =
        when (variant) {
            is GlassVariant.Tinted -> Color.White
            GlassVariant.Regular,
            GlassVariant.Clear -> OnvoColor.primary
        }

    if (usesNativeLiquidGlass()) {
        val glassColors = liquidGlassColorsFor(variant = variant, contentColor = defaultContentColor)
        AdaptiveButton(
            onClick = onClick,
            modifier = modifier.pressScale(interactionSource = interactionSource),
            enabled = enabled,
            shape = CircleShape,
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = glassColors.surfaceColor,
                    contentColor = glassColors.contentColor,
                    disabledContainerColor = glassColors.surfaceColor.copy(alpha = 0.45f),
                    disabledContentColor = glassColors.disabledContentColor,
                ),
            liquidGlassColors = glassColors,
            contentPadding = PaddingValues(horizontal = paddingHorizontal, vertical = paddingVertical),
            interactionSource = interactionSource,
        ) {
            ProvideTextStyle(OnvoFont.callout.copy(fontWeight = FontWeight.SemiBold)) {
                content()
            }
        }
        return
    }

    Row(
        modifier =
            modifier
                .alpha(if (enabled) 1f else 0.45f)
                .pressScale(interactionSource = interactionSource)
                .onvoGlass(variant = variant, shape = CircleShape)
                .clickable(
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                )
                .padding(horizontal = paddingHorizontal, vertical = paddingVertical),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides defaultContentColor) {
            ProvideTextStyle(OnvoFont.callout.copy(fontWeight = FontWeight.SemiBold)) {
                content()
            }
        }
    }
}

/**
 * Circular icon-only glass button (header chrome, floating actions).
 * - On iOS 26+: renders native Liquid Glass via Nativra's [AdaptiveIconButton].
 * - On iOS < 26, Android, and Desktop: renders [Modifier.onvoGlassCircle] + [Modifier.pressScale].
 */
@Composable
fun OnvoGlassIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    diameter: Dp = 38.dp,
    variant: GlassVariant = GlassVariant.Regular,
    tint: Color = Color.Unspecified,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val resolvedTint =
        when {
            tint != Color.Unspecified -> tint
            variant is GlassVariant.Tinted -> Color.White
            else -> OnvoColor.primary
        }

    if (usesNativeLiquidGlass()) {
        val glassColors = liquidGlassColorsFor(variant = variant, contentColor = resolvedTint)
        AdaptiveIconButton(
            onClick = onClick,
            modifier =
                modifier
                    .size(diameter)
                    .pressScale(interactionSource = interactionSource, pressedScale = 0.92f),
            enabled = enabled,
            colors =
                IconButtonDefaults.iconButtonColors(
                    containerColor = glassColors.surfaceColor,
                    contentColor = glassColors.contentColor,
                    disabledContainerColor = glassColors.surfaceColor.copy(alpha = 0.45f),
                    disabledContentColor = glassColors.disabledContentColor,
                ),
            liquidGlassColors = glassColors,
            interactionSource = interactionSource,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = resolvedTint,
                modifier = Modifier.size(diameter * 0.44f),
            )
        }
        return
    }

    Box(
        modifier =
            modifier
                .alpha(if (enabled) 1f else 0.45f)
                .pressScale(interactionSource = interactionSource, pressedScale = 0.92f)
                .onvoGlassCircle(variant = variant, diameter = diameter)
                .clickable(
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = resolvedTint,
            modifier = Modifier.size(diameter * 0.44f),
        )
    }
}

/**
 * Groups adjacent glass controls with consistent spacing (mirrors iOS `GlassContainer`).
 */
@Composable
fun GlassContainer(
    modifier: Modifier = Modifier,
    spacing: Dp = OnvoSpacing.md,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun liquidGlassColorsFor(
    variant: GlassVariant,
    contentColor: Color,
): LiquidGlassButtonColors {
    val isDark = LocalOnvoIsDark.current
    val surfaceColor =
        when (variant) {
            GlassVariant.Clear -> Color.Transparent
            GlassVariant.Regular ->
                if (isDark) Color(0xFF1C1C1E).copy(alpha = 0.35f) else Color.White.copy(alpha = 0.45f)
            is GlassVariant.Tinted -> variant.color.copy(alpha = if (isDark) 0.30f else 0.22f)
        }
    return LiquidGlassButtonColors(
        tintColor = variant.tintColor ?: Color.Transparent,
        surfaceColor = surfaceColor,
        contentColor = contentColor,
        disabledContentColor = contentColor.copy(alpha = 0.45f),
    )
}
