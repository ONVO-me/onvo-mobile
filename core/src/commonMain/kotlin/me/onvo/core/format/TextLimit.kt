package me.onvo.core.format

/**
 * Text limits of the API count UTF-16 units, like JavaScript and Kotlin do. An emoji is two or more.
 */
val String.apiLength: Int get() = length

/** Without outer white space, and cut at a whole character when it is too long. */
fun String.trimmedTo(limit: Int): String = trim().clippedTo(limit)

/** Cuts at a whole character. Spaces at the end stay, for a field in use. */
fun String.clippedTo(limit: Int): String {
    if (length <= limit) return this
    var end = 0
    while (end < length) {
        val next = nextCharacterEnd(this, end)
        if (next > limit) break
        end = next
    }
    return substring(0, end)
}

/** There is something to send, and it fits. */
fun String.fits(limit: Int): Boolean = trim().let { it.isNotEmpty() && it.length <= limit }

/** One to [most] emoji and nothing else. Chats show them larger. */
fun String.isOnlyEmoji(most: Int = 3): Boolean {
    var count = 0
    var start = 0
    while (start < length) {
        val end = nextCharacterEnd(this, start)
        if (++count > most || !isEmoji(substring(start, end))) return false
        start = end
    }
    return count > 0
}

private fun isEmoji(character: String): Boolean {
    val first = character.codePoint(0)
    // Digits, "#" and some signs are plain text until something turns them into a picture.
    val isPicture = character.any { it == VARIATION_PICTURE || it == KEYCAP }
    return first in 0x1F000..0x1FAFF || isPicture && (first in 0x2000..0x3300 || first < 0x100) || first in plainPictures
}

/** Signs from before emoji that are drawn as pictures without a mark behind them. */
private val plainPictures: Set<Int> =
    setOf(
        0x231A,
        0x231B,
        0x23E9,
        0x23EA,
        0x23EB,
        0x23EC,
        0x23F0,
        0x23F3,
        0x25FD,
        0x25FE,
        0x2614,
        0x2615,
        0x267F,
        0x2693,
        0x26A1,
        0x26AA,
        0x26AB,
        0x26BD,
        0x26BE,
        0x26C4,
        0x26C5,
        0x26CE,
        0x26D4,
        0x26EA,
        0x26F2,
        0x26F3,
        0x26F5,
        0x26FA,
        0x26FD,
        0x2705,
        0x270A,
        0x270B,
        0x2728,
        0x274C,
        0x274E,
        0x2753,
        0x2754,
        0x2755,
        0x2757,
        0x2795,
        0x2796,
        0x2797,
        0x27B0,
        0x27BF,
        0x2B1B,
        0x2B1C,
        0x2B50,
        0x2B55,
    ) + (0x2648..0x2653)

private const val JOINER = 0x200D
private const val VARIATION_PICTURE = '\uFE0F'
private const val KEYCAP = '\u20E3'

/**
 * The end of what a person sees as one character: a letter with its marks, or an emoji with its
 * skin tone, its joined parts or its second flag letter.
 */
internal fun nextCharacterEnd(
    text: String,
    start: Int,
): Int {
    val first = text.codePoint(start)
    var end = start + width(first)
    if (first in FLAG_LETTERS && end < text.length && text.codePoint(end) in FLAG_LETTERS) return end + 2
    while (end < text.length) {
        val next = text.codePoint(end)
        end +=
            when {
                next == JOINER && end + 1 < text.length -> 1 + width(text.codePoint(end + 1))
                next == JOINER || next in 0xFE00..0xFE0F || next in 0x1F3FB..0x1F3FF || next in 0xE0020..0xE007F -> width(next)
                next < 0x10000 && next.toChar().category in marks -> 1
                else -> return end
            }
    }
    return end
}

private val FLAG_LETTERS = 0x1F1E6..0x1F1FF
private val marks = setOf(CharCategory.NON_SPACING_MARK, CharCategory.ENCLOSING_MARK, CharCategory.COMBINING_SPACING_MARK)

private fun width(codePoint: Int) = if (codePoint >= 0x10000) 2 else 1

private fun String.codePoint(index: Int): Int {
    val high = this[index]
    val low = getOrNull(index + 1)
    if (!high.isHighSurrogate() || low == null || !low.isLowSurrogate()) return high.code
    return ((high.code - 0xD800) shl 10) + (low.code - 0xDC00) + 0x10000
}
