package me.onvo.ui.theme

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Liquid Glass intensity variant — exact mirror of iOS `GlassVariant`.
 */
@Immutable
sealed interface GlassVariant {
    /** Frosted glass, default for chrome and controls. */
    data object Regular : GlassVariant

    /** More transparent glass for media / story overlays. */
    data object Clear : GlassVariant

    /** Brand- or accent-tinted glass for prominent actions. */
    data class Tinted(
        val color: Color,
    ) : GlassVariant

    val tintColor: Color?
        get() = (this as? Tinted)?.color
}

/**
 * Applies the ONVO Liquid Glass material surface clipped to [shape].
 *
 * Ports iOS `MaterialGlass` from `GlassKit.swift`:
 * - ultraThin translucent fill + optional tint (`0.22` light / `0.30` dark)
 * - top-leading specular sheen (`0.55` light / `0.18` dark, scaled `0.4` for [GlassVariant.Clear])
 * - `0.75.dp` gradient hairline rim (`0.70` light / `0.35` dark -> `0.05`)
 * - soft ambient shadow (elevation `14.dp`, alpha `0.12` light / `0.45` dark)
 *
 * For interactive buttons that use native iOS 26 Liquid Glass through Nativra,
 * prefer [OnvoGlassButton] and [OnvoGlassIconButton].
 */
fun Modifier.onvoGlass(
    variant: GlassVariant = GlassVariant.Regular,
    shape: Shape = CircleShape,
): Modifier =
    composed {
        val isDark = LocalOnvoIsDark.current
        val baseColor =
            when (variant) {
                GlassVariant.Clear ->
                    if (isDark) Color(0xFF1C1C1E).copy(alpha = 0.36f) else Color(0xFFFFFFFF).copy(alpha = 0.44f)
                GlassVariant.Regular,
                is GlassVariant.Tinted ->
                    if (isDark) Color(0xFF1C1C1E).copy(alpha = 0.72f) else Color(0xFFF5F5F7).copy(alpha = 0.80f)
            }

        val tintOverlay =
            variant.tintColor?.copy(alpha = if (isDark) 0.30f else 0.22f)

        val sheenAlpha =
            (if (isDark) 0.18f else 0.55f) * (if (variant == GlassVariant.Clear) 0.4f else 1f)
        val sheenBrush =
            Brush.linearGradient(
                colors = listOf(Color.White.copy(alpha = sheenAlpha), Color.Transparent),
                start = Offset.Zero,
                end = Offset(220f, 220f),
            )

        val rimBrush =
            Brush.linearGradient(
                colors =
                    listOf(
                        Color.White.copy(alpha = if (isDark) 0.35f else 0.70f),
                        Color.White.copy(alpha = 0.05f),
                    ),
                start = Offset.Zero,
                end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
            )

        val shadowColor = Color.Black.copy(alpha = if (isDark) 0.45f else 0.12f)

        var mod =
            this
                .shadow(
                    elevation = 10.dp,
                    shape = shape,
                    ambientColor = shadowColor,
                    spotColor = shadowColor,
                )
                .clip(shape)
                .background(baseColor, shape)
        if (tintOverlay != null) {
            mod = mod.background(tintOverlay, shape)
        }
        mod
            .background(sheenBrush, shape)
            .border(width = 0.75.dp, brush = rimBrush, shape = shape)
    }

/** Circular glass chrome convenience (`GlassKit.swift` `glassCircle`). */
fun Modifier.onvoGlassCircle(
    variant: GlassVariant = GlassVariant.Regular,
    diameter: Dp = 38.dp,
): Modifier = size(diameter).onvoGlass(variant = variant, shape = CircleShape)

/**
 * Spring press-scale + slight fade matching iOS `GlassButtonStyle` / `PressableButtonStyle`
 * (`.spring(response: 0.3, dampingFraction: 0.7)`).
 */
fun Modifier.pressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.96f,
    pressedAlpha: Float = 0.85f,
): Modifier =
    composed {
        val isPressed by interactionSource.collectIsPressedAsState()
        val scale by animateFloatAsState(
            targetValue = if (isPressed) pressedScale else 1f,
            animationSpec = spring(dampingRatio = 0.7f, stiffness = 438f),
            label = "onvoPressScale",
        )
        val alpha by animateFloatAsState(
            targetValue = if (isPressed) pressedAlpha else 1f,
            animationSpec = spring(dampingRatio = 0.7f, stiffness = 438f),
            label = "onvoPressAlpha",
        )
        graphicsLayer {
            scaleX = scale
            scaleY = scale
            this.alpha = alpha
        }
    }
