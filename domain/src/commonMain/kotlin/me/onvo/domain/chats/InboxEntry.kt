package me.onvo.domain.chats

import kotlin.time.Instant
import me.onvo.domain.questions.Question
import me.onvo.domain.questions.QuestionShelf

/** The chips above the inbox. [id] is the word of the web address. */
enum class InboxFilter(
    val id: String,
) {
    All("all"),
    Chats("direct"),
    Anonymous("anonymous"),
    Groups("groups"),
    Games("games"),
    ;

    companion object {
        fun of(id: String?): InboxFilter = entries.firstOrNull { it.id == id } ?: All
    }
}

/** What is on screen: the inbox behind a chip, or one of its folders. */
sealed interface InboxPlace {
    data class Filtered(
        val filter: InboxFilter,
    ) : InboxPlace

    data class Folder(
        val shelf: QuestionShelf,
    ) : InboxPlace

    companion object {
        val Start = Filtered(InboxFilter.All)
        val Archive = Folder(QuestionShelf.Archive)
        val Sent = Folder(QuestionShelf.Sent)
    }
}

/** One row of the inbox: a chat, a group or a question. */
sealed interface InboxEntry {
    /**
     * The same for as long as the row stands for the same thing, so a chat with a new message
     * moves to the top instead of being replaced.
     */
    val id: String
    val date: Instant

    /** @property isShare for the list of shared games, where one person can fill several rows. */
    data class Direct(
        val row: DirectChat,
        val isShare: Boolean = false,
    ) : InboxEntry {
        override val id = if (isShare) "share:d:${row.lastMessage.id}" else "direct:${row.peer.id}"
        override val date get() = row.lastMessage.createdAt
    }

    data class Group(
        val row: GroupChat,
        val isShare: Boolean = false,
    ) : InboxEntry {
        override val id = if (isShare) "share:g:${row.lastMessage?.id ?: row.groupId}" else "group:${row.groupId}"
        override val date
            get() = (if (isShare) row.lastMessage?.createdAt else row.updatedAt) ?: row.lastMessage?.createdAt ?: Instant.DISTANT_PAST
    }

    data class Received(
        val question: Question,
    ) : InboxEntry {
        override val id = "question:${question.id}"
        override val date get() = question.createdAt
    }

    /** A question to somebody else. */
    data class Sent(
        val question: Question,
    ) : InboxEntry {
        override val id = "sent:${question.id}"
        override val date get() = question.createdAt
    }

    /** The chat behind the row. */
    val chat: ChatID?
        get() =
            when (this) {
                is Direct -> row.chat
                is Group -> row.chat
                is Received, is Sent -> null
            }

    val isUnread: Boolean
        get() =
            when (this) {
                is Direct -> row.unread > 0
                is Group -> row.unread > 0
                is Received -> !question.isSeen
                is Sent -> false
            }

    companion object {
        /** Newest first. Rows of the same moment keep a fixed order. */
        val Order: Comparator<InboxEntry> = compareByDescending<InboxEntry> { it.date }.thenBy { it.id }
    }
}
