package me.onvo.domain.chats

import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import me.onvo.core.error.AppError
import me.onvo.core.error.isOffline
import me.onvo.core.error.retryAfter
import me.onvo.core.error.status
import me.onvo.core.text.trimmedTo
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind

/**
 * A message on its way. Everything that goes into the request is fixed when it is made, so every
 * attempt sends the same body under the same ID, and the server recognizes a repetition.
 */
data class OutboxMessage(
    /** The key the server recognizes a repetition by. */
    val id: String,
    val chat: ChatID,
    val body: String?,
    val game: GameRef?,
    val reply: ChatQuote?,
    val picture: QueuedPicture? = null,
    val createdAt: Instant,
    val state: State = State.Sending,
    val attempts: Int = 0,
) {
    enum class Failure {
        /** Privacy settings or a block refuse it. */
        NotAllowed,

        /** The text holds words the server does not take. */
        Rejected,
        ReplyGone,
        RoomClosed,
        Other,
    }

    sealed interface State {
        data object Sending : State

        /** No connection. It goes out by itself later. */
        data object Waiting : State

        data class Failed(
            val why: Failure,
        ) : State

        data object Sent : State
    }

    sealed interface Next {
        data class Retry(
            val after: Duration,
        ) : Next

        data class Fail(
            val why: Failure,
        ) : Next
    }

    /** What to do after a failed attempt. [attempts] counts it already. */
    fun next(error: AppError): Next {
        val isRoom = game?.kind == GameShareKind.Room
        val status = error.status
        return when {
            error.isOffline || error is AppError.Network.ServerError -> Next.Retry(minOf(30, 1 shl attempts.coerceIn(1, 5)).seconds)
            // The session is being renewed. Signing out deletes the outbox.
            status == 401 -> Next.Retry(30.seconds)
            status == 429 -> Next.Retry(error.retryAfter?.coerceIn(1.seconds, 10.minutes) ?: 10.seconds)
            status == 403 -> Next.Fail(Failure.NotAllowed)
            isRoom && (status == 404 || status == 409) -> Next.Fail(Failure.RoomClosed)
            status == 404 && game == null && reply != null -> Next.Fail(Failure.ReplyGone)
            status == 422 -> Next.Fail(Failure.Rejected)
            else -> Next.Fail(Failure.Other)
        }
    }

    companion object {
        /** A new message with an ID of its own. Outer white space goes, and too long a text is cut. */
        @OptIn(ExperimentalUuidApi::class)
        fun to(
            chat: ChatID,
            body: String? = null,
            game: GameRef? = null,
            reply: ChatQuote? = null,
            picture: QueuedPicture? = null,
            id: String = Uuid.random().toString(),
            createdAt: Instant = Clock.System.now(),
        ): OutboxMessage = OutboxMessage(
            id = id,
            chat = chat,
            body = body.orEmpty().trimmedTo(ChatMessage.MAX_LENGTH).ifEmpty { null },
            game = game,
            reply = reply,
            picture = picture,
            createdAt = createdAt,
        )
    }
}

/** A message in the outbox, with what this device knows about it. */
data class OutboxEntry(
    val message: OutboxMessage,
    /**
     * The time of the newest message in the chat when this one was written, by the server's
     * clock. Anything older can not be this message.
     */
    val after: Instant? = null,
    /** Set once the message was accepted. */
    val serverId: String? = null,
    /** "Try again" starts the time limit over. */
    val retriedAt: Instant? = null,
    // Changes to a message that only exists here.
    val reaction: String? = null,
    val editedAt: Instant? = null,
    val isRemoved: Boolean = false,
) {
    val id: String get() = message.id
    val chat: ChatID get() = message.chat

    /**
     * The server took the message and dropped it, because the other side blocked the viewer. It
     * looks like any other sent message, and nothing in the app may tell the difference.
     */
    val isOnlyHere: Boolean get() = serverId == NOWHERE

    val isOpen: Boolean get() = message.state == OutboxMessage.State.Sending || message.state == OutboxMessage.State.Waiting

    /** The server may have this message although the answer got lost. */
    fun matches(other: ChatMessage): Boolean {
        if (other.removed || other.body.orEmpty() != message.body.orEmpty()) return false
        val theirs = other.game
        val ours = message.game
        if (theirs?.id != ours?.id || theirs?.kind != ours?.kind || theirs?.room != ours?.room || theirs?.link != ours?.link) return false
        if ((other.image == null) != (message.picture == null)) return false
        // The quote disappears when its original is unsent.
        val quoted = other.reply?.id
        if (quoted != null && quoted != message.reply?.id) return false
        return after == null || other.createdAt > after
    }

    companion object {
        /** The server answers this instead of an ID when it dropped the message without saying so. */
        const val NOWHERE = "0"
    }
}

/** An unfinished message. */
data class ChatDraft(
    val text: String = "",
    val reply: ChatQuote? = null,
    val game: GameRef? = null,
    val pictures: List<QueuedPicture> = emptyList(),
) {
    val isEmpty: Boolean get() = reply == null && game == null && pictures.isEmpty() && text.isBlank()
}
