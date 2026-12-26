package me.onvo.feature.thread

import androidx.lifecycle.viewModelScope
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.error.isOffline
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.domain.people.Author
import me.onvo.domain.posts.EngagementRepository
import me.onvo.domain.posts.Engagements
import me.onvo.domain.posts.PendingReply
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostChange
import me.onvo.domain.posts.PostThread
import me.onvo.domain.posts.PostsRepository
import me.onvo.domain.posts.RepliesRepository
import me.onvo.domain.posts.ReplyDraft
import me.onvo.domain.posts.ThreadPage
import me.onvo.domain.posts.after
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.me
import me.onvo.domain.session.member
import me.onvo.mvi.MviViewModel

/**
 * One post with its replies.
 *
 * @param focus the reply a link or a notification is about.
 * @param writes the page opens with the keyboard up, to answer [focus] or the post.
 */
class ThreadViewModel(
    private val postId: String,
    focus: String?,
    writes: Boolean,
    private val posts: PostsRepository,
    private val engagement: EngagementRepository,
    private val replies: RepliesRepository,
    private val session: SessionStore,
    private val clock: TimeSource = TimeSource.Monotonic,
) : MviViewModel<ThreadState, ThreadIntent, ThreadEffect>(
        ThreadState(
            me = session.me,
        ),
    ) {
    // A list also names the post itself, or a reply that is only on its way.
    private val focus = focus?.takeIf { it.toLongOrNull() != null }

    /** What decides about the rows. The screen state follows it. */
    private data class Rows(
        val thread: PostThread? = null,
        val sort: ReplySort = ReplySort.Oldest,
        val limit: Int = FIRST,
        /** Always shown, wherever they stand: the wanted reply and new ones. */
        val wanted: Set<String> = emptySet(),
        /** Answers whose replies the reader opened or closed. */
        val turned: Set<String> = emptySet(),
        val hasReplies: Boolean = false,
    )

    private val rows = MutableStateFlow(Rows(posts.peek(postId)?.let(PostThread::of), wanted = setOfNotNull(this.focus)))
    private var cursor: String? = null
    private var loading: Job? = null
    private var loadingMore: Job? = null
    private var revision = 0

    /** Null while nothing is loading. */
    private var changedWhileLoading: MutableList<PostChange>? = null
    private var loadedAt: TimeMark? = null
    private var hasReachedFocus = false
    private var waitsForTarget = writes && this.focus != null
    private var opensKeyboard = writes
    private var isOver = false
    private var isOnScreen = false

    init {
        val draft = replies.draft(postId)
        update { copy(writing = ReplyWriting(draft.text, draft.target)) }
        combine(rows, replies.pending(postId), engagement.engagements) { rows, pending, mine -> draw(rows, pending, mine) }
            .launchIn(viewModelScope)
        session.state.onEach { update { copy(me = it.member?.author) } }.launchIn(viewModelScope)
        // Undispatched, so that nothing announced right after the creation is missed.
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) { posts.changes.collect(::follow) }
        load()
    }

    override fun onIntent(intent: ThreadIntent) {
        when (intent) {
            is ThreadIntent.Appeared -> appeared(intent.isAtEnd)
            ThreadIntent.Left -> left()
            ThreadIntent.Refresh -> refresh()
            ThreadIntent.LoadMore -> loadMore()
            ThreadIntent.ShowMore -> rows.update { it.copy(limit = it.limit + MORE) }
            is ThreadIntent.Turn -> turn(intent.id)
            is ThreadIntent.Sort -> sort(intent.sort)
            ThreadIntent.SawNew -> update { copy(firstNew = null) }
            is ThreadIntent.Write -> write { copy(text = intent.text) }
            is ThreadIntent.Answer -> answer(intent.reply)
            ThreadIntent.SwitchIdentity -> write { copy(isAnonymous = !isAnonymous) }
            ThreadIntent.Send -> submit()
            is ThreadIntent.Retry -> replies.retry(intent.id)
            is ThreadIntent.TakeBack -> takeBack(intent.id)
        }
    }

    // Rows

    private fun draw(
        rows: Rows,
        pending: List<PendingReply>,
        mine: Engagements,
    ) {
        val thread = rows.thread?.let { it.copy(post = mine.applyTo(it.post), replies = it.replies.map(mine::applyTo).toImmutableList()) }
        val list =
            when {
                thread == null || !rows.hasReplies -> ReplyRows()
                else -> ReplyRows.of(thread, pending, rows.sort, rows.limit, rows.wanted, rows.turned)
            }
        update { copy(thread = thread, hasReplies = rows.hasReplies, rows = list.rows, hidden = list.hidden, sort = rows.sort) }
        val focus = focus ?: return
        if (hasReachedFocus || list.rows.none { it.id == focus }) return
        // Once per visit. Loading more later must not pull the reader back.
        hasReachedFocus = true
        if (waitsForTarget) {
            waitsForTarget = false
            write { copy(target = thread?.replies?.firstOrNull { it.id == focus }) }
        }
        send(ThreadEffect.ScrollTo(focus, highlights = true))
    }

    private fun turn(id: String) = rows.update { it.copy(turned = if (id in it.turned) it.turned - id else it.turned + id) }

    private fun sort(sort: ReplySort) {
        rows.update { it.copy(sort = sort) }
        // The server sends the oldest first, so any other order needs all of them.
        if (sort != ReplySort.Oldest) loadRest()
    }

    // Loading

    private fun load(): Job {
        loading?.cancel()
        revision += 1
        val current = revision
        val changes = mutableListOf<PostChange>()
        changedWhileLoading = changes
        return viewModelScope
            .launch {
                try {
                    when (val answer = posts.thread(postId)) {
                        is AppResult.Success -> show(answer.value, changes, current)
                        is AppResult.Failure -> fail(answer.error)
                    }
                } finally {
                    if (revision == current) changedWhileLoading = null
                }
            }.also { loading = it }
    }

    private suspend fun show(
        page: ThreadPage,
        changes: List<PostChange>,
        current: Int,
    ) {
        val known = rows.value
        val linked = if (page.next == null || focus == null) null else linked(focus, page, known.thread)
        if (revision != current) return
        var loaded = PostThread.of(page.messages)?.takeIf { it.postId == postId } ?: return close()
        val shown = known.thread
        if (known.hasReplies && shown != null) loaded = shown.refreshed(loaded, isWhole = page.next == null)
        if (linked != null) loaded = loaded.merge(linked)
        // What was sent, edited or deleted meanwhile may be missing in this answer.
        for (change in changes) loaded = loaded.after(change) ?: return close()
        if (!known.hasReplies || page.next == null || cursor == null) cursor = page.next
        val isFirst = loadedAt == null
        loadedAt = clock.markNow()
        rows.update { it.copy(thread = loaded, hasReplies = true) }
        update { copy(phase = ThreadPhase.Loaded, hasMore = cursor != null, moreFailed = false) }
        if (isFirst) {
            engagement.open(loaded.post.id)
            posts.opened(postId)
        }
        if (rows.value.sort != ReplySort.Oldest) loadRest()
    }

    /** The page of the wanted reply, when it is not on [page] nor loaded before. */
    private suspend fun linked(
        focus: String,
        page: ThreadPage,
        known: PostThread?,
    ): List<Post>? {
        if ((page.messages + known?.replies.orEmpty()).any { it.id == focus }) return null
        // A reply that was deleted must not keep anybody from the post.
        return (posts.thread(postId, focus = focus) as? AppResult.Success)?.value?.messages
    }

    private fun fail(error: AppError) {
        val state = rows.value
        when {
            error.closes -> close()
            state.thread == null -> update { copy(phase = ThreadPhase.Failed(error)) }
            !state.hasReplies -> update { copy(phase = ThreadPhase.Loaded, moreFailed = true) }
            else -> if (!error.isOffline) send(ThreadEffect.RefreshFailed(error))
        }
    }

    private fun refresh() {
        if (state.value.isRefreshing) return
        update { copy(isRefreshing = true, phase = if (thread == null) ThreadPhase.Loading else phase) }
        viewModelScope.launch {
            load().join()
            update { copy(isRefreshing = false) }
        }
    }

    private fun loadMore() {
        if (!rows.value.hasReplies) {
            update { copy(moreFailed = false) }
            if (loading?.isActive != true) load()
            return
        }
        if (loadingMore?.isActive == true) return
        loadingMore = viewModelScope.launch { nextPage() }
    }

    private fun loadRest() {
        val before = loadingMore
        loadingMore =
            viewModelScope.launch {
                before?.join()
                var pages = 0
                while (cursor != null && pages < MOST_PAGES && rows.value.sort != ReplySort.Oldest && nextPage()) pages++
            }
    }

    /** False when it failed, or when there is nothing more to load. */
    private suspend fun nextPage(): Boolean {
        val from = cursor ?: return false
        update { copy(isLoadingMore = true, moreFailed = false) }
        val answer = posts.thread(postId, cursor = from)
        update { copy(isLoadingMore = false) }
        when (answer) {
            is AppResult.Success -> {
                rows.update { it.copy(thread = it.thread?.merge(answer.value.messages)) }
                cursor = answer.value.next?.takeIf { it != from }
                update { copy(hasMore = cursor != null) }
                return true
            }
            is AppResult.Failure -> {
                if (answer.error.closes) close() else update { copy(moreFailed = true) }
                return false
            }
        }
    }

    private fun close() {
        cursor = null
        rows.update { it.copy(thread = null, hasReplies = false) }
        update { copy(phase = ThreadPhase.Unavailable, hasMore = false) }
    }

    private val AppError.closes: Boolean get() = status == 401 || status == 403 || status == 404

    // Coming and going

    private fun appeared(isAtEnd: Boolean) {
        isOnScreen = true
        if (isOver) return send(ThreadEffect.Close)
        if (opensKeyboard) {
            opensKeyboard = false
            if (state.value.me != null) send(ThreadEffect.OpenKeyboard)
        }
        val age = loadedAt?.elapsedNow() ?: return
        if (rows.value.hasReplies && age >= OLD) lookForNew(isAtEnd)
    }

    /** @param isAtEnd the last reply is on screen, so new ones appear before the eyes. */
    private fun lookForNew(isAtEnd: Boolean) {
        val known = loadedReplies.mapTo(hashSetOf()) { it.id }
        viewModelScope.launch {
            load().join()
            // A page that was never loaded brings old replies, not new ones.
            val new = loadedReplies.filter { it.id !in known }
            if (known.isEmpty() || cursor != null || new.isEmpty()) return@launch
            rows.update { it.copy(wanted = it.wanted + new.map(Post::id)) }
            if (!isAtEnd) update { copy(firstNew = new.first().id) }
        }
    }

    private val loadedReplies: List<Post> get() =
        rows.value.thread
            ?.replies
            .orEmpty()

    private fun left() {
        isOnScreen = false
        keepDraft()
    }

    private fun keepDraft() = state.value.writing.let { replies.keep(postId, ReplyDraft(it.text, it.target)) }

    override fun onCleared() = keepDraft()

    // Changes

    private fun follow(change: PostChange) {
        // A new page already counts its replies.
        if (change !is PostChange.Replied) changedWhileLoading?.add(change)
        when {
            change is PostChange.Hidden && change.postId == postId -> leave()
            change is PostChange.ThreadChanged && change.postId == postId -> load()
            else -> {
                if (change is PostChange.Arrived && change.post.postId == postId) {
                    rows.update { it.copy(wanted = it.wanted + change.post.id) }
                }
                val thread = rows.value.thread ?: return
                val next = thread.after(change)
                if (next != null) {
                    if (next != thread) rows.update { it.copy(thread = next) }
                } else {
                    isOver = true
                    close()
                    leave()
                }
            }
        }
        val target = state.value.writing.target ?: return
        if (target.after(change) == null) write { copy(target = null) }
    }

    /** Only the thread somebody looks at closes when they hide its post. */
    private fun leave() {
        if (isOnScreen) {
            isOver = true
            send(ThreadEffect.Close)
        }
    }

    // Answering

    private fun write(change: ReplyWriting.() -> ReplyWriting) = update { copy(writing = writing.change()) }

    private fun answer(reply: Post?) {
        write { copy(target = reply) }
        send(ThreadEffect.OpenKeyboard)
    }

    private fun submit() {
        val state = state.value
        val post = state.post ?: return
        val me = state.me ?: return
        val writing = state.writing
        if (!writing.isReady) return
        replies.send(post, writing.text.trim(), if (writing.isAnonymous) Author.Guest else me, writing.target)
        write { copy(text = "", target = null, revision = revision + 1) }
        replies.keep(postId, ReplyDraft())
        send(ThreadEffect.Sent)
    }

    private fun takeBack(id: String) {
        val reply = replies.cancel(id) ?: return
        val target = loadedReplies.firstOrNull { it.id == reply.parentId }
        write {
            copy(
                text = if (text.isBlank()) reply.body else reply.body + "\n" + text,
                target = target,
                isAnonymous = reply.isAnonymous,
                revision = revision + 1,
            )
        }
        send(ThreadEffect.OpenKeyboard)
    }

    private companion object {
        const val FIRST = 8
        const val MORE = 10
        const val MOST_PAGES = 20
        val OLD = 60.seconds
    }
}
