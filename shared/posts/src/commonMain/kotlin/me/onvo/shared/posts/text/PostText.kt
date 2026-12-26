package me.onvo.shared.posts.text

/** What a post says, cut into words and code. */
sealed interface PostPassage {
    data class Words(
        val text: String,
    ) : PostPassage

    data class Code(
        val code: String,
        val language: String?,
    ) : PostPassage
}

/**
 * Finds the fenced code in a text. The server has no field for code, so a snippet travels in the
 * body the way people write it anywhere else: between two lines of three backticks.
 */
fun postPassages(body: String): List<PostPassage> {
    if ("```" !in body) return listOf(PostPassage.Words(body))
    val passages = mutableListOf<PostPassage>()
    val words = StringBuilder()
    val lines = body.split('\n')
    var index = 0

    fun flushWords() {
        val text = words.toString().trim('\n')
        if (text.isNotBlank()) passages += PostPassage.Words(text)
        words.clear()
    }

    while (index < lines.size) {
        val fence = lines[index].trim()
        val language = fence.removePrefix("```")
        val end =
            if (fence.startsWith("```") && '`' !in language) {
                (index + 1..lines.lastIndex).firstOrNull { lines[it].trim() == "```" }
            } else {
                null
            }
        if (end == null) {
            if (words.isNotEmpty() || index > 0) words.append('\n')
            words.append(lines[index])
            index += 1
            continue
        }
        flushWords()
        val code = lines.subList(index + 1, end).joinToString("\n").trimEnd()
        if (code.isNotBlank()) passages += PostPassage.Code(code, language.trim().lowercase().ifEmpty { null })
        index = end + 1
    }
    flushWords()
    return passages.ifEmpty { listOf(PostPassage.Words(body)) }
}
