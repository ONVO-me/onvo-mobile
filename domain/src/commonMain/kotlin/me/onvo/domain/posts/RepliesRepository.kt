package me.onvo.domain.posts

import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import me.onvo.core.error.AppError
import me.onvo.domain.people.Author

/** An answer on its way. It shows at once, dimmed, and turns into the stored reply. */
data class PendingReply(
    val id: String,
    val postId: String,
    /** The message it answers: the post itself or a reply. */
    val parentId: String,
    val body: String,
    /** Who it will come from, or the guest. */
    val author: Author,
    val writtenAt: Instant,
    val state: State = State.Waiting,
) {
    sealed interface State {
        data object Waiting : State

        data object Sending : State

        /** @property retryAt the earliest moment for another attempt. */
        data class Failed(
            val error: AppError,
            val retryAt: Instant? = null,
        ) : State
    }

    val isAnonymous: Boolean get() = author.isGuest
    val hasFailed: Boolean get() = state is State.Failed
}

/** Text somebody began to write below a post. */
data class ReplyDraft(
    val text: String = "",
    /** The reply it answers. Null for the post itself. */
    val target: Post? = null,
) {
    val isEmpty: Boolean get() = text.isBlank()
}

/**
 * Replies that are being written or sent. They outlive the screen of their thread, and what was
 * not sent when a session ends becomes a draft again.
 */
interface RepliesRepository {
    fun pending(postId: String): Flow<ImmutableList<PendingReply>>

    /**
     * Anonymous replies this person wrote in this session, by message id. They come back as the
     * guest's, so nothing else tells.
     */
    val ownGuestReplies: StateFlow<ImmutableSet<String>>

    /**
     * Sends one reply after the other, because the server allows few in a short time. A stored
     * reply is announced as [PostChange.Arrived].
     *
     * @param author the own account, or [Author.Guest] to stay anonymous. Only the owner of the
     * post learns who wrote it.
     */
    fun send(
        post: Post,
        body: String,
        author: Author,
        target: Post? = null,
    )

    fun retry(id: String)

    /** Gives the reply back, so its text can return to the field. */
    fun cancel(id: String): PendingReply?

    fun draft(postId: String): ReplyDraft

    fun keep(
        postId: String,
        draft: ReplyDraft,
    )
}
