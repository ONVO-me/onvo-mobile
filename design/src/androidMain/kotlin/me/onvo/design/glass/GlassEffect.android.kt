package me.onvo.design.glass

import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import kotlin.math.roundToInt

internal actual val layersAreCopies: Boolean = false
internal actual val supportsDropShadow: Boolean = true

private data class AndroidGlassCacheKey(
    val quality: GlassQuality,
    val widthPx: Int,
    val heightPx: Int,
    val marginPx: Int,
    val r0: Int,
    val r1: Int,
    val r2: Int,
    val r3: Int,
    val blurDeci: Int,
    val bandDeci: Int,
    val bendDeci: Int,
    val dispersionMilli: Int,
    val tone: GlassTone,
)

@RequiresApi(Build.VERSION_CODES.S)
private object AndroidGlassEffectCache {
    private const val MAX_ENTRIES = 16
    private const val MAX_BLURS = 8
    private val effects = LinkedHashMap<AndroidGlassCacheKey, RenderEffect>(MAX_ENTRIES + 2)
    private val blurs = LinkedHashMap<Int, AndroidRenderEffect>(MAX_BLURS + 2)

    fun blur(radius: Float): AndroidRenderEffect = synchronized(this) {
        val bucket = (radius * 10f).roundToInt()
        blurs[bucket]?.let { return it }
        val created = AndroidRenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
        if (blurs.size >= MAX_BLURS) {
            blurs.keys.firstOrNull()?.let { blurs.remove(it) }
        }
        blurs[bucket] = created
        created
    }

    fun getOrPut(
        key: AndroidGlassCacheKey,
        create: () -> RenderEffect,
    ): RenderEffect = synchronized(this) {
        effects[key]?.let { existing ->
            effects.remove(key)
            effects[key] = existing
            return existing
        }
        val created = create()
        if (effects.size >= MAX_ENTRIES) {
            effects.keys.firstOrNull()?.let { effects.remove(it) }
        }
        effects[key] = created
        created
    }
}

internal actual fun createGlassEffect(
    quality: GlassQuality,
    spec: GlassEffectSpec,
): RenderEffect? {
    if (quality == GlassQuality.Solid || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    val key =
        AndroidGlassCacheKey(
            quality = quality,
            widthPx = spec.width.roundToInt(),
            heightPx = spec.height.roundToInt(),
            marginPx = spec.margin.roundToInt(),
            r0 = (spec.radii.getOrElse(0) { 0f } * 4f).roundToInt(),
            r1 = (spec.radii.getOrElse(1) { 0f } * 4f).roundToInt(),
            r2 = (spec.radii.getOrElse(2) { 0f } * 4f).roundToInt(),
            r3 = (spec.radii.getOrElse(3) { 0f } * 4f).roundToInt(),
            blurDeci = (spec.blur * 10f).roundToInt(),
            bandDeci = (spec.band * 10f).roundToInt(),
            bendDeci = (spec.bend * 10f).roundToInt(),
            dispersionMilli = (spec.dispersion * 1000f).roundToInt(),
            tone = spec.tone,
        )
    return AndroidGlassEffectCache.getOrPut(key) {
        val blurred = AndroidGlassEffectCache.blur(spec.blur)
        val effect =
            if (quality == GlassQuality.Lens && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                AndroidRenderEffect.createChainEffect(lens(spec), blurred)
            } else {
                AndroidRenderEffect.createColorFilterEffect(ColorMatrixColorFilter(spec.tone.matrix()), blurred)
            }
        effect.asComposeRenderEffect()
    }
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
