package me.onvo.design.glass

import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect

internal actual val layersAreCopies: Boolean = false
internal actual val supportsDropShadow: Boolean = true

internal actual fun createGlassEffect(
    quality: GlassQuality,
    spec: GlassEffectSpec,
): RenderEffect? {
    if (quality == GlassQuality.Solid || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    val blurred = AndroidRenderEffect.createBlurEffect(spec.blur, spec.blur, Shader.TileMode.CLAMP)
    val effect =
        if (quality == GlassQuality.Lens && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            AndroidRenderEffect.createChainEffect(lens(spec), blurred)
        } else {
            AndroidRenderEffect.createColorFilterEffect(ColorMatrixColorFilter(spec.tone.matrix()), blurred)
        }
    return effect.asComposeRenderEffect()
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun lens(spec: GlassEffectSpec): AndroidRenderEffect {
    val shader = RuntimeShader(GLASS_SHADER)
    spec.uniforms { name, values ->
        when (values.size) {
            1 -> shader.setFloatUniform(name, values[0])
            else -> shader.setFloatUniform(name, values)
        }
    }
    return AndroidRenderEffect.createRuntimeShaderEffect(shader, "content")
}
