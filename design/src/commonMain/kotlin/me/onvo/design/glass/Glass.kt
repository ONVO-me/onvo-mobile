package me.onvo.design.glass

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme

/**
 * Puts the content on glass of a [shape] and clips it. It shows the source of the [GlassScene] around it.
 *
 * @param isInteractive lights up under the finger. For buttons.
 * @param hasShadow off for glass inside of something half transparent, where the shadow would be cut off.
 */
@Composable
fun Modifier.glass(
    variant: GlassVariant = GlassVariant.Regular,
    shape: Shape = OnvoShape.pill,
    isInteractive: Boolean = false,
    hasShadow: Boolean = true,
): Modifier {
    val colors = OnvoTheme.colors
    return this then
        GlassElement(
            tone = GlassTone.of(variant, colors),
            blur = if (variant == GlassVariant.Clear) GlassBlur.Clear else GlassBlur.Regular,
            shape = shape,
            page = colors.canvas,
            isInteractive = isInteractive,
            quality = LocalGlassQuality.current ?: systemGlassQuality(),
            hasShadow = hasShadow,
        )
}

internal enum class GlassBlur { Regular, Clear }

private data class GlassElement(
    val tone: GlassTone,
    val blur: GlassBlur,
    val shape: Shape,
    val page: Color,
    val isInteractive: Boolean,
    val quality: GlassQuality,
    val hasShadow: Boolean,
) : ModifierNodeElement<GlassNode>() {
    override fun create() = GlassNode(tone, blur, shape, page, isInteractive, quality, hasShadow)

    override fun update(node: GlassNode) = node.update(tone, blur, shape, page, isInteractive, quality, hasShadow)

    override fun InspectorInfo.inspectableProperties() {
        name = "glass"
        properties["blur"] = blur
        properties["shape"] = shape
        properties["quality"] = quality
    }
}
