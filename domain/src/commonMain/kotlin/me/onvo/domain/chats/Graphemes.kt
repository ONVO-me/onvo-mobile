package me.onvo.domain.chats

/**
 * Splits text into what people see as one character. Knows joined emoji, skin tones, flags and
 * combining marks.
 */
internal object Graphemes {
    /** Where the character that starts at [start] ends. */
    private fun end(
        text: String,
        start: Int,
    ): Int {
        val first = codePoint(text, start)
        var index = start + width(first)
        if (first == '\r'.code && index < text.length && text[index] == '\n') return index + 1
        if (isFlagLetter(first)) {
            if (index < text.length && isFlagLetter(codePoint(text, index))) index += 2
        }
        while (index < text.length) {
            val next = codePoint(text, index)
            when {
                next == JOINER -> {
                    index += 1
                    if (index < text.length && isPicture(codePoint(text, index))) index += width(codePoint(text, index))
                }
                extends(next) -> index += width(next)
                else -> return index
            }
        }
        return index
    }

    fun split(text: String): List<String> = buildList {
        var start = 0
        while (start < text.length) {
            val end = end(text, start)
            add(text.substring(start, end))
            start = end
        }
    }

    /** One picture, such as a heart with its variation selector or a family. */
    fun isEmoji(character: String): Boolean {
        val first = codePoint(character, 0)
        if (isFlagLetter(first)) return character.length == 4
        if (first > 0xFFFF) return isPicture(first)
        if (first in SHOWN_AS_EMOJI) return true
        // These are plain signs until something turns them into a picture.
        return character.length > 1 && (VARIATION in character || KEYCAP in character) && canBeEmoji(first)
    }

    private fun codePoint(
        text: String,
        index: Int,
    ): Int {
        val high = text[index]
        if (high.isHighSurrogate() && index + 1 < text.length && text[index + 1].isLowSurrogate()) {
            return ((high.code - 0xD800) shl 10) + (text[index + 1].code - 0xDC00) + 0x10000
        }
        return high.code
    }

    private fun width(point: Int) = if (point > 0xFFFF) 2 else 1

    private fun isFlagLetter(point: Int) = point in 0x1F1E6..0x1F1FF

    private fun isPicture(point: Int) = point in 0x1F000..0x1FAFF || point in 0x2000..0x2BFF

    private fun canBeEmoji(point: Int) = point in 0x2000..0x2BFF ||
        point in 0x3000..0x32FF ||
        point == 0xA9 ||
        point == 0xAE ||
        point in 0x30..0x39 ||
        point == 0x23 ||
        point == 0x2A

    private fun extends(point: Int): Boolean {
        if (point in 0x1F3FB..0x1F3FF || point in 0xE0020..0xE007F || point in 0xE0100..0xE01EF) return true
        if (point > 0xFFFF) return false
        return when (point.toChar().category) {
            CharCategory.NON_SPACING_MARK, CharCategory.ENCLOSING_MARK, CharCategory.COMBINING_SPACING_MARK -> true
            else -> false
        }
    }

    private const val JOINER = 0x200D
    private const val VARIATION = '\uFE0F'
    private const val KEYCAP = '\u20E3'

    /** Signs below U+10000 that are pictures by themselves. */
    private val SHOWN_AS_EMOJI: Set<Int> =
        buildSet {
            listOf(
                0x231A..0x231B,
                0x23E9..0x23EC,
                0x23F0..0x23F0,
                0x23F3..0x23F3,
                0x25FD..0x25FE,
                0x2614..0x2615,
                0x2648..0x2653,
                0x267F..0x267F,
                0x2693..0x2693,
                0x26A1..0x26A1,
                0x26AA..0x26AB,
                0x26BD..0x26BE,
                0x26C4..0x26C5,
                0x26CE..0x26CE,
                0x26D4..0x26D4,
                0x26EA..0x26EA,
                0x26F2..0x26F3,
                0x26F5..0x26F5,
                0x26FA..0x26FA,
                0x26FD..0x26FD,
                0x2705..0x2705,
                0x270A..0x270B,
                0x2728..0x2728,
                0x274C..0x274C,
                0x274E..0x274E,
                0x2753..0x2755,
                0x2757..0x2757,
                0x2795..0x2797,
                0x27B0..0x27B0,
                0x27BF..0x27BF,
                0x2B1B..0x2B1C,
                0x2B50..0x2B50,
                0x2B55..0x2B55,
            ).forEach { addAll(it) }
        }
}
