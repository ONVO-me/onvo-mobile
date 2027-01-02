package me.onvo.feature.chat.messages

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import me.onvo.domain.chats.ChatContent
import me.onvo.domain.chats.ChatLine
import me.onvo.domain.chats.ChatThreadState
import me.onvo.domain.chats.PastedPage
import me.onvo.domain.people.Author
import me.onvo.navigation.AppLink
import me.onvo.navigation.parse

/** Everything the list of a chat draws, one item each. */
@Immutable
sealed interface ChatRow {
    val key: String

    data class Message(
        val line: ChatLine,
        val content: ChatContent,
        /** Null for own messages and for people who left. */
        val author: Author?,
        /** The day this row belongs to, for the label that floats while scrolling. */
        val day: ChatLine.Heading?,
    ) : ChatRow {
        override val key get() = line.id
    }

    data class Day(
        override val key: String,
        val heading: ChatLine.Heading,
    ) : ChatRow

    data object Unread : ChatRow {
        override val key get() = "unread"
    }

    /** Messages are missing between the one above and the ones below. */
    data object Gap : ChatRow {
        override val key get() = "gap"
    }

    /** The end of what is loaded: more is there. */
    data class Older(
        val hasFailed: Boolean,
    ) : ChatRow {
        override val key get() = "older"
    }

    /** The beginning of the chat. */
    data object Intro : ChatRow {
        override val key get() = "intro"
    }
}

/**
 * Turns a chat into rows, the newest first, because the list grows upwards.
 *
 * It remembers the rows it made, so that a new message leaves all the others as they are.
 */
class ChatRows(
    private val site: String,
    private val zone: TimeZone = TimeZone.currentSystemDefault(),
) {
    private var made: Map<String, ChatRow.Message> = emptyMap()

    fun of(
        thread: ChatThreadState,
        unread: String?,
    ): ImmutableList<ChatRow> {
        val next = HashMap<String, ChatRow.Message>(thread.lines.size * 2)
        val rows = ArrayList<ChatRow>(thread.lines.size + 8)
        rows +=
            when {
                thread.olderFailed -> ChatRow.Older(hasFailed = true)
                thread.hasOlder -> ChatRow.Older(hasFailed = false)
                else -> ChatRow.Intro
            }
        thread.island?.let { island ->
            rows += message(island, thread, island.heading, next)
            rows += ChatRow.Gap
        }
        var day: ChatLine.Heading? = null
        for (line in thread.lines) {
            line.heading?.let {
                day = it
                rows +=
                    ChatRow.Day(
                        "day " +
                            line.message.createdAt
                                .toLocalDateTime(zone)
                                .date,
                        it,
                    )
            }
            if (line.id == unread) rows += ChatRow.Unread
            rows += message(line, thread, day, next)
        }
        made = next
        return rows.asReversed().toImmutableList()
    }

    private fun message(
        line: ChatLine,
        thread: ChatThreadState,
        day: ChatLine.Heading?,
        next: MutableMap<String, ChatRow.Message>,
    ): ChatRow.Message {
        val author = if (line.isMine) null else thread.author(line.message)
        val old = made[line.id]
        val row =
            if (old != null && old.line == line && old.author == author && old.day == day) {
                old
            } else {
                val content =
                    old?.content?.takeIf {
                        old.line.message.body == line.message.body &&
                            old.line.message.game == line.message.game &&
                            old.line.message.image == line.message.image
                    }
                ChatRow.Message(
                    line,
                    content ?: ChatContent.of(line.message, site, parsePage = ::parsePage),
                    author,
                    day,
                )
            }
        next[line.id] = row
        return row
    }

    private fun parsePage(url: String): PastedPage? =
        when (val link = AppLink.parse(url, site)) {
            is AppLink.Profile -> if (link.section == null) PastedPage.Profile(link.handle) else null
            is AppLink.Thread -> if (link.message == null) PastedPage.Post(link.post) else null
            else -> null
        }
}
