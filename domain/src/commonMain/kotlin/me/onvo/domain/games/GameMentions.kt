package me.onvo.domain.games

/** Names of people in a comment, written as `@name`. */
object GameMentions {
    /** The word that is being typed after an `@`. */
    data class Typing(
        /** Without the `@`. Can be empty right after typing it. */
        val query: String,
        /** Where the word with its `@` starts and ends in the text. */
        val range: IntRange,
    )

    private val MENTION = Regex("(?<![\\p{L}\\p{N}_@/.])@([A-Za-z0-9_]{2,30})(?![A-Za-z0-9_])")

    /** The places of all names, for drawing them as links. */
    fun find(text: String): List<Mention> = MENTION.findAll(text).map { Mention(it.groupValues[1], it.range) }.toList()

    data class Mention(
        val username: String,
        val range: IntRange,
    )

    /** What to search for while the cursor stands in a name. Null everywhere else. */
    fun typing(
        text: String,
        cursor: Int,
    ): Typing? {
        if (cursor !in 1..text.length) return null
        var start = cursor
        while (start > 0 && isNamePart(text[start - 1])) start--
        val at = start - 1
        if (at < 0 || text[at] != '@') return null
        if (at > 0 && !text[at - 1].isWhitespace() && text[at - 1] !in OPENERS) return null
        return Typing(text.substring(start, cursor), at until cursor)
    }

    /** The text with the chosen name, and where the cursor goes. */
    fun insert(
        text: String,
        typing: Typing,
        username: String,
    ): Pair<String, Int> {
        val before = text.substring(0, typing.range.first) + "@" + username + " "
        return before + text.substring(typing.range.last + 1).removePrefix(" ") to before.length
    }

    private fun isNamePart(char: Char) = char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9' || char == '_'

    private const val OPENERS = "([{\"'،,"
}
