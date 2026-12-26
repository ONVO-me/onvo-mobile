package me.onvo.core.text

/** One character per letter where Unicode has one (NFC): an "e" with a separate accent becomes "é". */
expect fun String.composed(): String

/** What Unicode says about a character, also about those outside of the basic plane. */
expect fun categoryOf(codePoint: Int): CharCategory

/** The characters of a text as Unicode counts them. A picture made of two halves is one. */
fun String.codePointSequence(): Sequence<Int> = sequence {
    var index = 0
    while (index < length) {
        val first = this@codePointSequence[index]
        val second = getOrNull(index + 1)
        if (first.isHighSurrogate() && second?.isLowSurrogate() == true) {
            yield(0x10000 + ((first.code - 0xD800) shl 10) + (second.code - 0xDC00))
            index += 2
        } else {
            yield(first.code)
            index += 1
        }
    }
}
