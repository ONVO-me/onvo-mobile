package me.onvo.feature.stories.sheets

import androidx.compose.runtime.Immutable
import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.state.LoadState
import me.onvo.core.state.value
import me.onvo.domain.people.Author
import me.onvo.domain.stories.StoryComment

/** A comment that the server does not have yet. */
@Immutable
data class PendingComment(
    val id: Long,
    val body: String,
    val parentId: String?,
    val isAnonymous: Boolean,
    val madeAt: Instant,
    val hasFailed: Boolean = false,
    val replyToId: String? = null,
)

enum class CommentProblem {
    /** The comment that was answered is gone. */
    ParentGone,
    TooFast,
}

/** The comments below one story, the field under them, and what is still on its way. */
@Immutable
data class CommentsState(
    val me: Author? = null,
    val comments: LoadState<ImmutableList<StoryComment>> = LoadState.Idle,
    val pending: PersistentList<PendingComment> = persistentListOf(),
    /** The story has ended. Nothing can be added any more. */
    val isClosed: Boolean = false,
    val problem: CommentProblem? = null,
    val draft: String = "",
    val target: StoryComment? = null,
    /** Every visit starts with the own name. */
    val isAnonymous: Boolean = false,
    val blocked: Set<String> = emptySet(),
) {
    val rows: ImmutableList<StoryComment>
        get() =
            comments.value
                .orEmpty()
                .filter { it.author.id !in blocked }
                .map { row -> row.copy(replies = row.replies.filter { it.author.id !in blocked }.toImmutableList()) }
                .toImmutableList()
    val count: Int get() = rows.sumOf { 1 + it.replies.size }
    val left: Int get() = StoryComment.MAX_LENGTH - draft.trim().length
    val canSend: Boolean get() = !isClosed && draft.isNotBlank() && left >= 0

    fun pending(below: String?): List<PendingComment> = pending.filter { it.parentId == below }
}

sealed interface CommentsIntent {
    data object Load : CommentsIntent

    /** Comments have no live updates, so an open sheet looks now and then. */
    data object Look : CommentsIntent

    data class Write(
        val text: String,
    ) : CommentsIntent

    /** Null writes a comment on the story itself. */
    data class Answer(
        val comment: StoryComment?,
    ) : CommentsIntent

    data class SetAnonymous(
        val isAnonymous: Boolean,
    ) : CommentsIntent

    data object Send : CommentsIntent

    data class Retry(
        val id: Long,
    ) : CommentsIntent

    data class Discard(
        val id: Long,
    ) : CommentsIntent

    data class ToggleLike(
        val comment: StoryComment,
    ) : CommentsIntent

    data class Delete(
        val comment: StoryComment,
    ) : CommentsIntent
}

sealed interface CommentsEffect {
    data object LikeFailed : CommentsEffect

    data object DeleteFailed : CommentsEffect
}
