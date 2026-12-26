package me.onvo.domain.stories

import me.onvo.domain.games.GameRef
import me.onvo.domain.games.PastedGame

/**
 * The words of a story, without the address of a game at their end. A photo carries its game that
 * way, because a story can only hold one of the two.
 */
data class StoryCaption(
    /** What people read. */
    val text: String = "",
    /** The address exactly as it was written, to put it back after an edit. */
    val link: String? = null,
    val game: GameRef? = null,
) {
    companion object {
        fun of(caption: String?): StoryCaption {
            val whole = caption.orEmpty().trim()
            val found = PastedGame.trailing(whole) ?: return StoryCaption(whole)
            return StoryCaption(found.caption, whole.takeLastWhile { !it.isWhitespace() }, found.game.ref)
        }

        /** Units that are left for the text next to an address. Below zero there are too many words. */
        fun left(
            text: String,
            link: String? = null,
        ): Int = StoryParcel.MAX_CAPTION - joined(text, link).orEmpty().length

        /** The address goes on a line of its own. Null when there is nothing to say. */
        fun joined(
            text: String,
            link: String? = null,
        ): String? = listOf(text.trim(), link.orEmpty()).filter { it.isNotEmpty() }.joinToString("\n").ifEmpty { null }
    }
}

/** The caption as it is shown. A story with an attached game keeps every address in it. */
val Story.words: StoryCaption
    get() = if (game == null) StoryCaption.of(caption) else StoryCaption(caption.orEmpty().trim())

/** The game of the story, attached or as an address in the caption. */
val Story.anyGame: GameRef? get() = game ?: words.game
