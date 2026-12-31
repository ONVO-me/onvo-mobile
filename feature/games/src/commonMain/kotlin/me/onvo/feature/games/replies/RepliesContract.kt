package me.onvo.feature.games.replies

import androidx.compose.runtime.Immutable
import me.onvo.core.error.AppError
import me.onvo.domain.games.CommentDraft
import me.onvo.domain.games.GameComment
import me.onvo.domain.games.GameDiscussion
import me.onvo.domain.people.Author

/** The conversation below a game, on its page and in the full list. */
@Immutable
data class RepliesState(
    val discussion: GameDiscussion,
    val draft: CommentDraft = CommentDraft(),
    /** Null for a guest, who can read and nothing else. */
    val me: Author? = null,
    /** The username of the person who made the game. */
    val creator: String = "",
    /** The reader's own stars. They change here before the comments know it. */
    val vote: Int? = null,
    /** Why the text is still in the field. */
    val problem: ReplyProblem? = null,
    /** Non-null while editing an existing comment by the signed-in member. */
    val editing: GameComment? = null,
) {
    val isMember: Boolean get() = me != null
    val isEditing: Boolean get() = editing != null

    /** The server answered, or will not for now. */
    val hasAnswered: Boolean get() = discussion.comments.run { !isLoading && (isLoaded || error != null) }

    /** The stars next to a name. Those of the reader are as new as the page. */
    fun stars(comment: GameComment): Int? = if (comment.mine) vote else comment.stars

    fun isCreator(comment: GameComment): Boolean = creator.isNotEmpty() && comment.username.equals(creator, ignoreCase = true)
}

sealed interface ReplyProblem {
    /** Somebody deleted the comment this one answers. */
    data object ParentGone : ReplyProblem

    data class Failed(
        val error: AppError,
    ) : ReplyProblem
}

sealed interface RepliesIntent {
    data class Write(
        val text: String,
    ) : RepliesIntent

    /** Null answers the game again and not a comment. */
    data class ReplyTo(
        val comment: GameComment?,
    ) : RepliesIntent

    data class StartEdit(
        val comment: GameComment,
    ) : RepliesIntent

    data object StopEdit : RepliesIntent

    data object Send : RepliesIntent

    data class Like(
        val comment: GameComment,
    ) : RepliesIntent

    data class Delete(
        val comment: GameComment,
    ) : RepliesIntent

    /** The server does not know this comment any more. */
    data class Forget(
        val comment: GameComment,
    ) : RepliesIntent

    data class ToggleThread(
        val comment: GameComment,
    ) : RepliesIntent

    /** The next replies of an open thread, or the first ones after a failure. */
    data class MoreOfThread(
        val comment: GameComment,
    ) : RepliesIntent

    data object More : RepliesIntent

    data object Refresh : RepliesIntent
}

/** What happened outside of the place that was tapped. The screen puts it into words. */
sealed interface RepliesNotice {
    data object Sent : RepliesNotice

    /** The words are next to the text already, so this is only felt. */
    data object NotSent : RepliesNotice

    /** Somebody else deleted it. */
    data object Gone : RepliesNotice

    data class LikeFailed(
        val error: AppError,
    ) : RepliesNotice

    data class DeleteFailed(
        val error: AppError,
    ) : RepliesNotice
}
