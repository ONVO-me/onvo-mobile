package me.onvo.design.glass

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import kotlin.math.sqrt
import me.onvo.design.theme.OnvoColors

/**
 * What glass does to the colors behind it, so that text on top stays readable over anything.
 *
 * Dark glass presses bright content down to [limit] and leaves dark content alone; light glass lifts dark
 * content the same way. A black page behind dark glass therefore stays deep, and white art turns to smoke
 * instead of glare. No input can pass the limit, which is where the contrast of the text comes from.
 */
@Immutable
internal data class GlassTone(
    val isLight: Boolean,
    /** Dark glass: the brightest result. Light glass: how far the result may be from white. */
    val limit: Float,
    /** Keeps glass visible on a page of its own tone. */
    val lift: Float,
    val saturation: Float,
    val tint: Color,
    /** How much of the tint covers the content. */
    val tintAmount: Float,
    /** Without anything to blur. */
    val solid: Color,
    val rim: Float,
    val shadow: Float,
) {
    /** Large surfaces carry more text, so they let less of the content through. */
    fun frosted(amount: Float): GlassTone = copy(limit = limit * (1f - 0.25f * amount))

    /** The same calculation as in the shader, for one color. */
    fun map(color: Color): Color {
        val gray = color.red * LUMA_RED + color.green * LUMA_GREEN + color.blue * LUMA_BLUE

        fun rich(value: Float) = (gray + (value - gray) * saturation).coerceIn(0f, 1f)
        val red = rich(color.red)
        val green = rich(color.green)
        val blue = rich(color.blue)
        val result =
            if (isLight) {
                val darkness = (1f - red) * LUMA_RED + (1f - green) * LUMA_GREEN + (1f - blue) * LUMA_BLUE
                val scale = 1f / (1f + darkness * (1f / limit - 1f))

                fun channel(value: Float) = (1f - (1f - value) * scale - lift).coerceIn(0f, 1f)
                Color(channel(red), channel(green), channel(blue))
            } else {
                // Squares are close to the light that the eye adds up, which is what contrast is measured in.
                val light = red * red * LUMA_RED + green * green * LUMA_GREEN + blue * blue * LUMA_BLUE
                val scale = 1f / sqrt(1f + light * (1f / (limit * limit) - 1f))

                fun channel(value: Float) = (value * scale + lift).coerceIn(0f, 1f)
                Color(channel(red), channel(green), channel(blue))
            }
        return lerp(result, tint, tintAmount)
    }

    companion object {
        const val LUMA_RED = 0.2126f
        const val LUMA_GREEN = 0.7152f
        const val LUMA_BLUE = 0.0722f

        fun of(
            variant: GlassVariant,
            colors: OnvoColors,
        ): GlassTone {
            val regular =
                if (colors.isDark) {
                    GlassTone(
                        isLight = false,
                        limit = 0.16f,
                        lift = 0.06f,
                        saturation = 1.5f,
                        tint = Color.Transparent,
                        tintAmount = 0f,
                        solid = colors.cardRaised.copy(alpha = 0.96f),
                        rim = 0.46f,
                        shadow = 0.40f,
                    )
                } else {
                    GlassTone(
                        isLight = true,
                        limit = 0.12f,
                        lift = 0.012f,
                        saturation = 1.5f,
                        tint = Color.Transparent,
                        tintAmount = 0f,
                        solid = colors.cardRaised.copy(alpha = 0.96f),
                        rim = 0.95f,
                        shadow = 0.09f,
                    )
                }
            return when (variant) {
                GlassVariant.Regular -> regular

                GlassVariant.Clear ->
                    regular.copy(
                        isLight = false,
                        limit = 0.40f,
                        lift = 0.03f,
                        saturation = 1.25f,
                        solid = Color.Black.copy(alpha = 0.58f),
                        rim = 0.52f,
                        shadow = 0.18f,
                    )

                is GlassVariant.Tinted -> {
                    val tint = regular.map(variant.color)
                    regular.copy(tint = tint, tintAmount = 0.55f, solid = tint.compositeOver(colors.cardRaised))
                }

                GlassVariant.Action ->
                    regular.copy(
                        isLight = true,
                        limit = 0.45f,
                        tint = colors.action,
                        tintAmount = 0.84f,
                        solid = colors.action,
                        rim = 0.75f,
                    )
            }
        }
    }
}
