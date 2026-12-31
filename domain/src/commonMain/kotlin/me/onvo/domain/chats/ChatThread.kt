package me.onvo.domain.chats

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.people.Author

/**
 * One open chat: its messages, who is in it, and whether the viewer may write.
 *
 * Get it with [ChatsRepository.open]. It follows the live connection and the outbox by itself for
 * as long as the scope it was opened in, so a view model only shows [state] and passes on what
 * the person does. Everything here is meant for the main thread.
 */
interface ChatThread {
    val chat: ChatID
    val state: StateFlow<ChatThreadState>

    /** Something to say once. */
    val notices: Flow<ChatNotice>

    /**
     * Shows the saved copy at once and reads the chat after it. Then it goes to the message that
     * was asked for with [ChatsRepository.openAt]. Call it on every way back to the screen too.
     */
    suspend fun load()

    /** Reads the newest messages again. */
    suspend fun refresh()

    /** Goes further back. Call it again after a failure. */
    suspend fun loadOlder()

    /** Goes to a message and lights it up (see [ChatThreadState.spot]), loading it when it is further up. */
    suspend fun show(messageId: String)

    /** Shows the message at once and sends it as soon as possible. */
    fun send(draft: ChatDraft)

    /** Tries a failed or waiting message again, now. */
    fun retry(line: ChatLine)

    /** Drops a message that did not go out, and returns it, for a composer that goes on with it. */
    fun discard(line: ChatLine): OutboxMessage?

    /**
     * Shows the change at once and takes it back when the server refuses it.
     *
     * @return whether it was accepted.
     */
    suspend fun change(
        line: ChatLine,
        change: ChatChange,
    ): Boolean

    /**
     * Tells the other side what was read. They see it, so call it only while [ChatThreadState.unread]
     * is on screen, with that ID.
     */
    suspend fun markRead(messageId: String): Boolean

    /** A line came on the screen by itself, which can answer an unread mention. */
    fun appeared(line: ChatLine)

    suspend fun setMuted(muted: Boolean)

    suspend fun setLook(
        theme: String?,
        photo: ChatPhotoUpload? = null,
    ): AppResult<ChatDress, AppError> = AppResult.failure(AppError.Unknown())

    /** Accepts a DM request (`POST dms/{user}/accept`) so it becomes a regular chat. */
    suspend fun accept(): EmptyResult<AppError> = AppResult.failure(AppError.Unknown())

    /** What a profile says about the other person of a direct chat. */
    fun know(
        person: Author,
        isBlocked: Boolean,
        isGone: Boolean,
    )
}

sealed interface ChatChange {
    /** The same emoji again takes the reaction away. */
    data class React(
        val emoji: String?,
    ) : ChatChange

    data class Edit(
        val text: String,
    ) : ChatChange

    data object Unsend : ChatChange
}

enum class ChatNotice {
    /** The change was taken back. */
    ActionFailed,

    /** The message somebody wanted to see is gone. */
    Unavailable,
    NetworkError,
}

data class ChatThreadState(
    val chat: ChatID,
    val viewer: String? = null,
    val phase: Phase = Phase.Loading,
    /** Why the newest messages could not be read. What is on screen may be old then. */
    val error: AppError? = null,
    /** Oldest first. */
    val lines: ImmutableList<ChatLine> = persistentListOf(),
    /** A message far above the loaded ones, shown alone with a gap below it. */
    val island: ChatLine? = null,
    val hasOlder: Boolean = false,
    val isLoadingOlder: Boolean = false,
    val olderFailed: Boolean = false,
    /** The other person of a direct chat. Null until somebody knows. */
    val person: Author? = null,
    val group: ChatGroup? = null,
    val isMuted: Boolean = false,
    val theme: String? = null,
    val background: ChatBackground? = null,
    val isRequest: Boolean = false,
    val images: ImageAccess? = null,
    val quota: ImageQuota? = null,
    /** The viewer blocked the other person. */
    val isBlocked: Boolean = false,
    /** Null also while nothing is known yet. Then the composer stays, and sending waits. */
    val lock: ChatLock? = null,
    /** Whether [lock] is an answer. */
    val isKnown: Boolean = false,
    /** An unread message that names the viewer and was not on the screen yet. */
    val mention: String? = null,
    /** The newest message from others that the viewer has not seen yet. */
    val unread: String? = null,
    /** Where to scroll to, with a short highlight. */
    val spot: Spot? = null,
) {
    enum class Phase {
        Loading,
        Ready,

        /** Nothing saved and nothing loaded. */
        Failed,

        /** The viewer is not in this group any more. */
        Gone,
    }

    /** [number] differs each time, also for the same line. */
    data class Spot(
        val line: String,
        val number: Int,
    )

    val name: String get() = person?.name ?: group?.name.orEmpty()

    /** Replies, reactions and edits need an open chat. */
    val isOpen: Boolean get() = isKnown && lock == null
    val isOwner: Boolean get() = group != null && group.ownerId == viewer

    /** The people a name can stand for: everybody else in the group, or the other person. */
    val others: List<Author> get() = group?.members?.filter { it.id != viewer } ?: listOfNotNull(person)

    /** Whose names are links. */
    val present: Set<String>
        get() = (group?.members ?: others).mapTo(HashSet()) { it.id }.apply { viewer?.let(::add) }

    fun author(message: ChatMessage): Author? = message.author ?: group?.members?.firstOrNull { it.id == message.senderId }
        ?: person.takeUnless { chat.isGroup || message.senderId != it?.id }

    fun line(messageId: String): ChatLine? =
        island?.takeIf { it.message.id == messageId } ?: lines.firstOrNull { it.message.id == messageId }

    /** How many messages from others came after this line. */
    fun newerThan(lineId: String?): Int {
        val index = lines.indexOfFirst { it.id == lineId }
        return if (index < 0) 0 else lines.drop(index + 1).count { !it.isMine && !it.message.removed }
    }
}
