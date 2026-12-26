package me.onvo.core.paging

import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult

/**
 * A list that loads page by page.
 *
 * Rows stay on screen while they are refreshed, no row appears twice, and a slow old response
 * never replaces a newer one. The requests run in [scope], normally `viewModelScope`, so a screen
 * that goes away does not interrupt them. Call everything from the thread of that scope.
 *
 *     private val list = PagedList(viewModelScope, repository.comments(gameId)) { it.id }
 *     init { list.load() }
 *
 * Every function that asks the server returns the job, for callers that want to wait for it.
 */
class PagedList<T>(
    private val scope: CoroutineScope,
    source: PageSource<T>,
    /** The next page starts when one of the last rows appears. This many count as the last. */
    private val prefetchDistance: Int = 5,
    private val id: (T) -> Any,
) {
    /** Where the rows on screen come from. */
    private enum class Origin {
        Server,

        /** The last visit. A fresh page replaces them, a failed one leaves them. */
        Cache,

        /** The source before [change]. They must not pass for rows of the new one. */
        OldSource,
    }

    private val shown = MutableStateFlow(PagedState<T>())
    val state: StateFlow<PagedState<T>> = shown.asStateFlow()
    val items: List<T> get() = shown.value.items

    private var source = source
    private val edits = PagedEdits(id)
    private val rows = PagedRows(id)
    private var next: String? = null

    /** Changes with the source. Responses to an older one are dropped. */
    private var generation = 0
    private var origin = Origin.Server
    private var head: Job? = null
    private var refreshAgain = false
    private var tail: Job? = null

    /** The row that came on screen last. A page can arrive after the reader reached the end. */
    private var lastSeen: Any? = null

    // First page

    /** Loads the first page once, or again after it failed. Safe to call on every appearance. */
    fun load(): Job {
        val now = shown.value
        if (now.phase == PagedPhase.Loaded && origin == Origin.Server && now.refreshError == null) return finished
        return startHead()
    }

    /** Loads the first page again. Rows below it stay, so a reader keeps their place. */
    fun refresh(): Job {
        // What asked for this may be newer than the answer already on its way.
        if (head?.isActive == true) refreshAgain = true
        return startHead()
    }

    /**
     * Shows another list in place, such as the next search. The old rows stay until the first
     * page of the new one arrives.
     */
    fun change(source: PageSource<T>): Job {
        this.source = source
        generation += 1
        head?.cancel()
        head = null
        tail?.cancel()
        tail = null
        lastSeen = null
        origin = Origin.OldSource
        shown.update {
            it.copy(
                phase = if (it.items.isEmpty()) PagedPhase.Loading else it.phase,
                isRefreshing = false,
                isLoadingMore = false,
                moreError = null,
                refreshError = null,
            )
        }
        return startHead()
    }

    private fun startHead(): Job {
        head?.takeIf { it.isActive }?.let { return it }
        val current = generation
        // Lazy, because the scope may run it at once and it has to find itself in `head`.
        val job =
            scope.launch(start = CoroutineStart.LAZY) {
                do {
                    refreshAgain = false
                    loadHead(current)
                } while (refreshAgain && generation == current)
                if (generation == current) head = null
            }
        head = job
        job.start()
        return job
    }

    private suspend fun loadHead(current: Int) {
        var isKnown = origin != Origin.OldSource
        if (shown.value.phase == PagedPhase.Loaded) {
            shown.update { it.copy(isRefreshing = true) }
        } else {
            shown.update { it.copy(phase = PagedPhase.Loading) }
            isKnown = false
        }
        if (!isKnown) {
            val page = source.cached()
            if (page != null && generation == current) {
                show(Page(rows.unique(page.items)), Origin.Cache)
                shown.update { it.copy(isRefreshing = true) }
            }
        }

        val start = edits.beginRequest()
        try {
            val answer = ask(null)
            if (generation != current) return
            when (answer) {
                is AppResult.Success -> showHead(answer.value, start)
                is AppResult.Failure -> headFailed(answer.error)
                null -> headFailed(null)
            }
            shown.update { it.copy(isRefreshing = false) }
        } finally {
            edits.endRequest(start)
        }
    }

    private fun showHead(
        page: Page<T>,
        start: Int,
    ) {
        val failure = page.savedBecause
        if (failure != null) {
            // What is on screen is at least as new, unless it belongs to another list.
            if (origin == Origin.OldSource || shown.value.phase != PagedPhase.Loaded) {
                show(Page(rows.unique(page.items), page.next), Origin.Cache)
            }
            shown.update { it.copy(refreshError = failure) }
            return
        }
        val old = if (origin == Origin.OldSource) emptyList() else items
        show(rows.join(page, old, keepsRest = origin == Origin.Server, next, edits, start), Origin.Server)
        shown.update { it.copy(refreshError = null, moreError = null, isRefreshing = false) }
        loadMoreNearEnd()
    }

    /** Null when the request was dropped on the way: nobody waits for it any more. */
    private suspend fun ask(cursor: String?): AppResult<Page<T>, AppError>? = try {
        source.load(cursor)
    } catch (cancelled: CancellationException) {
        currentCoroutineContext().ensureActive()
        null
    }

    private fun show(
        page: Page<T>,
        from: Origin,
    ) {
        next = page.next
        origin = from
        shown.update { it.copy(items = page.items.toImmutableList(), phase = PagedPhase.Loaded, hasMore = page.next != null) }
    }

    private fun headFailed(error: AppError?) {
        if (origin == Origin.OldSource) {
            next = null
            origin = Origin.Server
            shown.update { PagedState(phase = PagedPhase.Loading) }
        }
        shown.update {
            if (it.phase == PagedPhase.Loaded) {
                it.copy(refreshError = error)
            } else {
                it.copy(phase = error?.let(PagedPhase::Failed) ?: PagedPhase.Idle)
            }
        }
    }

    // Following pages

    /** Call when a row appears. The next page starts shortly before the reader needs it. */
    fun loadMore(after: T) {
        lastSeen = id(after)
        loadMoreNearEnd()
    }

    private fun loadMoreNearEnd() {
        val seen = lastSeen ?: return
        if (shown.value.moreError != null || items.takeLast(prefetchDistance).none { id(it) == seen }) return
        startTail()
    }

    /** Loads the next page now, also after it failed. */
    fun loadMore(): Job = startTail() ?: finished

    private fun startTail(): Job? {
        tail?.takeIf { it.isActive }?.let { return it }
        // The position belongs to the rows on screen, and those may still be of the source before.
        // Rows of the last visit wait for the fresh page, and go on by themselves when it failed.
        val mayGoOn = origin == Origin.Server || (origin == Origin.Cache && shown.value.refreshError != null)
        if (next == null || !mayGoOn) return null
        val current = generation
        shown.update { it.copy(isLoadingMore = true, moreError = null) }
        val job =
            scope.launch(start = CoroutineStart.LAZY) {
                loadTail(current)
                if (generation != current) return@launch
                tail = null
                shown.update { it.copy(isLoadingMore = false) }
            }
        tail = job
        job.start()
        return job
    }

    /**
     * Goes on while pages bring nothing new: without a new row no row appears, and nothing would
     * ask for the page after it.
     */
    private suspend fun loadTail(current: Int) {
        var repeated = 0
        while (repeated < MAX_REPEATED_PAGES) {
            val position = next ?: break
            val start = edits.beginRequest()
            try {
                val answer = ask(position)
                if (generation != current) return
                when (answer) {
                    null -> return
                    is AppResult.Failure -> {
                        shown.update { it.copy(moreError = answer.error) }
                        return
                    }
                    is AppResult.Success -> {
                        // A refresh or a removed row moved the end of the list meanwhile.
                        if (next != position) continue
                        val page = answer.value
                        val added = rows.new(edits.applied(page.items, start), items)
                        next = page.next.takeIf { it != position }
                        show(items + added)
                        if (added.isNotEmpty()) return
                        repeated += 1
                    }
                }
            } finally {
                edits.endRequest(start)
            }
        }
        next = null
        shown.update { it.copy(hasMore = false) }
    }

    // Changes

    /** Puts a newer version of a row in its place. Rows that are not in the list are ignored. */
    fun replace(item: T) = edits.confirm(id(item), put(item))

    /** Changes the row with this id, if it is there. */
    fun update(
        id: Any,
        change: (T) -> T,
    ) {
        items.firstOrNull { this.id(it) == id }?.let { replace(change(it)) }
    }

    fun remove(id: Any) = edits.confirm(id, take(id).first)

    fun insert(
        item: T,
        index: Int = 0,
    ) = edits.confirm(id(item), add(item, index))

    /** Shows the change at once, and takes it back if [send] fails. */
    suspend fun <R> replace(
        item: T,
        send: suspend () -> AppResult<R, AppError>,
    ): AppResult<R, AppError> {
        val key = id(item)
        val old = items.firstOrNull { id(it) == key }
        val mark = put(item)
        return sending(send, onSuccess = { edits.confirm(key, mark) }) {
            if (edits.undo(key, mark) && old != null) show(items.map { if (id(it) == key) old else it })
        }
    }

    /** Removes the row at once, and puts it back if [send] fails. */
    suspend fun <R> remove(
        id: Any,
        send: suspend () -> AppResult<R, AppError>,
    ): AppResult<R, AppError> {
        val current = generation
        val (mark, old) = take(id)
        return sending(send, onSuccess = { edits.confirm(id, mark) }) {
            // After `change` the row may not belong to this list.
            if (edits.undo(id, mark) && generation == current && old != null && indexOf(id) < 0) {
                show(items.toMutableList().apply { add(old.index.coerceAtMost(size), old.value) })
            }
        }
    }

    /**
     * Shows a new row at once. [send] returns the row as the server stored it, which takes its place.
     */
    suspend fun insert(
        item: T,
        index: Int = 0,
        send: suspend () -> AppResult<T, AppError>,
    ): AppResult<T, AppError> {
        val key = id(item)
        val mark = add(item, index)
        return sending(
            send,
            onSuccess = { stored ->
                edits.undo(key, mark)
                val place = indexOf(key)
                if (place >= 0) {
                    show(items.filterNot { id(it) == key })
                    insert(stored, place)
                }
            },
        ) {
            edits.undo(key, mark)
            show(items.filterNot { id(it) == key })
        }
    }

    private suspend fun <R> sending(
        send: suspend () -> AppResult<R, AppError>,
        onSuccess: (R) -> Unit,
        takeBack: () -> Unit,
    ): AppResult<R, AppError> {
        var isDone = false
        try {
            val answer = send()
            if (answer is AppResult.Success) {
                onSuccess(answer.value)
                isDone = true
            }
            return answer
        } finally {
            if (!isDone) takeBack()
        }
    }

    private fun show(items: List<T>) = shown.update { it.copy(items = items.toImmutableList(), hasMore = next != null) }

    private fun indexOf(id: Any): Int = items.indexOfFirst { this.id(it) == id }

    private fun put(item: T): Int {
        val key = id(item)
        if (indexOf(key) >= 0) show(items.map { if (id(it) == key) item else it })
        return edits.record(PagedEdits.Change.Replaced(item), key)
    }

    private fun add(
        item: T,
        index: Int,
    ): Int {
        val key = id(item)
        val rest = items.filterNot { id(it) == key }
        show(rest.toMutableList().apply { add(index.coerceIn(0, size), item) })
        return edits.record(PagedEdits.Change.Inserted(item), key)
    }

    private fun take(id: Any): Pair<Int, IndexedValue<T>?> {
        val index = indexOf(id)
        val old = if (index < 0) null else IndexedValue(index, items[index])
        if (old != null) {
            // The rows after it move up on the server too, so the next page starts one earlier.
            Offsets.readOrNull(next)?.let { next = Offsets.cursor((it - 1).coerceAtLeast(0)) }
            show(items.filterIndexed { place, _ -> place != index })
        }
        return edits.record(PagedEdits.Change.Removed, id) to old
    }

    private companion object {
        const val MAX_REPEATED_PAGES = 5
        val finished: Job = Job().apply { complete() }
    }
}
