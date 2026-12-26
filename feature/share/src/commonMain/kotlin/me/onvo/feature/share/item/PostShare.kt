package me.onvo.feature.share.item

/** The sentence that goes with the address of a post. */
internal object PostShare {
    /** What X takes. Its address and a few signs have to fit as well. */
    private const val LIMIT = 280
    private const val DOTS = "..."

    /**
     * "question → answer" in one line. The arrow points the other way after an Arabic question. A
     * long half is cut and says so, and a post without a question is only itself.
     */
    fun text(
        question: String?,
        answer: String?,
        addressLength: Int = 24,
    ): String {
        val asked = question.orEmpty().trim()
        val said = answer.orEmpty().trim()
        val room = maxOf(40, LIMIT - addressLength - 4)
        val half = room / 2
        val isLong = asked.length + said.length > room
        if (asked.isEmpty()) return if (isLong) said.head(room - DOTS.length) + DOTS else said
        val arrow = if (asked.first() in '\u0600'..'\u06FF') "←" else "→"
        val (first, second) =
            when {
                !isLong -> asked to said
                asked.length > half && said.length > half -> asked.cut(half) to said.cut(half)
                asked.length > half -> asked.cut(room - said.length) to said
                else -> asked to said.cut(room - asked.length)
            }
        return "$first $arrow $second".trim()
    }

    private fun String.cut(length: Int): String = head(length - DOTS.length) + DOTS

    /** Never leaves half of an emoji behind. */
    private fun String.head(length: Int): String {
        val text = take(length.coerceAtLeast(0))
        return if (text.isNotEmpty() && text.last().isHighSurrogate()) text.dropLast(1) else text
    }
}
