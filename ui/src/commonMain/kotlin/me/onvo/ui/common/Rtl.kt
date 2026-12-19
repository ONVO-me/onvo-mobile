package me.onvo.ui.common

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection

/**
 * Per-string BiDi direction helpers for user-generated text.
 * Exact port of iOS `TextDirection.isRTL(_:)` — mirrors HTML `dir="auto"`.
 *
 * Scans Unicode code points for the FIRST strong directional character:
 * - Strong RTL (Hebrew, Arabic, Syriac, Thaana, NKo, Arabic Supplement/Extended,
 *   Presentation Forms) -> `true`
 * - Strong LTR (Latin, Greek, Cyrillic) -> `false`
 * - Neutral (digits, punctuation, emoji, whitespace) -> keep scanning
 */
fun isRtlText(text: String): Boolean {
    var i = 0
    while (i < text.length) {
        val code = text[i].code
        // Skip UTF-16 surrogate pairs (emoji, supplementary symbols — neutral)
        if (code in 0xD800..0xDBFF && i + 1 < text.length) {
            i += 2
            continue
        }
        when (code) {
            in 0x0590..0x05FF,
            in 0x0600..0x06FF,
            in 0x0700..0x074F,
            in 0x0750..0x077F,
            in 0x0780..0x07BF,
            in 0x07C0..0x08FF,
            in 0xFB1D..0xFB4F,
            in 0xFB50..0xFDFF,
            in 0xFE70..0xFEFF -> return true

            in 0x0041..0x005A,
            in 0x0061..0x007A,
            in 0x00C0..0x02AF,
            in 0x0370..0x03FF,
            in 0x0400..0x04FF -> return false
        }
        i++
    }
    return false
}

/** Returns [LayoutDirection.Rtl] if [text] starts with a strong RTL character, else [LayoutDirection.Ltr]. */
fun layoutDirectionForText(text: String?): LayoutDirection =
    if (text != null && isRtlText(text)) LayoutDirection.Rtl else LayoutDirection.Ltr

/**
 * Content alignment for a body string: [TextAlign.Right] for RTL content,
 * [TextAlign.Start] otherwise.
 */
fun textAlignForContent(text: String): TextAlign = if (isRtlText(text)) TextAlign.Right else TextAlign.Start

/**
 * Sets [TextDirection.Content] on a [TextStyle] so user-generated posts, bios,
 * comments, and DMs follow their own script regardless of the surrounding UI locale.
 */
fun TextStyle.autoDirection(): TextStyle = copy(textDirection = TextDirection.Content)
