package me.onvo.feature.stories.sheets

import androidx.lifecycle.viewModelScope
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.error.isNotFound
import me.onvo.core.error.isTemporary
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.core.state.LoadState
import me.onvo.core.state.begin
import me.onvo.core.state.finish
import me.onvo.core.state.value
import me.onvo.domain.people.FollowsRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member
import me.onvo.domain.stories.StoriesRepository
import me.onvo.domain.stories.StoryComment
import me.onvo.mvi.MviViewModel

/** @param isClosed the story has ended. Its author can still read what people wrote. */
class CommentsViewModel(
    private val storyId: String,
    isClosed: Boolean,
    private val stories: StoriesRepository,
    session: SessionStore,
    follows: FollowsRepository,
    private val calendar: Clock = Clock.System,
) : MviViewModel<CommentsState, CommentsIntent, CommentsEffect>(CommentsState(isClosed = isClosed)) {
    private var sending: Job? = null
    private var lastId = 0L

    /** Likes on their way: what the server has, and what was tapped last. */
    private val pendingLikes = mutableMapOf<String, Like>()

    private class Like(
        var confirmed: Boolean,
        var wanted: Boolean,
    )

    init {
        viewModelScope.launch {
            session.state
                .map { it.member?.author }
                .distinctUntilChanged()
                .collect { update { copy(me = it) } }
        }
        viewModelScope.launch {
            follows.relationships
                .map { it.blocked }
                .distinctUntilChanged()
                .collect { update { copy(blocked = it) } }
        }
        onIntent(CommentsIntent.Load)
    }

    override fun onIntent(intent: CommentsIntent) {
        when (intent) {
            CommentsIntent.Load -> viewModelScope.launch { load() }
            CommentsIntent.Look -> if (!state.value.isClosed) viewModelScope.launch { load() }
            is CommentsIntent.Write -> update { copy(draft = intent.text, problem = if (intent.text.isEmpty()) problem else null) }
            is CommentsIntent.Answer -> update { copy(target = intent.comment) }
            is CommentsIntent.SetAnonymous -> update { copy(isAnonymous = intent.isAnonymous) }
            CommentsIntent.Send -> sendDraft()
            is CommentsIntent.Retry -> {
                edit(intent.id) { copy(hasFailed = false) }
                work()
            }
            is CommentsIntent.Discard -> discard(intent.id)
            is CommentsIntent.ToggleLike -> toggleLike(intent.comment)
            is CommentsIntent.Delete -> delete(intent.comment)
        }
    }

    // Reading

    private suspend fun load() {
        update { copy(comments = comments.begin()) }
        val answer = stories.comments(storyId)
        if (answer is AppResult.Success) return show(answer.value)
        val error = (answer as AppResult.Failure).error
        update { copy(isClosed = isClosed || error.isNotFound, comments = comments.finish(answer)) }
    }

    private fun show(rows: List<StoryComment>) {
        val sorted =
            rows.sortedBy { it.createdAt }.map { row ->
                row.copy(replies = row.replies.sortedBy { it.createdAt }.toImmutableList()).withOwnLikes()
            }
        update { copy(comments = LoadState.Loaded(sorted.toImmutableList())) }
    }

    /** A like that is still on its way wins over an answer that does not know it. */
    private fun StoryComment.withOwnLikes(): StoryComment = pendingLikes.entries.fold(this) { row, (id, like) -> row.with(id, like.wanted) }

    // Writing

    private fun sendDraft() {
        val now = state.value
        if (!now.canSend || now.me == null) return
        // Server keeps one nesting level; replying to a reply targets the parent thread with replyToId.
        val target = now.target
        val thread = target?.let { t -> now.rows.firstOrNull { it.id == t.id || it.replies.any { r -> r.id == t.id } } }
        val parentId = thread?.id ?: target?.id
        val replyToId = thread?.takeIf { it.id != target?.id }?.let { target?.id }
        val comment =
            PendingComment(
                id = ++lastId,
                body = now.draft.trim(),
                parentId = parentId,
                isAnonymous = now.isAnonymous,
                madeAt = calendar.now(),
                replyToId = replyToId,
            )
        update { copy(pending = pending.add(comment), draft = "", target = null, problem = null) }
        work()
    }

    /** One after the other, so that they stand in the order in which they were written. */
    private fun work() {
        if (sending?.isActive == true) return
        sending =
            viewModelScope.launch {
                while (!state.value.isClosed) deliver(state.value.pending.firstOrNull { !it.hasFailed } ?: break)
            }
    }

    private suspend fun deliver(comment: PendingComment) {
        when (val answer = stories.comment(storyId, comment.body, comment.parentId, comment.replyToId, comment.isAnonymous)) {
            is AppResult.Success -> {
                discard(comment.id)
                insert(answer.value, comment.parentId)
            }
            is AppResult.Failure -> refuse(comment, answer.error)
        }
    }

    private suspend fun refuse(
        comment: PendingComment,
        error: AppError,
    ) {
        when {
            error.isNotFound -> {
                update { copy(isClosed = true) }
                fail(comment)
            }
            error.status == 400 && comment.parentId != null -> {
                discard(comment.id)
                // The words stay, as a comment on the story itself.
                update {
                    copy(
                        draft = listOf(comment.body, draft).filter { it.isNotEmpty() }.joinToString("\n"),
                        target = null,
                        problem = CommentProblem.ParentGone,
                    )
                }
                load()
            }
            error is AppError.Network.RateLimited -> {
                fail(comment)
                update { copy(problem = CommentProblem.TooFast) }
            }
            error.isTemporary -> {
                // It may have arrived. Looking first keeps it from standing there twice.
                load()
                if (hasArrived(comment)) discard(comment.id) else fail(comment)
            }
            else -> fail(comment)
        }
    }

    private fun fail(comment: PendingComment) = edit(comment.id) { copy(hasFailed = true) }

    private fun edit(
        id: Long,
        change: PendingComment.() -> PendingComment,
    ) = update { copy(pending = pending.map { if (it.id == id) it.change() else it }.toPersistentList()) }

    private fun discard(id: Long) = update { copy(pending = pending.filterNot { it.id == id }.toPersistentList()) }

    private fun insert(
        saved: StoryComment,
        parentId: String?,
    ) = change { rows ->
        when {
            parentId != null && rows.any { it.id == parentId } ->
                rows.map { row ->
                    if (row.id != parentId ||
                        row.replies.any { it.id == saved.id }
                    ) {
                        row
                    } else {
                        row.copy(replies = (row.replies + saved).toImmutableList())
                    }
                }
            rows.any { it.id == saved.id } -> rows
            else -> rows + saved
        }
    }

    private fun change(edit: (List<StoryComment>) -> List<StoryComment>) =
        update { copy(comments = LoadState.Loaded(edit(comments.value.orEmpty()).toImmutableList())) }

    private fun hasArrived(comment: PendingComment): Boolean {
        val rows: ImmutableList<StoryComment> = state.value.comments.value ?: return false
        val place = if (comment.parentId == null) rows else rows.firstOrNull { it.id == comment.parentId }?.replies.orEmpty()
        // Clocks of phones and servers are never quite the same.
        val since = comment.madeAt - CLOCK_TOLERANCE
        return place.any {
            it.body == comment.body &&
                it.isAnonymous == comment.isAnonymous &&
                it.createdAt > since &&
                (it.isAnonymous || it.author.id == state.value.me?.id)
        }
    }

    // Deleting

    private fun delete(comment: StoryComment) {
        val before = state.value.comments.value ?: return
        val next =
            before
                .filterNot { it.id == comment.id }
                .map { row -> row.copy(replies = row.replies.filterNot { it.id == comment.id }.toImmutableList()) }
                .toImmutableList()
        update {
            copy(
                comments = LoadState.Loaded(next),
                target = target?.takeUnless { it.id == comment.id },
            )
        }
        viewModelScope.launch {
            val result = stories.deleteComment(comment.id)
            if (result is AppResult.Failure) {
                load()
                if (state.value.comments.value == null) update { copy(comments = LoadState.Loaded(before)) }
                send(CommentsEffect.DeleteFailed)
            }
        }
    }

    // Likes

    /** Shows at once, sends one request at a time, the last tap wins. */
    private fun toggleLike(comment: StoryComment) {
        val wanted = !comment.liked
        val running = pendingLikes[comment.id]
        val like = running ?: Like(confirmed = comment.liked, wanted = wanted).also { pendingLikes[comment.id] = it }
        like.wanted = wanted
        show(comment.id, wanted)
        if (running == null) viewModelScope.launch { settle(comment.id, like) }
    }

    private suspend fun settle(
        id: String,
        like: Like,
    ) {
        while (like.wanted != like.confirmed) {
            val sent = like.wanted
            val answer = stories.setCommentLiked(id, sent)
            if (answer is AppResult.Success) {
                like.confirmed = sent
            } else if (like.wanted == sent) {
                like.wanted = like.confirmed
                show(id, like.confirmed)
                send(CommentsEffect.LikeFailed)
            }
        }
        pendingLikes.remove(id)
    }

    private fun show(
        id: String,
        liked: Boolean,
    ) = change { rows -> rows.map { it.with(id, liked) } }

    private companion object {
        val CLOCK_TOLERANCE = 20.seconds
    }
}
