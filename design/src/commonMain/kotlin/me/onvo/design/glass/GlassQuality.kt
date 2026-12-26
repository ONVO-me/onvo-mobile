package me.onvo.design.glass

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope

/** How much of the glass this device draws. */
enum class GlassQuality {
    /** Blur, and a lens at the rounded edge. */
    Lens,

    /** Blur without the lens. */
    Blur,

    /** A translucent surface with the same rim and shadow, for old and weak devices, battery saver and high contrast. */
    Solid,
}

/** Replaces the choice of the system, for tests and for a page that must stay calm. */
val LocalGlassQuality = staticCompositionLocalOf<GlassQuality?> { null }

/** What the device can draw right now. It changes with battery saver and the accessibility settings. */
@Composable
internal expect fun systemGlassQuality(): GlassQuality

/** False for a screenshot into a bitmap, which cannot draw effects. */
internal expect fun DrawScope.canDrawEffects(): Boolean

/** False on headless CPU software Skiko where native drop-shadow + ClipOp.Difference segfaults. */
internal expect val supportsDropShadow: Boolean

/** Sizes in pixels of the recorded layer. */
internal class GlassEffectSpec(
    val width: Float,
    val height: Float,
    /** Room around the glass that only the blur sees. */
    val margin: Float,
    /** Top left, top right, bottom right, bottom left. */
    val radii: FloatArray,
    val blur: Float,
    /** Width of the bent edge. */
    val band: Float,
    /** How far the edge moves the picture. */
    val bend: Float,
    val dispersion: Float,
    val tone: GlassTone,
)

internal expect fun createGlassEffect(
    quality: GlassQuality,
    spec: GlassEffectSpec,
): RenderEffect?

/** Hands every uniform of [GLASS_SHADER] to [set]. */
internal inline fun GlassEffectSpec.uniforms(set: (name: String, values: FloatArray) -> Unit) {
    set("size", floatArrayOf(width, height))
    set("margin", floatArrayOf(margin))
    set("radii", radii)
    set("band", floatArrayOf(band))
    set("bend", floatArrayOf(bend))
    set("dispersion", floatArrayOf(dispersion))
    set("light", floatArrayOf(if (tone.isLight) 1f else 0f))
    set("limit", floatArrayOf(tone.limit))
    set("lift", floatArrayOf(tone.lift))
    set("saturation", floatArrayOf(tone.saturation))
    set("tint", floatArrayOf(tone.tint.red, tone.tint.green, tone.tint.blue, tone.tintAmount))
}

/**
 * The tone as a color matrix, for devices without shaders. It is straight where the shader is curved, but it
 * keeps the same limits. The last column counts from 0 to 255.
 */
internal fun GlassTone.matrix(): FloatArray {
    val low = if (isLight) 1f - limit else lift
    val range = if (isLight) limit - lift else limit
    val keep = 1f - tintAmount
    val luma = floatArrayOf(GlassTone.LUMA_RED, GlassTone.LUMA_GREEN, GlassTone.LUMA_BLUE)
    val tints = floatArrayOf(tint.red, tint.green, tint.blue)
    return FloatArray(20) { index ->
        val row = index / 5
        val column = index % 5
        when {
            row == 3 -> if (column == 3) 1f else 0f
            column == 4 -> (low * keep + tints[row] * tintAmount) * 255f
            column == 3 -> 0f
            else -> (luma[column] * (1f - saturation) + if (row == column) saturation else 0f) * range * keep
        }
    }
}
