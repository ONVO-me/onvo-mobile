package me.onvo.feature.player.chat

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import me.onvo.core.format.clippedTo
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.RoomChatMessage
import me.onvo.play.contract.RoomChatTarget
import me.onvo.play.contract.RoomSnapshot

/** One message as the log shows it. */
data class ChatEntry(
    /** Stays the same when the room confirms an own message. */
    val id: String,
    val message: RoomChatMessage,
    val sentAtMillis: Long,
    val isMine: Boolean,
    /** Kept with the message, because the sender may leave. */
    val senderName: String,
    /** Where it is shown. A private message belongs to the other player in both directions. */
    val conversation: RoomChatTarget,
    /** Sent, but the room has not returned it yet. */
    val isPending: Boolean = false,
    /** Holds the message of the room itself. The room's copy and its receipt come in any order. */
    internal val isConfirmed: Boolean = true,
)

/** What the message field can do right now. */
enum class ChatAvailability { Ready, Muted, Reconnecting, ReadOnly, Off }

data class RoomChatState(
    val entries: ImmutableList<ChatEntry> = persistentListOf(),
    val unreadTargets: ImmutableSet<RoomChatTarget> = persistentSetOf(),
    val unread: Int = 0,
    /** Newest messages of others for the lines over the game. Never private ones: others may see the screen. */
    val floating: ImmutableList<ChatEntry> = persistentListOf(),
    /** In order: the room, the own group, then every player who can be written to. */
    val conversations: ImmutableList<RoomChatTarget> = persistentListOf(),
    val availability: ChatAvailability = ChatAvailability.Off,
    /** Players whose messages this player does not want to see. Forgotten with the room. */
    val hiddenSeats: ImmutableSet<String> = persistentSetOf(),
    /** Players whose account this player blocked. The chat cannot show them again, only unblocking can. */
    val blockedSeats: ImmutableSet<String> = persistentSetOf(),
    /** Where the next message goes. */
    val target: RoomChatTarget = RoomChatTarget.Room,
    /**
     * The unsent message. It survives closing the sheet, but never moves to other readers: words
     * for one person must not end up in the room.
     */
    val draft: String = "",
) {
    /** The messages of one conversation, without hidden players. */
    fun messages(conversation: RoomChatTarget = target): List<ChatEntry> =
        entries.filter { it.conversation == conversation && !isHidden(it) }

    /** Who reads a quick reply: everybody, or the own group in games that only have groups. */
    val quickTarget: RoomChatTarget?
        get() = conversations.firstOrNull { it !is RoomChatTarget.Direct }

    internal fun isHidden(entry: ChatEntry) = !entry.isMine && (entry.message.from in hiddenSeats || entry.message.from in blockedSeats)
}

/**
 * The room's chat. Messages live only as long as the room, on every device.
 *
 * There are no threads: the room, the own group and every other player are separate conversations
 * inside one log. It belongs to one thread, the main thread of the app.
 *
 * @param deliver sends a message and throws the room's refusal.
 */
class RoomChatModel(
    private val deliver: suspend (text: String, target: RoomChatTarget) -> Unit,
    private val now: () -> Long,
    private val wait: suspend (Duration) -> Unit = { delay(it) },
) {
    private val current = MutableStateFlow(RoomChatState())
    val state: StateFlow<RoomChatState> = current.asStateFlow()

    private val unreadCounts = mutableMapOf<RoomChatTarget, Int>()
    private var boundary: Boundary? = null
    private var nextSendAt = Long.MIN_VALUE
    private var lastLocalId = 0

    /** The chat is on screen, so new messages count as read. */
    var isVisible: Boolean = false
        set(value) {
            field = value
            if (!value) return
            clearFloating()
            markSeen()
        }

    fun setTarget(target: RoomChatTarget) {
        if (target == current.value.target) return
        change { copy(target = target, draft = "") }
        markSeen()
    }

    fun setDraft(text: String) = change { copy(draft = clipped(text)) }

    // Receiving

    fun receive(
        message: RoomChatMessage,
        isMine: Boolean,
        senderName: String,
    ) {
        val target = message.target
        val conversation = if (target is RoomChatTarget.Direct && !isMine) RoomChatTarget.Direct(message.from) else target
        if (conversation !in current.value.conversations) return
        if (isMine && confirm(message, conversation)) return
        val entry = ChatEntry(message.id, message, now(), isMine, senderName, conversation)
        append(entry)
        val state = current.value
        if (isMine || state.isHidden(entry) || (isVisible && state.target == conversation)) return
        unreadCounts[conversation] = (unreadCounts[conversation] ?: 0) + 1
        publishUnread()
        if (conversation is RoomChatTarget.Direct) return
        change { copy(floating = (floating + entry).takeLast(MAX_FLOATING).toImmutableList()) }
    }

    fun dismissFloating(id: String) = change { copy(floating = floating.filter { it.id != id }.toImmutableList()) }

    /** Lines nobody could see are old news once the game is in view again. */
    fun clearFloating() = change { copy(floating = persistentListOf()) }

    /** The room returns every message to its sender. The waiting copy becomes the real one. */
    private fun confirm(
        message: RoomChatMessage,
        conversation: RoomChatTarget,
    ): Boolean {
        val waiting =
            current.value.entries.firstOrNull {
                !it.isConfirmed && it.conversation == conversation && it.message.text == message.text
            } ?: return false
        replace(waiting.id) { copy(message = message, isPending = false, isConfirmed = true) }
        return true
    }

    private fun append(entry: ChatEntry) = change { copy(entries = (entries + entry).takeLast(MAX_ENTRIES).toImmutableList()) }

    private fun replace(
        id: String,
        edit: ChatEntry.() -> ChatEntry,
    ) = change { copy(entries = entries.map { if (it.id == id) it.edit() else it }.toImmutableList()) }

    // Sending

    /** Shows the message at once and removes it again when the room refuses it. */
    suspend fun send(
        text: String,
        conversation: RoomChatTarget = current.value.target,
    ) {
        val words = clipped(text.trim())
        val room = boundary
        if (words.isEmpty() || room == null || current.value.availability != ChatAvailability.Ready) return
        val id = "local-${++lastLocalId}"
        append(
            ChatEntry(
                id = id,
                message = RoomChatMessage(id, room.me, words, conversation),
                sentAtMillis = now(),
                isMine = true,
                senderName = "",
                conversation = conversation,
                isPending = true,
                isConfirmed = false,
            ),
        )
        var isSent = false
        try {
            waitForTurn()
            // The room or the group changed while this one waited.
            if (boundary != room) throw PlayError.sessionChanged
            deliver(words, conversation)
            isSent = true
        } finally {
            if (isSent) {
                replace(id) { copy(isPending = false) }
            } else {
                change { copy(entries = entries.filter { it.id != id || it.isConfirmed }.toImmutableList()) }
            }
        }
    }

    /** Two quick messages both arrive: the second waits instead of being refused. */
    private suspend fun waitForTurn() {
        val time = now()
        val start = maxOf(time, nextSendAt)
        nextSendAt = start + SEND_INTERVAL_MILLIS
        if (start > time) wait((start - time).milliseconds)
    }

    // Following the room

    /** Follows what this seat may do now, for example after a group change. */
    fun update(room: RoomSnapshot?) {
        if (room == null) return reset()
        val audience = Boundary(room)
        if (audience != boundary) {
            // Nobody may read on in a group they left, so a new audience starts empty.
            reset()
            boundary = audience
        }
        val blocked = current.value.blockedSeats
        val conversations = conversations(room).filterNot { it is RoomChatTarget.Direct && it.seat in blocked }
        change { copy(conversations = conversations.toImmutableList(), availability = availability(room, conversations.isNotEmpty())) }
        if (current.value.target !in conversations) setTarget(conversations.firstOrNull() ?: RoomChatTarget.Room)
        if (unreadCounts.keys.retainAll(conversations.toSet())) publishUnread()
    }

    fun reset() {
        unreadCounts.clear()
        boundary = null
        // Who is blocked belongs to the player and not to the room.
        current.value = RoomChatState(blockedSeats = current.value.blockedSeats)
    }

    // Hiding a player

    fun setHidden(
        seat: String,
        isHidden: Boolean,
    ) {
        change { copy(hiddenSeats = (if (isHidden) hiddenSeats + seat else hiddenSeats - seat).toImmutableSet()) }
        if (!isHidden) return
        change { copy(floating = floating.filter { it.message.from != seat }.toImmutableList()) }
        unreadCounts.remove(RoomChatTarget.Direct(seat))
        publishUnread()
    }

    /** The accounts behind the seats arrive after the first messages, so this also cleans up. */
    fun setBlocked(
        seats: Set<String>,
        room: RoomSnapshot?,
    ) {
        if (seats == current.value.blockedSeats) return
        val added = seats - current.value.blockedSeats
        change {
            copy(
                blockedSeats = seats.toImmutableSet(),
                floating = floating.filter { it.message.from !in seats }.toImmutableList(),
            )
        }
        if (added.isNotEmpty()) {
            var changed = false
            for ((conversation, count) in unreadCounts.toMap()) {
                val blockedCount = current.value.entries.count { !it.isMine && it.conversation == conversation && it.message.from in added }
                if (blockedCount > 0) {
                    val next = (count - blockedCount).coerceAtLeast(0)
                    if (next == 0) unreadCounts.remove(conversation) else unreadCounts[conversation] = next
                    changed = true
                }
            }
            if (changed) publishUnread()
        }
        if (room != null) update(room)
    }

    // Unread

    private fun markSeen() {
        if (isVisible && unreadCounts.remove(current.value.target) != null) publishUnread()
    }

    private fun publishUnread() = change { copy(unreadTargets = unreadCounts.keys.toImmutableSet(), unread = unreadCounts.values.sum()) }

    /** Equal states are dropped by the flow, so a busy world does not redraw the chat. */
    private fun change(edit: RoomChatState.() -> RoomChatState) {
        current.value = current.value.edit()
    }

    /** Everything that decides who can read along. */
    private data class Boundary(
        val room: String,
        val me: String,
        val scope: String?,
        val roomChat: Boolean,
        val groupChat: Boolean,
        val direct: Boolean,
    ) {
        constructor(room: RoomSnapshot) : this(
            room = room.id,
            me = room.selfID,
            scope = room.audience.scope,
            roomChat = room.audience.roomChat,
            groupChat = room.audience.groupChat,
            direct = room.audience.direct,
        )
    }

    companion object {
        /** Counted in UTF-16 like the service counts, where one emoji can take several units. */
        const val MAX_LENGTH = 300
        private const val MAX_ENTRIES = 100
        private const val MAX_FLOATING = 3

        /** The room refuses a second message within half a second. */
        private const val SEND_INTERVAL_MILLIS = 500L

        /** As much as fits, without cutting a character in half. */
        fun clipped(text: String): String = text.clippedTo(MAX_LENGTH)

        fun conversations(room: RoomSnapshot): List<RoomChatTarget> = buildList {
            val audience = room.audience
            if (audience.roomChat) add(RoomChatTarget.Room)
            if (audience.groupChat) add(RoomChatTarget.Group)
            if (audience.direct) {
                room.members
                    .filter { it.connected && !it.spectator && it.id != room.selfID }
                    .forEach { add(RoomChatTarget.Direct(it.id)) }
            }
        }

        private fun availability(
            room: RoomSnapshot,
            hasConversation: Boolean,
        ): ChatAvailability = when {
            hasConversation && room.audience.canChat && room.status == RoomSnapshot.Status.Connected -> ChatAvailability.Ready
            room.me?.textMuted == true -> ChatAvailability.Muted
            room.status == RoomSnapshot.Status.Reconnecting -> ChatAvailability.Reconnecting
            hasConversation -> ChatAvailability.ReadOnly
            else -> ChatAvailability.Off
        }
    }
}
