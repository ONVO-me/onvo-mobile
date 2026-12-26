package me.onvo.play.bundles

/** The `Range` header of RFC 9110. Several ranges in one request may be answered with everything. */
internal sealed interface ByteRange {
    data object Whole : ByteRange

    data class Part(
        val first: Long,
        val last: Long,
    ) : ByteRange

    data object Outside : ByteRange

    companion object {
        private val form = Regex("bytes=([0-9]*)-([0-9]*)", RegexOption.IGNORE_CASE)

        /** @param size of the whole file. */
        fun of(
            header: String?,
            size: Long,
        ): ByteRange {
            val (start, end) = form.matchEntire(header ?: return Whole)?.destructured ?: return Whole
            val first = start.toLongOrNull()
            val last = end.toLongOrNull()
            // A number that is too large for a Long is not a range that anybody means.
            if ((first == null && start.isNotEmpty()) || (last == null && end.isNotEmpty())) return Whole
            return when {
                first == null && last == null -> Whole
                first == null -> suffix(last ?: 0, size)
                last != null && last < first -> Whole
                first >= size -> Outside
                else -> Part(first, minOf(last ?: Long.MAX_VALUE, size - 1))
            }
        }

        private fun suffix(
            length: Long,
            size: Long,
        ): ByteRange = if (length > 0 && size > 0) Part(maxOf(0, size - length), size - 1) else Outside
    }
}
