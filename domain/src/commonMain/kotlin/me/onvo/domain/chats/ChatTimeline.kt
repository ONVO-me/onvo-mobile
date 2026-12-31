package me.onvo.domain.chats

import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.collections.immutable.toImmutableList
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime

/** One row of a chat: a message with its place in the conversation. */
data class ChatLine(
    /** Stays the same when the server's copy takes the place of the one in the outbox. */
    val id: String,
    val message: ChatMessage,
    val isMine: Boolean,
    /** The message in the outbox while it has no copy on the server. */
    val entry: String? = null,
    /** The first and the last message of a run by one person. */
    val startsRun: Boolean = true,
    val endsRun: Boolean = true,
    /** The day, above its first message. */
    val heading: Heading? = null,
    val delivery: Delivery? = null,
) {
    sealed interface Delivery {
        data object Sending : Delivery

        data object Waiting : Delivery

        data class Failed(
            val why: OutboxMessage.Failure,
        ) : Delivery

        data object Sent : Delivery

        data object Read : Delivery
    }

    sealed interface Heading {
        data object Today : Heading

        data object Yesterday : Heading

        /** A day of this year. */
        data class Weekday(
            val at: Instant,
        ) : Heading

        data class Date(
            val at: Instant,
        ) : Heading
    }

    val showsTime: Boolean get() = !message.removed && (endsRun || message.editedAt != null)

    /** Accepted messages can be answered, also one that exists only here. */
    val isSettled: Boolean get() =
        when (delivery) {
            Delivery.Sending, Delivery.Waiting, is Delivery.Failed -> false
            Delivery.Sent, Delivery.Read, null -> true
        }
}

/** Runs, day headings and delivery marks. */
object ChatTimeline {
    private val pause: Duration = 5.minutes

    /**
     * @param messages from the server, oldest first.
     * @param entries of the outbox, in the order they were written.
     * @param identities the ID a row had in the outbox, by the ID of its message.
     * @param viewer who reads. In a direct chat everything that is not from the other person is
     *   the viewer's, so it works before the account is known.
     */
    fun lines(
        messages: List<ChatMessage>,
        chat: ChatID,
        viewer: String?,
        entries: List<OutboxEntry> = emptyList(),
        identities: Map<String, String> = emptyMap(),
        members: List<ChatMention> = emptyList(),
        now: Instant = Clock.System.now(),
        zone: TimeZone = TimeZone.currentSystemDefault(),
    ): List<ChatLine> {
        val lines =
            messages.mapTo(ArrayList(messages.size + entries.size)) { message ->
                val isMine =
                    when (chat) {
                        is ChatID.Direct -> message.senderId != chat.userId
                        is ChatID.Group -> message.senderId == viewer
                    }
                ChatLine(id = identities[message.id] ?: ("m" + message.id), message = message, isMine = isMine)
            }
        add(entries, lines, identities, viewer.orEmpty(), members)
        group(lines, now, zone)
        val last = lines.lastOrNull()
        if (chat is ChatID.Direct && last != null && last.isMine && !last.message.removed && last.delivery == null) {
            lines[lines.lastIndex] = last.copy(delivery = if (last.message.isSeen) ChatLine.Delivery.Read else ChatLine.Delivery.Sent)
        }
        return lines
    }

    private fun add(
        entries: List<OutboxEntry>,
        lines: MutableList<ChatLine>,
        identities: Map<String, String>,
        viewer: String,
        members: List<ChatMention>,
    ) {
        if (entries.isEmpty()) return
        val ids = lines.mapTo(HashSet()) { it.message.id }
        val claimed = HashSet<String>()
        for (entry in entries) {
            if (entry.serverId != null && !entry.isOnlyHere && entry.serverId in ids) continue
            if (entry.serverId == null && entry.message.attempts > 0) {
                // The answer to an attempt got lost, but the message is already there.
                val arrived =
                    lines.firstOrNull {
                        it.isMine &&
                            it.entry == null &&
                            it.message.id !in identities &&
                            it.message.id !in claimed &&
                            entry.matches(it.message)
                    }
                if (arrived != null) {
                    claimed += arrived.message.id
                    continue
                }
            }
            // The clock of this phone may be behind the server's.
            val written = entry.message.createdAt
            val place =
                when {
                    entry.isOnlyHere -> lines.indexOfFirst { it.message.createdAt > written }.takeIf { it >= 0 } ?: lines.size
                    else -> lines.size
                }
            val date =
                lines
                    .getOrNull(place - 1)
                    ?.message
                    ?.createdAt
                    ?.let { maxOf(it, written) } ?: written
            // Reactions and edits need the ID of the server. A message that is only here has its own way.
            val accepted = entry.serverId.takeUnless { entry.isOnlyHere }
            lines.add(
                place,
                ChatLine(
                    id = entry.id,
                    message = entry.shown(accepted ?: entry.id, viewer, date, members),
                    isMine = true,
                    entry = if (accepted == null) entry.id else null,
                    delivery = delivery(entry),
                ),
            )
        }
    }

    /** The same row as the thread would show it. */
    private fun OutboxEntry.shown(
        id: String,
        viewer: String,
        date: Instant,
        members: List<ChatMention>,
    ): ChatMessage {
        val shown =
            ChatMessage(
                id = id,
                senderId = viewer,
                createdAt = date,
                body = message.body,
                game = message.game,
                image = message.picture?.let { ChatImage(width = it.width, height = it.height, localFile = it.file) },
                reply = message.reply,
                mentions = ChatText.tagged(message.body.orEmpty(), members).toImmutableList(),
                reactions = listOfNotNull(reaction?.let { ChatReaction(it, count = 1, mine = true) }).toImmutableList(),
                editedAt = editedAt,
            )
        return if (isRemoved) shown.unsent() else shown
    }

    /** Accepted messages have no mark of their own. Only the newest one of a chat gets one. */
    private fun delivery(entry: OutboxEntry): ChatLine.Delivery? = when (val state = entry.message.state) {
        OutboxMessage.State.Sending -> ChatLine.Delivery.Sending
        OutboxMessage.State.Waiting -> ChatLine.Delivery.Waiting
        is OutboxMessage.State.Failed -> ChatLine.Delivery.Failed(state.why)
        OutboxMessage.State.Sent -> null
    }

    private fun group(
        lines: MutableList<ChatLine>,
        now: Instant,
        zone: TimeZone,
    ) {
        val today = now.toLocalDateTime(zone).date
        val yesterday = today.minus(1, DateTimeUnit.DAY)
        var previousDay = today
        for (index in lines.indices) {
            val line = lines[index]
            val message = line.message
            val day = message.createdAt.toLocalDateTime(zone).date
            val previous = lines.getOrNull(index - 1)
            val isSameDay = previous != null && day == previousDay
            previousDay = day
            val heading =
                when {
                    isSameDay -> null
                    day == today -> ChatLine.Heading.Today
                    day == yesterday -> ChatLine.Heading.Yesterday
                    day.year == today.year -> ChatLine.Heading.Weekday(message.createdAt)
                    else -> ChatLine.Heading.Date(message.createdAt)
                }
            if (previous == null) {
                lines[index] = line.copy(heading = heading)
                continue
            }
            val gap = message.createdAt - previous.message.createdAt
            val continues =
                isSameDay &&
                    previous.message.senderId == message.senderId &&
                    previous.isMine == line.isMine &&
                    gap >= Duration.ZERO &&
                    gap < pause &&
                    !previous.message.removed &&
                    !message.removed &&
                    message.reply == null &&
                    !message.isStoryReply
            lines[index] = line.copy(heading = heading, startsRun = !continues)
            lines[index - 1] = previous.copy(endsRun = !continues)
        }
    }
}
