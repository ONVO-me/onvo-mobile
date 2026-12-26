package me.onvo.domain.chats

import kotlin.time.Instant
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.flow.StateFlow
import me.onvo.core.error.AppError
import me.onvo.core.result.EmptyResult

/**
 * Messages on their way, and unfinished text. Both survive a bad network, leaving the screen and
 * the end of the process, and belong to one account.
 *
 * Messages of one chat go out one after the other, in the order they were written. A repeated
 * attempt carries the same ID, so nothing arrives twice.
 *
 *     outbox.enqueue(OutboxMessage.to(chat, text))    // a chat: keeps trying for a day
 *     outbox.deliver(OutboxMessage.to(chat, text))    // a share sheet: 20 seconds
 */
interface ChatOutbox {
    val state: StateFlow<OutboxState>

    /** Resolves when drafts and waiting messages of the last start are there. */
    suspend fun ready()

    /** Shows the message at once and sends it as soon as possible. [after] is the time of the newest message in the chat. */
    fun enqueue(
        message: OutboxMessage,
        after: Instant? = null,
    )

    /** Repeats the message under the same ID. Without a quote that is gone it is a new message. */
    fun retry(id: String)

    fun discard(id: String)

    /** An empty draft removes it. */
    fun setDraft(
        chat: ChatID,
        draft: ChatDraft,
    )

    /**
     * Sends from a share sheet: tries for 20 seconds, then the caller shows the failure.
     *
     * Nothing is kept for later. When the person taps again with the same content, the message
     * goes out under the same ID, so two taps on a slow network never send twice.
     *
     * @param storyId answers this story in private. Text only.
     */
    suspend fun deliver(
        message: OutboxMessage,
        storyId: String? = null,
    ): EmptyResult<AppError>

    /** The person left the group or blocked the other side: nothing of the chat stays. */
    fun clear(chat: ChatID)

    /** The network is back, or the app is in front again. */
    fun resume()

    /** Resolves when no attempt is running, for the moments before the process may stop. */
    suspend fun idle()
}

data class OutboxState(
    val entries: List<OutboxEntry> = emptyList(),
    val drafts: PersistentMap<ChatID, ChatDraft> = persistentMapOf(),
) {
    fun entries(chat: ChatID): List<OutboxEntry> = entries.filter { it.chat == chat }

    /** What a row of the inbox says before anything else: a message that did not go out. */
    fun hasFailure(chat: ChatID): Boolean = entries.any { it.chat == chat && it.message.state is OutboxMessage.State.Failed }

    val isSending: Boolean get() = entries.any { it.message.state == OutboxMessage.State.Sending }

    fun holdsAnything(chat: ChatID): Boolean = chat in drafts || entries.any { it.chat == chat }
}
