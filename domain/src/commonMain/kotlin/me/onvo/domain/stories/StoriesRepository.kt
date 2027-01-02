package me.onvo.domain.stories

import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult

/**
 * The stories of this session. Home, profiles and the viewer share it, and nothing else changes a
 * story. A private answer to a story is a direct message, see the chats.
 */
interface StoriesRepository {
    val tray: StateFlow<StoryTray>

    enum class Reason {
        /** A place that shows stories came on screen. A fresh answer is good enough. */
        Appeared,

        /** Pulled down, published, deleted, followed or blocked. */
        Changed,
    }

    suspend fun refresh(reason: Reason = Reason.Appeared)

    fun peek(id: String): Story?

    fun observe(id: String): Flow<Story?>

    /**
     * The story to begin with, and everything that plays with it.
     *
     * @param order what a row wants to play, see [StoryRings.order]. Null is everything of the
     * person behind this story, beginning with [id]. Empty is the same, beginning with the first
     * story that was not seen.
     */
    suspend fun open(
        id: String,
        order: List<String>? = null,
    ): AppResult<StoryOpening, AppError>

    /** While a viewer is open the tray does not move. It catches up when the last one closes. */
    fun startWatching(viewer: String)

    fun stopWatching(viewer: String)

    /**
     * Marks the story as seen, and tells the server about it once.
     *
     * @param tells false for a guest, whom the server does not count.
     */
    fun saw(
        id: String,
        tells: Boolean = true,
    )

    /** Shows at once, sends one request at a time, the last tap wins. */
    fun setLiked(
        id: String,
        liked: Boolean,
    )

    /** A like of a story or a comment that was taken back. */
    val failures: SharedFlow<AppError>

    /** Null takes the caption away. */
    suspend fun setCaption(
        id: String,
        caption: String?,
    ): EmptyResult<AppError>

    suspend fun delete(id: String): EmptyResult<AppError>

    // The people behind the own story. Empty for the stories of others.

    suspend fun viewers(id: String): AppResult<ImmutableList<StoryViewer>, AppError>

    suspend fun likers(id: String): AppResult<ImmutableList<StoryViewer>, AppError>

    // Comments

    /** The oldest first, each with its answers. */
    suspend fun comments(id: String): AppResult<ImmutableList<StoryComment>, AppError>

    /** @param parentId a top-level comment on the story. [replyToId] names a nested reply being answered. */
    suspend fun comment(
        id: String,
        body: String,
        parentId: String? = null,
        replyToId: String? = null,
        isAnonymous: Boolean = false,
    ): AppResult<StoryComment, AppError>

    suspend fun deleteComment(commentId: String): EmptyResult<AppError>

    suspend fun setCommentLiked(
        commentId: String,
        liked: Boolean,
    ): EmptyResult<AppError>

    // Publishing

    val publishing: StateFlow<StoryPublishing>

    /** Goes on when the composer is closed. */
    suspend fun publish(
        parcel: StoryParcel,
        me: String?,
    ): StoryPublishResult
}
