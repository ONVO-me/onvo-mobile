package me.onvo.feature.games.replies

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.onvo.core.error.isNotFound
import me.onvo.core.result.AppResult
import me.onvo.domain.games.CommentDraft
import me.onvo.domain.games.CommentResult
import me.onvo.domain.games.GameComment
import me.onvo.domain.games.GameCommentsRepository
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.games.RatingsRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member

/**
 * Everything a person can do with the replies to one game. The page of the game and the full list
 * each have one of these. What they show is the same, because the repository holds it.
 */
class RepliesModel(
    private val game: String,
    private val scope: CoroutineScope,
    private val comments: GameCommentsRepository,
    games: GamesRepository,
    ratings: RatingsRepository,
    session: SessionStore,
    private val say: (RepliesNotice) -> Unit,
) {
    private val shown =
        MutableStateFlow(
            RepliesState(
                discussion = comments.observe(game).value,
                draft = comments.draft(game).value,
                me =
                    session.state.value.member
                        ?.author,
                creator = games.peek(game)?.creator.orEmpty(),
            ),
        )
    val state: StateFlow<RepliesState> = shown.asStateFlow()
    private var stashedDraft: CommentDraft? = null

    init {
        scope.launch {
            combine(comments.observe(game), comments.draft(game)) { discussion, draft -> discussion to draft }
                .collect { (discussion, draft) -> shown.update { it.copy(discussion = discussion, draft = draft) } }
        }
        scope.launch {
            combine(games.observe(game), ratings.observe(game), session.state) { game, viewer, session ->
                Triple(game?.creator, viewer?.rating, session.member?.author)
            }.collect { (creator, vote, me) ->
                shown.update { it.copy(creator = creator ?: it.creator, vote = vote, me = me) }
            }
        }
    }

    /** False when there is nothing to look through yet. */
    suspend fun refresh(): Boolean {
        comments.refresh(game)
        return comments
            .observe(game)
            .value.comments.isLoaded
    }

    fun onIntent(intent: RepliesIntent) {
        when (intent) {
            is RepliesIntent.Write -> write { it.copy(text = intent.text) }
            is RepliesIntent.ReplyTo -> {
                if (state.value.isEditing) stopEdit()
                write { it.copy(parent = intent.comment) }
            }
            is RepliesIntent.StartEdit -> startEdit(intent.comment)
            RepliesIntent.StopEdit -> stopEdit()
            RepliesIntent.Send -> send()
            is RepliesIntent.Like -> like(intent.comment)
            is RepliesIntent.Delete -> delete(intent.comment)
            is RepliesIntent.Forget -> {
                comments.forget(game, intent.comment.id)
                say(RepliesNotice.Gone)
            }
            is RepliesIntent.ToggleThread -> toggleThread(intent.comment)
            is RepliesIntent.MoreOfThread -> moreOfThread(intent.comment)
            RepliesIntent.More -> scope.launch { comments.loadMore(game) }
            RepliesIntent.Refresh -> scope.launch { refresh() }
        }
    }

    private fun write(change: (CommentDraft) -> CommentDraft) {
        shown.update { it.copy(problem = null) }
        comments.setDraft(game, change(comments.draft(game).value))
    }

    private fun startEdit(comment: GameComment) {
        if (!state.value.isEditing) stashedDraft = comments.draft(game).value
        shown.update { it.copy(editing = comment, problem = null) }
        comments.setDraft(game, CommentDraft(text = comment.body))
    }

    private fun stopEdit() {
        val restore = stashedDraft ?: CommentDraft()
        stashedDraft = null
        shown.update { it.copy(editing = null, problem = null) }
        comments.setDraft(game, restore)
    }

    private fun send() {
        val editing = state.value.editing
        if (editing != null) {
            val text = comments.draft(game).value.text.trim()
            if (text.isEmpty() || text == editing.body.trim()) return
            shown.update { it.copy(problem = null) }
            comments.setDraft(game, comments.draft(game).value.copy(isSending = true))
            scope.launch {
                val result = comments.edit(game, editing.id, text)
                comments.setDraft(game, comments.draft(game).value.copy(isSending = false))
                when (result) {
                    is AppResult.Success -> {
                        stopEdit()
                        say(RepliesNotice.Sent)
                    }
                    is AppResult.Failure -> {
                        shown.update { it.copy(problem = ReplyProblem.Failed(result.error)) }
                        say(RepliesNotice.NotSent)
                    }
                }
            }
            return
        }
        if (!comments.draft(game).value.canSend) return
        shown.update { it.copy(problem = null) }
        scope.launch {
            val problem =
                when (val result = comments.send(game)) {
                    is CommentResult.Sent -> null
                    CommentResult.ParentGone -> ReplyProblem.ParentGone
                    is CommentResult.Failed -> ReplyProblem.Failed(result.error)
                }
            shown.update { it.copy(problem = problem) }
            say(if (problem == null) RepliesNotice.Sent else RepliesNotice.NotSent)
        }
    }

    private fun like(comment: GameComment) {
        scope.launch {
            val answer = comments.setLiked(game, comment.id, !comment.liked)
            if (answer is AppResult.Failure) {
                say(if (answer.error.isNotFound) RepliesNotice.Gone else RepliesNotice.LikeFailed(answer.error))
            }
        }
    }

    private fun delete(comment: GameComment) {
        scope.launch {
            val answer = comments.delete(game, comment.id)
            if (answer is AppResult.Failure) say(RepliesNotice.DeleteFailed(answer.error))
        }
    }

    private fun toggleThread(comment: GameComment) {
        if (comment.id in state.value.discussion.openThreads) {
            comments.closeThread(game, comment.id)
        } else {
            scope.launch { comments.openThread(game, comment.id) }
        }
    }

    private fun moreOfThread(comment: GameComment) {
        scope.launch {
            val isLoaded =
                state.value.discussion.threads[comment.id]
                    ?.isLoaded == true
            if (isLoaded) comments.loadMoreReplies(game, comment.id) else comments.openThread(game, comment.id)
        }
    }

    /**
     * Brings the comment with this ID on screen and answers with the comment on top of its thread.
     *
     * The server can not tell where a comment is. Its ID helps: comments are newest first, and a
     * reply is always younger than the comment it answers. The search ends early, because nobody
     * waits longer than a moment for it.
     */
    suspend fun find(id: String): GameComment? {
        val wanted = id.toLongOrNull() ?: return null

        fun found() = comments.observe(game).value.topComment(id)
        repeat(MOST_PAGES) {
            found()?.let { return it }
            val list = comments.observe(game).value.comments
            val oldest =
                list.items
                    .lastOrNull()
                    ?.id
                    ?.toLongOrNull() ?: return null
            if (oldest < wanted || !list.hasMore) return@repeat
            if (comments.loadMore(game) is AppResult.Failure) return null
        }
        found()?.let { return it }
        // It is a reply then. Most likely somebody answered the person who reads this.
        val known = comments.observe(game).value
        val parents =
            known.comments.items
                .filter { it.replyCount > 0 && it.id !in known.openThreads && (it.id.toLongOrNull() ?: Long.MAX_VALUE) < wanted }
                .sortedByDescending { it.mine }
                .take(MOST_THREADS)
        for (parent in parents) {
            comments.openThread(game, parent.id)
            found()?.let { return it }
            comments.closeThread(game, parent.id)
        }
        return null
    }

    private companion object {
        const val MOST_PAGES = 8
        const val MOST_THREADS = 5
    }
}
