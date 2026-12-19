package me.onvo.presentation.feature.settings

import kotlin.math.roundToInt

/**
 * sRGB hex utilities for the onvo Plus OG Link Card editor.
 *
 * Fixes iOS bug #26: `OGLinkCardEditor.swift`'s `Color.hexString` read `UIColor.getRed` without
 * clamping `[0, 1]`, producing malformed hex strings (e.g. negative or `> 0xFF` values) for
 * wide-gamut Display P3 colors. Every channel here is sanitized (`NaN` → `0`, clamped to `[0f, 1f]`)
 * before quantizing to `0..255`.
 */
object OgColorHex {
    const val DEFAULT_ACCENT: String = "#6D3DF5"

    /**
     * Exact 8 preset swatches from iOS `OGLinkCardEditor.swift`:
     * `OnvoColor.brand`, `.blue`, `.teal`, `.green`, `.orange`, `.pink`, `.red`, `.indigo`.
     */
    val PRESET_SWATCHES: List<String> =
        listOf(
            "#6D3DF5",
            "#007AFF",
            "#30B0C7",
            "#34C759",
            "#FF9500",
            "#FF2D55",
            "#FF3B30",
            "#5856D6",
        )

    /**
     * Converts floating-point RGB channels (potentially out-of-range from wide-gamut P3 or
     * extended sRGB pickers) into a valid uppercase `#RRGGBB` string.
     */
    fun fromFloatRgb(
        red: Float,
        green: Float,
        blue: Float,
    ): String {
        val r = clampChannel(red)
        val g = clampChannel(green)
        val b = clampChannel(blue)
        return "#${toHexByte(r)}${toHexByte(g)}${toHexByte(b)}"
    }

    /**
     * Normalizes `#RGB`, `RGB`, `#RRGGBB`, or `RRGGBB` into canonical uppercase `#RRGGBB`.
     * Returns `null` if the input is not a valid 3- or 6-digit hex color.
     */
    fun normalize(raw: String?): String? {
        val stripped = raw?.trim()?.removePrefix("#").orEmpty()
        val expanded =
            when (stripped.length) {
                3 -> buildString(6) {
                    for (ch in stripped) {
                        append(ch)
                        append(ch)
                    }
                }
                6 -> stripped
                else -> return null
            }
        if (!expanded.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        return "#${expanded.uppercase()}"
    }

    /** Parses a valid hex string into `(r, g, b)` integers in `0..255`, or `null` if invalid. */
    fun parseRgb(raw: String?): Triple<Int, Int, Int>? {
        val hex = normalize(raw) ?: return null
        val r = hex.substring(1, 3).toInt(16)
        val g = hex.substring(3, 5).toInt(16)
        val b = hex.substring(5, 7).toInt(16)
        return Triple(r, g, b)
    }

    /** Parses a valid hex string into packed `0xFFRRGGBB` ARGB `Long` (usable by Compose `Color(argb)`). */
    fun parseArgbLong(raw: String?): Long? {
        val (r, g, b) = parseRgb(raw) ?: return null
        return 0xFF000000L or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
    }

    /** Case- and prefix-insensitive swatch match (fixes SwiftUI `Color ==` mismatch on loaded hex). */
    fun matches(
        a: String?,
        b: String?,
    ): Boolean {
        val na = normalize(a) ?: return false
        val nb = normalize(b) ?: return false
        return na == nb
    }

    private fun clampChannel(value: Float): Int {
        if (value.isNaN()) return 0
        val clamped = value.coerceIn(0f, 1f)
        return (clamped * 255f).roundToInt().coerceIn(0, 255)
    }

    private fun toHexByte(channel: Int): String =
        channel.coerceIn(0, 255).toString(16).uppercase().padStart(2, '0')
}
