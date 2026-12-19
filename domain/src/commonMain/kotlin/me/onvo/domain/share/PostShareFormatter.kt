package me.onvo.domain.share

/**
 * Pure KMP port of iOS `Features/Common/PostShare.swift` (`PostShare.text`).
 *
 * Builds the shareable text for a post: a single `question → answer` line
 * (`←` when the question starts with Arabic U+0600–U+06FF), capped to a tweet
 * budget `max(40, 280 - urlLength - 4)` measured in grapheme clusters,
 * truncating each half with `...`. When there is no question (an originated
 * post), the arrow is omitted and only the answer is formatted.
 */
object PostShareFormatter {
    const val DEFAULT_URL_LENGTH: Int = 24
    private const val TWEET_BUDGET: Int = 280
    private const val MIN_BUDGET: Int = 40
    private const val SEPARATOR_OVERHEAD: Int = 4
    private const val ELLIPSIS: String = "..."
    private const val ELLIPSIS_LENGTH: Int = 3
    private const val ARABIC_RANGE_START: Int = 0x0600
    private const val ARABIC_RANGE_END: Int = 0x06FF

    fun format(
        question: String?,
        answer: String?,
        urlLength: Int = DEFAULT_URL_LENGTH,
    ): String {
        val ftxt = (question ?: "").trim()
        val stxt = (answer ?: "").trim()
        val maxNum = maxOf(MIN_BUDGET, TWEET_BUDGET - urlLength - SEPARATOR_OVERHEAD)
        val halfNum = maxNum / 2

        val cos = graphemeCount(stxt)
        if (ftxt.isEmpty()) {
            if (stxt.isEmpty()) return ""
            return if (cos > maxNum) {
                "${takeGraphemes(stxt, 2 * halfNum - ELLIPSIS_LENGTH)}$ELLIPSIS".trim()
            } else {
                stxt
            }
        }

        val firstCp = codePointAt(ftxt, 0)
        val isArabic = firstCp in ARABIC_RANGE_START..ARABIC_RANGE_END
        val symb = if (isArabic) "←" else "→"
        val cof = graphemeCount(ftxt)

        val result =
            if (cof + cos > maxNum) {
                when {
                    cof > halfNum && cos > halfNum -> {
                        val qHead = takeGraphemes(ftxt, halfNum - ELLIPSIS_LENGTH)
                        val aHead = takeGraphemes(stxt, halfNum - ELLIPSIS_LENGTH)
                        "$qHead$ELLIPSIS $symb $aHead$ELLIPSIS"
                    }
                    cof > halfNum -> {
                        val bl = if (cof > maxNum - cos) ELLIPSIS else ""
                        val qHead = takeGraphemes(ftxt, 2 * halfNum - cos - bl.length)
                        "$qHead$bl $symb $stxt"
                    }
                    else -> {
                        val bl = if (cos > maxNum - cof) ELLIPSIS else ""
                        val aHead = takeGraphemes(stxt, 2 * halfNum - cof - bl.length)
                        "$ftxt $symb $aHead$bl"
                    }
                }
            } else {
                "$ftxt $symb $stxt"
            }
        return result.trim()
    }

    /**
     * Counts extended grapheme clusters in [text] in pure common Kotlin,
     * handling surrogate pairs, combining marks (including Arabic harakat),
     * variation selectors, skin-tone modifiers, ZWJ emoji sequences, CRLF,
     * and regional-indicator flag pairs.
     */
    fun graphemeCount(text: String): Int {
        if (text.isEmpty()) return 0
        var count = 0
        var index = 0
        while (index < text.length) {
            index = nextGraphemeEnd(text, index)
            count++
        }
        return count
    }

    /**
     * Returns a prefix of [text] containing at most [maxGraphemes] grapheme
     * clusters without splitting any cluster mid-sequence.
     */
    fun takeGraphemes(
        text: String,
        maxGraphemes: Int,
    ): String {
        if (maxGraphemes <= 0 || text.isEmpty()) return ""
        var count = 0
        var index = 0
        while (index < text.length && count < maxGraphemes) {
            index = nextGraphemeEnd(text, index)
            count++
        }
        return text.substring(0, index)
    }

    private fun nextGraphemeEnd(
        text: String,
        start: Int,
    ): Int {
        val len = text.length
        if (start >= len) return len

        var index = start
        val firstCp = codePointAt(text, index)
        index += charCount(firstCp)

        if (firstCp == 0x000D) {
            if (index < len && text[index] == '\n') return index + 1
            return index
        }
        if (firstCp == 0x000A) {
            return index
        }

        if (isRegionalIndicator(firstCp) && index < len) {
            val nextCp = codePointAt(text, index)
            if (isRegionalIndicator(nextCp)) {
                index += charCount(nextCp)
            }
        }

        return consumeExtensionsAndZwj(text, index)
    }

    private fun consumeExtensionsAndZwj(
        text: String,
        startIndex: Int,
    ): Int {
        val len = text.length
        var index = startIndex
        while (index < len) {
            val cp = codePointAt(text, index)
            when {
                cp == 0x200D -> {
                    index += charCount(cp)
                    if (index < len) {
                        val joinedCp = codePointAt(text, index)
                        if (joinedCp != 0x000D && joinedCp != 0x000A) {
                            index += charCount(joinedCp)
                        }
                    }
                }
                isExtend(cp) -> {
                    index += charCount(cp)
                }
                else -> break
            }
        }
        return index
    }

    private fun codePointAt(
        text: String,
        index: Int,
    ): Int {
        val high = text[index]
        if (high.isHighSurrogate() && index + 1 < text.length) {
            val low = text[index + 1]
            if (low.isLowSurrogate()) {
                return 0x10000 + ((high.code - 0xD800) shl 10) + (low.code - 0xDC00)
            }
        }
        return high.code
    }

    private fun charCount(codePoint: Int): Int = if (codePoint >= 0x10000) 2 else 1

    private fun isRegionalIndicator(cp: Int): Boolean = cp in 0x1F1E6..0x1F1FF

    private fun isExtend(cp: Int): Boolean {
        if (cp <= 0xFFFF) {
            val category = cp.toChar().category
            if (category == CharCategory.NON_SPACING_MARK ||
                category == CharCategory.COMBINING_SPACING_MARK ||
                category == CharCategory.ENCLOSING_MARK
            ) {
                return true
            }
            return cp in 0xFE00..0xFE0F || cp == 0x200C
        }
        return cp in 0x1F3FB..0x1F3FF ||
            cp in 0xE0020..0xE007F ||
            cp in 0xE0100..0xE01EF
    }
}
