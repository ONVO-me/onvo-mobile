package me.onvo.core.text

/*
 * Text limits of the API count UTF-16 units, exactly like `String.length` does. An emoji is
 * two or more.
 */

/** Without outer white space, and cut at a whole character when it is too long. */
fun String.trimmedTo(limit: Int): String = trim().cutTo(limit)

/** The longest beginning that fits and does not tear a character apart. */
fun String.cutTo(limit: Int): String {
    if (length <= limit) return this
    var end = limit.coerceAtLeast(0)
    while (end > 0 && joinsWithBefore(end)) end--
    return substring(0, end)
}

/** There is something to send, and it fits. */
fun String.fits(limit: Int): Boolean = trim().length in 1..limit

/** Cutting here would leave half a character: a surrogate, a mark, or a joined emoji. */
private fun String.joinsWithBefore(index: Int): Boolean {
    val next = this[index]
    val last = this[index - 1]
    if (next.isLowSurrogate() && last.isHighSurrogate()) return true
    if (next == ZERO_WIDTH_JOINER || last == ZERO_WIDTH_JOINER || next in VARIATION_SELECTORS) return true
    if (isSkinTone(index)) return true
    if (isRegionalIndicator(index) && countRegionalIndicatorsBefore(index) % 2 == 1) return true
    return next.category in MARKS
}

private fun String.isSkinTone(index: Int): Boolean =
    this[index] == '\uD83C' && getOrNull(index + 1)?.let { it in '\uDFFB'..'\uDFFF' } == true

/** Two of these in a row are one flag. */
private fun String.isRegionalIndicator(index: Int): Boolean =
    getOrNull(index) == '\uD83C' && getOrNull(index + 1)?.let { it in '\uDDE6'..'\uDDFF' } == true

private fun String.countRegionalIndicatorsBefore(index: Int): Int {
    var count = 0
    while (isRegionalIndicator(index - 2 * (count + 1))) count++
    return count
}

private const val ZERO_WIDTH_JOINER = '\u200D'
private val VARIATION_SELECTORS = '\uFE00'..'\uFE0F'
private val MARKS = setOf(CharCategory.NON_SPACING_MARK, CharCategory.ENCLOSING_MARK, CharCategory.COMBINING_SPACING_MARK)
