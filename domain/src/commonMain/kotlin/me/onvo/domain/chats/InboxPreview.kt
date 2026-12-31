package me.onvo.domain.chats

import me.onvo.domain.games.GameShareKind
import me.onvo.domain.people.Author
import me.onvo.domain.people.stripAccents

/** The second line of a row, before it becomes words. */
data class InboxPreview(
    val voice: Voice,
    val line: Line,
) {
    sealed interface Line {
        data class Text(
            val text: String,
        ) : Line

        data class Game(
            val kind: GameShareKind,
            val title: String?,
        ) : Line

        /** A photo message without caption text. */
        data object Photo : Line

        /** Something this app does not open. */
        data object Attachment : Line

        /** The message was taken back. */
        data object Removed : Line

        /** A question that may be harmful. Its text must not leave this type. */
        data object Hidden : Line

        /** A group in which nobody has written yet. */
        data class Members(
            val count: Int,
        ) : Line
    }

    /** Who wrote it, when the row has to say so. */
    sealed interface Voice {
        data object None : Voice

        data object Own : Voice

        data class Named(
            val name: String,
        ) : Voice
    }

    companion object {
        /** @param me the account ID of the viewer. */
        fun of(
            entry: InboxEntry,
            me: String?,
        ): InboxPreview = when (entry) {
            is InboxEntry.Direct -> {
                val line = line(entry.row.lastMessage, entry.isShare)
                val isOwn = line != Line.Removed && entry.row.lastMessage.senderId != entry.row.peer.id
                InboxPreview(if (isOwn) Voice.Own else Voice.None, line)
            }

            is InboxEntry.Group -> group(entry, me)
            is InboxEntry.Received -> InboxPreview(Voice.None, if (entry.question.isFlagged) Line.Hidden else line(entry.question.body))
            is InboxEntry.Answered -> InboxPreview(Voice.None, line(entry.question.body))
            is InboxEntry.Sent -> InboxPreview(Voice.None, line(entry.question.body))
        }

        private fun group(
            entry: InboxEntry.Group,
            me: String?,
        ): InboxPreview {
            val message = entry.row.lastMessage ?: return InboxPreview(Voice.None, Line.Members(entry.row.count))
            val line = line(message, entry.isShare)
            val voice =
                when {
                    line == Line.Removed -> Voice.None
                    message.senderId == me -> Voice.Own
                    else -> entry.row.sender?.let(Voice::Named) ?: Voice.None
                }
            return InboxPreview(voice, line)
        }

        /** In the list of shared games the game matters more than the words around it. */
        private fun line(
            message: ChatMessage,
            isShare: Boolean,
        ): Line {
            if (message.removed) return Line.Removed
            val text = oneLine(message.body)
            val game = message.game
            return when {
                game != null && (isShare || text.isEmpty() || text in standardCaptions) -> Line.Game(game.kind, game.title)
                text.isEmpty() && message.image != null -> Line.Photo
                text.isEmpty() -> Line.Attachment
                else -> Line.Text(text)
            }
        }

        private fun line(body: String?): Line = oneLine(body).let { if (it.isEmpty()) Line.Attachment else Line.Text(it) }

        private fun oneLine(text: String?): String = text
            .orEmpty()
            .lineSequence()
            .filter { it.isNotEmpty() }
            .joinToString(" ")
            .trim()

        /**
         * What the apps write under a shared game when the sender adds nothing. The words are in
         * the language of the sender, so both languages count, whatever this app speaks.
         */
        private val standardCaptions =
            setOf(
                "Try this game",
                "Let’s play together",
                "Join my room",
                "جرّب هذه اللعبة",
                "لنلعب معًا",
                "انضم إلى غرفتي",
            )
    }
}

/** Finds loaded rows by name, username, words and game. The server has no search for chats. */
object InboxSearch {
    /** @param anonymousName what the rows call a sender without a name. */
    fun matches(
        entry: InboxEntry,
        query: String,
        anonymousName: String,
    ): Boolean {
        val wanted = folded(query.trim())
        return wanted.isEmpty() || texts(entry, anonymousName).any { wanted in folded(it) }
    }

    private fun folded(text: String): String = stripAccents(text).lowercase()

    private fun texts(
        entry: InboxEntry,
        anonymousName: String,
    ): List<String> = when (entry) {
        is InboxEntry.Direct -> names(entry.row.peer) + words(entry.row.lastMessage)
        is InboxEntry.Group ->
            listOf(entry.row.name) +
                entry.row.lastMessage
                    ?.let(::words)
                    .orEmpty()
        is InboxEntry.Received -> {
            val question = entry.question
            val name = if (question.isAnonymous) listOfNotNull(anonymousName, question.inboxLabel) else question.person?.let(::names).orEmpty()
            // A hidden question can not be found by the words it hides.
            name + if (question.isFlagged) emptyList() else listOfNotNull(question.body)
        }

        is InboxEntry.Answered ->
            entry.question.person
                ?.let(::names)
                .orEmpty() + listOfNotNull(entry.question.body)

        is InboxEntry.Sent ->
            entry.question.person
                ?.let(::names)
                .orEmpty() + listOfNotNull(entry.question.body)
    }

    private fun names(author: Author) = listOf(author.name, "@" + author.username)

    private fun words(message: ChatMessage) = if (message.removed) emptyList() else listOfNotNull(message.body, message.game?.title)
}
