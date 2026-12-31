package me.onvo.data.games

import kotlin.concurrent.Volatile
import kotlin.time.Clock
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.error.isNotFound
import me.onvo.core.error.isOffline
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.text.trimmedTo
import me.onvo.data.api.Api
import me.onvo.data.api.ApiRequest
import me.onvo.data.api.jsonBody
import me.onvo.data.games.CommentRows.change
import me.onvo.data.games.CommentRows.without
import me.onvo.domain.games.CommentDraft
import me.onvo.domain.games.CommentList
import me.onvo.domain.games.CommentResult
import me.onvo.domain.games.GameComment
import me.onvo.domain.games.GameDiscussion
import me.onvo.domain.games.GameID
import me.onvo.domain.games.GameLimits
import me.onvo.domain.games.GameViewer
import me.onvo.domain.people.Author

/** The comments of one game: reading, writing and everything that was done here meanwhile. */
internal class GameConversation(
    private val game: String,
    private val api: Api,
    private val book: GameBook,
    private val scope: CoroutineScope,
    private val me: () -> Author?,
) {
    val discussion = MutableStateFlow(GameDiscussion(game))
    val draft = MutableStateFlow(CommentDraft())
    private val shared = Shared<String, Unit>(scope)
    private val likes =
        SettledChanges<String, Boolean>(
            scope = scope,
            send = { comment, isLiked -> api.put("games/$game/comments/$comment/like", jsonBody("liked" to isLiked)) },
            show = ::show,
            settled = ::likeSettled,
        )

    private val recent = MutableStateFlow(Recent())

    @Volatile
    private var doubt: Doubt? = null

    @Volatile
    private var hasOpenedFirst = false

    init {
        // The own vote comes with the comments, and changes when somebody rates the game.
        scope.launch {
            book.pages
                .map { it.viewers[game] }
                .distinctUntilChanged()
                .collect { viewer -> discussion.update { it.copy(viewer = viewer) } }
        }
    }

    suspend fun clear() {
        shared.clear()
        likes.clear()
        recent.value = Recent()
        doubt = null
        hasOpenedFirst = false
        draft.value = CommentDraft()
        discussion.value = GameDiscussion(game)
    }

    // Reading

    suspend fun refresh(): EmptyResult<AppError> {
        // Nothing of this exists behind a private link.
        if (GameID.isLink(game)) return AppResult.success(Unit)
        return shared.run(HEAD) {
            if (!discussion.value.comments.isLoaded) showSaved()
            val answer = read(null, 0)
            if (answer is AppResult.Success) {
                discussion.value.openThreads.forEach { read(it, 0) }
                openFirstThread()
            }
            answer
        }
    }

    suspend fun loadMore(parent: String?): EmptyResult<AppError> {
        val list = list(parent) ?: return AppResult.success(Unit)
        if (!list.hasMore) return AppResult.success(Unit)
        return shared.run(parent.orEmpty() + MORE) { read(parent, offset(parent)) }
    }

    /** How many rows of the server are here. An own reply stands below the ones that are not loaded yet. */
    private fun offset(parent: String?): Int {
        val items = list(parent)?.items.orEmpty()
        val written = recent.value.written
        return if (parent == null) items.size else items.count { it.id !in written }
    }

    private fun list(parent: String?): CommentList? = discussion.value.let { if (parent == null) it.comments else it.threads[parent] }

    private suspend fun showSaved() {
        val known =
            api.cached(request(null, PAGE, 0)) { row ->
                Answer(row.list("items") { it.gameComment() }, row.flag("has_more", or = false), row.gameViewer())
            } ?: return
        discussion.update {
            if (it.comments.isLoaded) it else it.copy(comments = CommentRows.refreshed(CommentList(), known.items, known.hasMore))
        }
    }

    private fun request(
        parent: String?,
        limit: Int,
        offset: Int,
    ) = ApiRequest.get(
        "games/$game/comments",
        "parent_id" to parent,
        "limit" to limit,
        "offset" to offset,
        cached = parent == null && offset == 0 && limit == PAGE,
    )

    private suspend fun ask(
        parent: String?,
        limit: Int,
        offset: Int,
    ): AppResult<Answer, AppError> {
        val since = book.now()
        val answer =
            api.load(request(parent, limit, offset)) { row ->
                if ("items" !in row) row.missing("items")
                Answer(row.list("items") { it.gameComment() }, row.flag("has_more", or = false), row.gameViewer())
            }
        if (answer is AppResult.Success) book.takeViewer(game, answer.value.viewer, since)
        return answer
    }

    /** Reads one page. The rows at [offset] 0 replace the ones that are there. */
    private suspend fun read(
        parent: String?,
        offset: Int,
    ): EmptyResult<AppError> {
        val since = book.now()
        edit(parent) { if (offset == 0) it.copy(isLoading = true) else it.copy(isLoadingMore = true) }
        return when (val answer = ask(parent, PAGE, offset)) {
            is AppResult.Success -> {
                val page = answer.value
                edit(parent) { old ->
                    if (offset == 0) {
                        CommentRows.refreshed(old, withRecent(page.items, parent, page.hasMore, since), page.hasMore)
                    } else {
                        CommentRows.appended(
                            old,
                            withRecent(page.items, parent, hasMore = true, since),
                            page.hasMore,
                            isThread =
                                parent != null,
                        )
                    }
                }
                AppResult.success(Unit)
            }

            is AppResult.Failure -> {
                if (parent != null && answer.error.isNotFound) {
                    // Somebody deleted the comment above this thread.
                    drop(parent)
                } else {
                    edit(parent) { it.copy(isLoading = false, isLoadingMore = false, error = answer.error) }
                }
                answer
            }
        }
    }

    /** An answer together with what was done here since it was asked for. */
    private fun withRecent(
        rows: List<GameComment>,
        parent: String?,
        hasMore: Boolean,
        since: Long,
    ): List<GameComment> {
        val recent = recent.value
        val known =
            rows.filter { it.id !in recent.deleted }.map { row ->
                val (isLiked, until) = recent.liked[row.id] ?: return@map row
                if (until == null || until > since) row.withLike(isLiked) else row
            }
        val ids = known.mapTo(HashSet()) { it.id }
        val mine =
            recent.written.values
                .filter { (comment, until) -> until > since && comment.id !in ids && comment.id !in recent.deleted }
                .map { it.first }
                .filter { parentOf[it.id] == parent }
        // Comments are newest first and replies oldest first.
        return if (parent == null) {
            mine.reversed() + known
        } else if (hasMore) {
            known
        } else {
            known + mine
        }
    }

    /** Of the comments written here. */
    private val parentOf = HashMap<String, String?>()

    /** Changes one list. A thread that nobody opened has none. */
    private fun edit(
        parent: String?,
        change: (CommentList) -> CommentList,
    ) = discussion.update { now ->
        if (parent == null) {
            now.copy(comments = change(now.comments))
        } else {
            now.copy(threads = (now.threads + (parent to change(now.threads[parent] ?: CommentList()))).toImmutableMap())
        }
    }

    // Threads

    suspend fun openThread(comment: String): EmptyResult<AppError> {
        discussion.update { it.copy(openThreads = (it.openThreads + comment).toImmutableSet()) }
        if (discussion.value.threads[comment]?.isLoaded == true) return AppResult.success(Unit)
        return shared.run(comment) { read(comment, 0) }
    }

    fun closeThread(comment: String) = discussion.update { it.copy(openThreads = (it.openThreads - comment).toImmutableSet()) }

    /**
     * The newest comment shows its thread when that is a single reply. Decided once, so that
     * nothing opens or closes under the reader later.
     */
    private suspend fun openFirstThread() {
        val first =
            discussion.value.comments.items
                .firstOrNull() ?: return
        if (hasOpenedFirst) return
        hasOpenedFirst = true
        if (first.replyCount == 1) openThread(first.id)
    }

    // Likes

    suspend fun setLiked(
        comment: String,
        isLiked: Boolean,
    ): EmptyResult<AppError> = likes.set(comment, isLiked, confirmed = { find(comment)?.liked ?: !isLiked })

    private fun likeSettled(
        comment: String,
        refusal: AppError?,
    ) {
        recent.update { now ->
            val shown = now.liked[comment]?.first ?: return@update now
            now.copy(liked = now.liked + (comment to (shown to book.now() + SETTLING_MS)))
        }
        if (refusal?.isNotFound == true) drop(comment)
    }

    private fun show(
        comment: String,
        isLiked: Boolean,
    ) {
        recent.update { it.copy(liked = it.liked + (comment to (isLiked to null))) }
        discussion.update { now ->
            now.copy(
                comments = now.comments.change(comment) { it.withLike(isLiked) },
                threads = now.threads.mapValues { (_, list) -> list.change(comment) { it.withLike(isLiked) } }.toImmutableMap(),
            )
        }
    }

    private fun find(id: String): GameComment? =
        discussion.value.run { comments.items + threads.values.flatMap { it.items } }.firstOrNull { it.id == id }

    // Editing

    suspend fun editComment(
        comment: String,
        body: String,
    ): EmptyResult<AppError> {
        val clean = body.trimmedTo(GameLimits.comment)
        val answer =
            scope
                .async {
                    unlessAccountChanged { api.patch("games/$game/comments/$comment", jsonBody("body" to clean)) }
                }.await()
        if (answer is AppResult.Failure) {
            if (answer.error.isNotFound) drop(comment)
            return answer
        }
        discussion.update { now ->
            now.copy(
                comments = now.comments.change(comment) { it.copy(body = clean, isEdited = true) },
                threads = now.threads.mapValues { (_, list) -> list.change(comment) { it.copy(body = clean, isEdited = true) } }.toImmutableMap(),
            )
        }
        return AppResult.success(Unit)
    }

    // Deleting

    suspend fun delete(comment: String): EmptyResult<AppError> {
        val answer = scope.async { unlessAccountChanged { api.delete("games/$game/comments/$comment") } }.await()
        // Somebody else may have deleted it, which is what was asked for.
        val isGone = answer is AppResult.Success || (answer as AppResult.Failure).error.isNotFound
        if (!isGone) return answer
        drop(comment)
        return AppResult.success(Unit)
    }

    /** The comment is gone, with everything below it. */
    fun drop(id: String) {
        recent.update { it.copy(deleted = it.deleted + id) }
        draft.update { if (it.parent?.id == id) it.copy(parent = null) else it }
        val before =
            discussion.getAndUpdate { now ->
                val parent =
                    now.threads.entries
                        .firstOrNull { (_, thread) -> thread.items.any { it.id == id } }
                        ?.key
                now.copy(
                    comments =
                        now.comments.without(id).let { list ->
                            if (parent == null) list else list.change(parent) { it.withReplies(-1) }
                        },
                    threads = (now.threads - id).mapValues { (_, list) -> list.without(id) }.toImmutableMap(),
                    openThreads = (now.openThreads - id).toImmutableSet(),
                )
            }
        val top = before.comments.items.firstOrNull { it.id == id }
        val isReply = before.threads.values.any { thread -> thread.items.any { it.id == id } }
        if (top != null) {
            count(-1 - top.replyCount)
        } else if (isReply) {
            count(-1)
        }
    }

    /** The number on the card of the game. */
    private fun count(change: Int) =
        book.note(game, GameBook.Field.Replies) { it.copy(replyCount = (it.replyCount + change).coerceAtLeast(0)) }

    // Writing

    fun type(next: CommentDraft) = draft.update { if (it.isSending) it else next.copy(isSending = false) }

    suspend fun send(): CommentResult {
        val typed = draft.value
        if (!typed.canSend || !draft.compareAndSet(typed, typed.copy(isSending = true))) {
            return CommentResult.Failed(AppError.Validation.Required("body"))
        }
        // Leaving the page does not stop a comment that is on its way.
        val answer =
            scope.async {
                try {
                    post(typed.text.trimmedTo(GameLimits.comment), typed.parent)
                } finally {
                    draft.update { it.copy(isSending = false) }
                }
            }
        return when (val result = unlessAccountChanged { AppResult.success(answer.await()) }) {
            is AppResult.Success -> result.value
            is AppResult.Failure -> CommentResult.Failed(result.error)
        }
    }

    private suspend fun post(
        text: String,
        parent: GameComment?,
    ): CommentResult {
        // The last try may have arrived after all. A second request would post it twice.
        doubt?.takeIf { it.text == text && it.parent == parent?.id }?.let { last ->
            when (val found = search(last)) {
                is AppResult.Failure -> return CommentResult.Failed(found.error)
                is AppResult.Success -> found.value.comment?.let { return sent(it, parent) }
            }
        }
        val attempt = Doubt(text, parent?.id, newestId())
        doubt = attempt
        val body = jsonBody("body" to text, "parent_id" to parent?.id?.toLongOrNull())
        when (val answer = api.post("games/$game/comments", body) { it.id("id") }) {
            is AppResult.Success -> return sent(written(answer.value, text), parent)

            is AppResult.Failure -> {
                val error = answer.error
                if (parent != null && error.isNotFound) {
                    doubt = null
                    drop(parent.id)
                    return CommentResult.ParentGone
                }
                if (!mayHaveArrived(error)) {
                    doubt = null
                } else {
                    val found = search(attempt)
                    (found as? AppResult.Success)?.value?.comment?.let { return sent(it, parent) }
                }
                return CommentResult.Failed(error)
            }
        }
    }

    /** The server only answers with the ID. */
    private fun written(
        id: String,
        text: String,
    ): GameComment {
        val author = me()
        return GameComment(
            id = id,
            body = text,
            username = author?.username.orEmpty(),
            displayName = author?.displayName,
            avatarUrl = author?.avatarUrl,
            createdAt = Clock.System.now(),
            mine = true,
            stars = book.viewer(game)?.rating,
        )
    }

    private suspend fun sent(
        comment: GameComment,
        parent: GameComment?,
    ): CommentResult {
        doubt = null
        draft.value = CommentDraft()
        parentOf[comment.id] = parent?.id
        recent.update { it.copy(written = it.written + (comment.id to (comment to book.now() + SETTLING_MS))) }
        count(1)
        if (parent == null) {
            edit(null) { list ->
                if (list.items.any { it.id == comment.id }) {
                    list
                } else {
                    CommentRows.refreshed(
                        old = CommentList(),
                        head = listOf(comment) + list.items,
                        hasMore = list.hasMore,
                    )
                }
            }
        } else {
            edit(null) { list -> list.change(parent.id) { it.withReplies(1) } }
            openThread(parent.id)
            // A thread that was just loaded has it already.
            edit(parent.id) { list ->
                if (list.items.any { it.id == comment.id }) {
                    list
                } else {
                    CommentRows.appended(
                        list,
                        listOf(comment),
                        list.hasMore,
                        isThread = true,
                    )
                }
            }
        }
        return CommentResult.Sent(comment)
    }

    private fun newestId(): Long = discussion.value
        .run { comments.items + threads.values.flatMap { it.items } }
        .maxOfOrNull { it.id.toLongOrNull() ?: 0 } ?: 0

    private suspend fun search(last: Doubt): AppResult<Found, AppError> {
        var offset = 0
        // New comments are on the first page. A thread is oldest first, so there it is the last one.
        repeat(if (last.parent == null) 1 else THREAD_PAGES) {
            val page =
                when (val answer = ask(last.parent, SEARCH_PAGE, offset)) {
                    is AppResult.Success -> answer.value
                    is AppResult.Failure -> return answer
                }
            val own =
                page.items.firstOrNull {
                    it.mine && (it.id.toLongOrNull() ?: 0) > last.newest && it.body.trim() == last.text
                }
            if (own != null || !page.hasMore) return AppResult.success(Found(own))
            offset += SEARCH_PAGE
        }
        return AppResult.success(Found(null))
    }

    /** No answer, one that can not be read, or a proxy that gave up waiting. */
    private fun mayHaveArrived(error: AppError): Boolean = error.isOffline ||
        error is AppError.Network.ServerError ||
        error is AppError.Network.Serialization ||
        error is AppError.Network.Unknown ||
        error is AppError.Unknown

    private class Answer(
        val items: List<GameComment>,
        val hasMore: Boolean,
        val viewer: GameViewer,
    )

    private fun GameComment.withReplies(change: Int) = copy(replyCount = (replyCount + change).coerceAtLeast(0))

    /** A text whose answer got lost. It may be on the server. */
    private class Doubt(
        val text: String,
        val parent: String?,
        /** The newest comment before the tap. IDs grow, and clocks of phones are wrong. */
        val newest: Long,
    )

    /** What was done here and may be missing in an answer that is on its way. Null while it is being sent. */
    private data class Recent(
        val liked: Map<String, Pair<Boolean, Long?>> = emptyMap(),
        val written: Map<String, Pair<GameComment, Long>> = emptyMap(),
        val deleted: Set<String> = emptySet(),
    )

    /** Null when the text is not on the server. */
    private class Found(
        val comment: GameComment?,
    )

    private companion object {
        const val PAGE = 12
        const val SEARCH_PAGE = 50
        const val THREAD_PAGES = 6
        const val SETTLING_MS = 4_000L
        const val HEAD = "*"
        const val MORE = "+"
    }
}
