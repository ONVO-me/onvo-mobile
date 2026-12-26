package me.onvo.feature.compose.story

import me.onvo.domain.stories.StoryParcel

/**
 * The caption of a story. Names and links of stickers and the address of a game stand at its end,
 * because nobody can tap a picture.
 */
object StoryWords {
    /** Below zero there are too many words. */
    fun left(
        text: String,
        mentions: List<String> = emptyList(),
        link: String? = null,
    ): Int = StoryParcel.MAX_CAPTION - joined(text, mentions, link).orEmpty().length

    /** Null when there is nothing to say, because the server wants no empty caption. */
    fun joined(
        text: String,
        mentions: List<String> = emptyList(),
        link: String? = null,
    ): String? {
        val words = text.trim()
        // What was typed already does not have to be there twice.
        val written = words.split(Regex("\\s+")).toSet()
        val extra = mentions.filter { it !in written }.joinToString(" ")
        // The address of the game stays the last word: that is where clients look for it.
        return listOf(words, extra, link.orEmpty()).filter { it.isNotEmpty() }.joinToString("\n").ifEmpty { null }
    }
}
