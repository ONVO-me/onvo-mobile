package me.onvo.shared.tools

/** A text with code between lines of three back ticks, split into what is drawn differently. */
object CodeText {
    sealed interface Part {
        data class Words(
            val text: String,
        ) : Part

        data class Code(
            val snippet: CodeSnippet,
        ) : Part
    }

    fun hasCode(text: String): Boolean = "```" in text && fence.containsMatchIn(text)

    /** One [Part.Words] with the whole text when there is no finished code block in it. */
    fun parts(text: String): List<Part> {
        val parts = mutableListOf<Part>()
        var rest = 0

        fun words(end: Int) {
            val words = text.substring(rest, end).trim('\n')
            if (words.isNotBlank()) parts += Part.Words(words)
        }
        for (match in fence.findAll(text)) {
            val code = match.groupValues[2].trimEnd()
            if (code.isBlank()) continue
            words(match.range.first)
            parts += Part.Code(CodeSnippet(code, CodeLanguage.of(match.groupValues[1])))
            rest = match.range.last + 1
        }
        words(text.length)
        return parts.ifEmpty { listOf(Part.Words(text)) }
    }

    private val fence = Regex("(?:^|\\n)```([A-Za-z0-9+#-]*)[ \\t]*\\n([\\s\\S]*?)\\n```(?=\\n|$)")
}
