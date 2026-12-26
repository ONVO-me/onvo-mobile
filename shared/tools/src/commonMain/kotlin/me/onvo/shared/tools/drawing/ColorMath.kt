package me.onvo.shared.tools.drawing

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/** A color as people choose it: which one, how strong, how bright. */
internal data class Hsv(
    val hue: Float,
    val saturation: Float,
    val value: Float,
) {
    val color: Color get() = Color.hsv(hue.coerceIn(0f, 360f) % 360f, saturation, value)
}

/** [hue] is kept for grays, which have none of their own. */
internal fun Color.toHsv(hue: Float = 0f): Hsv {
    val most = maxOf(red, green, blue)
    val span = most - minOf(red, green, blue)
    if (span < 0.0001f) return Hsv(hue, 0f, most)
    val sector =
        when (most) {
            red -> ((green - blue) / span + 6f) % 6f
            green -> (blue - red) / span + 2f
            else -> (red - green) / span + 4f
        }
    return Hsv(sector * 60f, span / most, most)
}

/** Six digits without the sign in front. */
internal val Color.hex: String get() = (toArgb() and 0xFFFFFF).toString(16).padStart(6, '0').uppercase()

/** Reads "C1FB55", "#c1fb55" and the short "#CF5". Null while it is not finished. */
internal fun colorOfHex(text: String): Color? {
    val digits = text.trim().removePrefix("#")
    if (digits.any { it.digitToIntOrNull(16) == null }) return null
    val full =
        when (digits.length) {
            3 -> digits.map { "$it$it" }.joinToString("")
            6 -> digits
            else -> return null
        }
    return Color(0xFF000000 or full.toLong(16))
}
