package me.onvo.feature.notifications.push

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.ChatsRepository
import me.onvo.domain.chats.OutboxMessage
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member

/** What the buttons of an alert do without opening the app. */
internal class AlertAnswers(
    private val session: SessionStore,
    private val chats: ChatsRepository,
    private val shade: AlertShade,
    /** The system lets a button work for a short time only. */
    private val patience: Duration = 20.seconds,
) {
    /**
     * Sends through the outbox. Without a network the message waits there and goes out later, so
     * only a refusal counts as a failure.
     */
    suspend fun reply(
        chat: ChatID,
        account: String?,
        text: String,
    ) {
        val tag = AlertTags.of(chat)
        if (!isStillHere(account)) return shade.cancel(listOf(tag))
        val message = OutboxMessage.to(chat, text)
        if (message.body == null) return shade.answered(tag, null, isSent = true)
        chats.outbox.ready()
        chats.outbox.enqueue(message)
        shade.answered(tag, message.body, isSent = true)
        val end =
            withTimeoutOrNull(patience) {
                chats.outbox.state
                    .map { state ->
                        state.entries
                            .firstOrNull { it.id == message.id }
                            ?.message
                            ?.state ?: OutboxMessage.State.Sent
                    }.first { it is OutboxMessage.State.Failed || it == OutboxMessage.State.Sent }
            }
        if (end is OutboxMessage.State.Failed) shade.answered(tag, null, isSent = false) else chats.markRead(chat)
    }

    suspend fun markRead(
        chat: ChatID,
        account: String?,
    ) {
        shade.cancel(listOf(AlertTags.of(chat)))
        if (isStillHere(account)) chats.markRead(chat)
    }

    private suspend fun isStillHere(account: String?): Boolean {
        val state = withTimeoutOrNull(patience) { session.state.first { it != SessionState.Launching } }
        val own = state?.member?.id ?: return false
        return account == null || account == own
    }
}
