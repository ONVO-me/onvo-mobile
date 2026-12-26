package me.onvo.design.glass

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import org.jetbrains.skia.ColorFilter
import org.jetbrains.skia.ColorMatrix
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import platform.UIKit.UIAccessibilityIsReduceTransparencyEnabled

@Composable
internal actual fun systemGlassQuality(): GlassQuality =
    if (UIAccessibilityIsReduceTransparencyEnabled()) GlassQuality.Solid else GlassQuality.Lens

internal actual fun DrawScope.canDrawEffects(): Boolean = true

internal actual val supportsDropShadow: Boolean = true

internal actual val layersAreCopies: Boolean = true

private val lens by lazy { RuntimeEffect.makeForShader(GLASS_SHADER) }

internal actual fun createGlassEffect(
    quality: GlassQuality,
    spec: GlassEffectSpec,
): RenderEffect? {
    if (quality == GlassQuality.Solid) return null
    val sigma = spec.blur * 0.57735f + 0.5f
    val blurred = ImageFilter.makeBlur(sigma, sigma, FilterTileMode.CLAMP)
    if (quality == GlassQuality.Blur) {
        val matrix = spec.tone.matrix().also { for (row in 0..3) it[row * 5 + 4] /= 255f }
        return ImageFilter.makeColorFilter(ColorFilter.makeMatrix(ColorMatrix(matrix)), blurred, null).asComposeRenderEffect()
    }
    val builder = RuntimeShaderBuilder(lens)
    spec.uniforms { name, values ->
        when (values.size) {
            1 -> builder.uniform(name, values[0])
            2 -> builder.uniform(name, values[0], values[1])
            else -> builder.uniform(name, values[0], values[1], values[2], values[3])
        }
    }
    return ImageFilter.makeRuntimeShader(builder, arrayOf("content"), arrayOf(blurred)).asComposeRenderEffect()
}
