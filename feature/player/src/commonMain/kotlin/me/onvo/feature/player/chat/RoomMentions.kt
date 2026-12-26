package me.onvo.feature.player.chat

import me.onvo.play.contract.RoomPerson

/**
 * Mentions inside a room. The message is plain text on every device, so a mention is nothing more
 * than the name of somebody who is in the room, written after an at sign.
 */
object RoomMentions {
    private const val MAX_SUGGESTIONS = 4

    /** What is typed after the last at sign, when the text ends in the middle of a mention. */
    fun query(text: String): String? {
        val at = text.lastIndexOf('@')
        if (at < 0 || (at > 0 && !text[at - 1].isWhitespace())) return null
        return text.substring(at + 1).takeIf { typed -> typed.none { it.isWhitespace() } }
    }

    /** Everybody whose name begins with what was typed, the best matches first. */
    fun suggestions(
        text: String,
        people: Collection<RoomPerson>,
        me: String?,
    ): List<RoomPerson> {
        val typed = query(text) ?: return emptyList()
        return people
            .filter { it.id != me }
            .distinctBy { it.id }
            .filter { it.username.startsWith(typed, ignoreCase = true) || it.displayName.orEmpty().startsWith(typed, ignoreCase = true) }
            .sortedBy { !it.username.startsWith(typed, ignoreCase = true) }
            .take(MAX_SUGGESTIONS)
    }

    /** The text with the mention in place of what was typed for it. */
    fun insert(
        text: String,
        person: RoomPerson,
    ): String = text.substring(0, text.lastIndexOf('@').coerceAtLeast(0)) + "@${person.username} "

    /** Where [names] are mentioned in a message. */
    fun ranges(
        text: String,
        names: Set<String>,
    ): List<IntRange> = pattern
        .findAll(text)
        .filter { match -> names.any { it.equals(match.value.drop(1), ignoreCase = true) } }
        .map { it.range }
        .toList()

    fun mentions(
        text: String,
        username: String?,
    ): Boolean = username != null && ranges(text, setOf(username)).isNotEmpty()

    /** A name, not the end of an address such as `mail@name`. */
    private val pattern = Regex("(?<![A-Za-z0-9_.])@[A-Za-z0-9_](?:[A-Za-z0-9_.]*[A-Za-z0-9_])?")
}
