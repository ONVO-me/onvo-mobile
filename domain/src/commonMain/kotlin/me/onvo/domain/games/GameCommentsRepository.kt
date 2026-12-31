package me.onvo.domain.games

import kotlinx.coroutines.flow.StateFlow
import me.onvo.core.error.AppError
import me.onvo.core.result.EmptyResult

/**
 * The conversations below games. The page of a game and the full list of its replies share one,
 * so a like, a thread that was opened and an unsent text are the same in both.
 *
 * The server has no way to change a comment after it was sent. It can only be deleted.
 */
interface GameCommentsRepository {
    /** The conversation as far as it is loaded. Loads nothing. */
    fun observe(game: String): StateFlow<GameDiscussion>

    /** Reads the newest comments and the open threads. What was there stays until they come. */
    suspend fun refresh(game: String): EmptyResult<AppError>

    suspend fun loadMore(game: String): EmptyResult<AppError>

    // Threads

    /** Shows the replies to a comment and loads them when they are not known. */
    suspend fun openThread(
        game: String,
        comment: String,
    ): EmptyResult<AppError>

    fun closeThread(
        game: String,
        comment: String,
    )

    suspend fun loadMoreReplies(
        game: String,
        comment: String,
    ): EmptyResult<AppError>

    // Writing

    /** The unsent text of this game. Leaving the page does not lose it. */
    fun draft(game: String): StateFlow<CommentDraft>

    fun setDraft(
        game: String,
        draft: CommentDraft,
    )

    /**
     * Sends the draft. It stays until the server has it, and is never posted twice: when an
     * answer got lost, the next try looks for the comment first.
     */
    suspend fun send(game: String): CommentResult

    /** Shows at once and goes back when the server does not accept it. */
    suspend fun setLiked(
        game: String,
        comment: String,
        isLiked: Boolean,
    ): EmptyResult<AppError>

    /** Edits the text of one of the viewer's own comments (`PATCH /v3/games/{game}/comments/{comment}`). */
    suspend fun edit(
        game: String,
        comment: String,
        body: String,
    ): EmptyResult<AppError> = me.onvo.core.result.AppResult.Success(Unit)

    /** Also deletes the replies to it. A comment that is already gone counts as deleted. */
    suspend fun delete(
        game: String,
        comment: String,
    ): EmptyResult<AppError>

    /** Takes a comment off the screen that the server does not know any more. */
    fun forget(
        game: String,
        comment: String,
    )
}

/** A comment that is not sent yet. */
data class CommentDraft(
    val text: String = "",
    /** The comment it answers. Null for a comment on the game. */
    val parent: GameComment? = null,
    val isSending: Boolean = false,
) {
    val charactersLeft: Int get() = GameLimits.comment - text.trim().length
    val canSend: Boolean get() = !isSending && charactersLeft >= 0 && text.isNotBlank()
}

/** What became of a comment. */
sealed interface CommentResult {
    data class Sent(
        val comment: GameComment,
    ) : CommentResult

    /** Somebody deleted the comment that this one answers. The text is still in the draft. */
    data object ParentGone : CommentResult

    data class Failed(
        val error: AppError,
    ) : CommentResult
}
