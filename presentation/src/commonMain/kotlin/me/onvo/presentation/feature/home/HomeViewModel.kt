package me.onvo.presentation.feature.home

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.onFailure
import me.onvo.core.ui.UiText
import me.onvo.domain.common.PageCursor
import me.onvo.domain.common.PagedResult
import me.onvo.domain.feature.feed.Post
import me.onvo.domain.feature.feed.PostInteractionStore
import me.onvo.domain.repository.FeedRepository
import me.onvo.presentation.feature.home.HomeContract.Effect
import me.onvo.presentation.feature.home.HomeContract.Intent
import me.onvo.presentation.feature.home.HomeContract.State

/**
 * Home timeline ViewModel matching iOS `TimelineModel.swift` with §2.9 bug #22 remediations:
 * - Hybrid `feed/home` with automatic fallback to explore posts when empty or exhausted.
 * - Seen batching via [SeenBatcher]: flushes at 8 cards and on dispose, and resets on refresh.
 * - Retryable pagination: transient `LoadMore` errors surface [State.loadMoreError] and keep
 *   [State.hasMore] true so [Intent.RetryLoadMore] resumes from the same cursor/phase.
 * - Real error messages preserved in [State.error] / [Effect.ShowError].
 *
 * The 4-argument constructor stays source-compatible with existing DI/tests; optional trailing
 * hooks allow explore and seen-batch delivery to plug straight into `FeedRepository.fetchExplore`
 * and `FeedRepository.markSeen` + `recordFeedEvents` once core-data merges those methods.
 */
class HomeViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val feedRepository: FeedRepository,
    private val interactions: PostInteractionStore,
    private val dispatchers: DispatcherProvider,
    private val exploreFetcher: (suspend (PageCursor) -> AppResult<PagedResult<Post>, AppError>)? = null,
    private val seenFlusher: (suspend (List<String>) -> Unit)? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private val _effect = Channel<Effect>(Channel.BUFFERED)
    val effect: Flow<Effect> = _effect.receiveAsFlow()

    private var lastCursor: PageCursor? = PageCursor.FirstPage
    private var usingExplore: Boolean = false
    private var generation: Int = 0
    private val confirmed = linkedMapOf<String, Post>()
    private val views = QualifiedPostViews(viewModelScope, feedRepository, interactions)
    private val seenBatcher = SeenBatcher(
        scope = viewModelScope,
        ioDispatcher = dispatchers.io,
        store = interactions,
        sendBatch = { ids ->
            val custom = seenFlusher
            if (custom != null) {
                custom(ids)
            } else {
                feedRepository.recordViews(ids)
            }
        },
    )

    init {
        loadFirstPage(refreshing = false)
        viewModelScope.launch {
            interactions.posts.collect { cache ->
                if (cache.isEmpty()) {
                    if (_state.value.posts.isNotEmpty()) {
                        generation++
                        confirmed.clear()
                        views.clear()
                        seenBatcher.clear()
                        lastCursor = PageCursor.FirstPage
                        usingExplore = false
                        _state.value = State()
                    }
                } else {
                    confirmed.keys.toList().forEach { id ->
                        cache[id]?.let { confirmed[id] = it } ?: confirmed.remove(id)
                    }
                    _state.update { s ->
                        val rows = s.posts.mapNotNull { cache[it.id] }
                        if (rows == s.posts) s else s.copy(posts = rows.toPersistentList())
                    }
                }
            }
        }
        viewModelScope.launch {
            var initial = true
            var session = interactions.sessionVersion
            interactions.relationshipRevision.collect {
                if (initial) {
                    initial = false
                } else if (session == interactions.sessionVersion) {
                    loadFirstPage(refreshing = true)
                } else {
                    session = interactions.sessionVersion
                    generation++
                    confirmed.clear()
                    views.clear()
                    seenBatcher.clear()
                    lastCursor = PageCursor.FirstPage
                    usingExplore = false
                    _state.value = State()
                }
            }
        }
        viewModelScope.launch {
            interactions.publications.collect { post ->
                if (post.isRoot) {
                    confirmed.remove(post.id)
                    confirmed[post.id] = post
                    if (confirmed.size > MAX_CONFIRMED) confirmed.remove(confirmed.keys.first())
                    _state.update { current ->
                        val updated = listOf(post) + current.posts.filterNot { row -> row.id == post.id }
                        current.copy(posts = updated.toPersistentList())
                    }
                }
            }
        }
    }

    fun onIntent(intent: Intent) {
        when (intent) {
            Intent.Refresh -> {
                seenBatcher.resetOnRefresh()
                loadFirstPage(refreshing = true)
            }
            Intent.LoadMore -> loadNextPage(isRetry = false)
            Intent.RetryLoadMore -> loadNextPage(isRetry = true)
            is Intent.VisiblePosts -> views.visible(intent.ids)
            is Intent.CardAppeared -> seenBatcher.onCardAppeared(intent.postId)
            Intent.FlushSeen -> seenBatcher.flush()
            is Intent.PostClicked -> sendEffect(Effect.NavigateToPostDetails(intent.postId, intent.messageId))
            is Intent.AuthorClicked -> sendEffect(Effect.NavigateToProfile(intent.userId))
            is Intent.LikeToggled -> viewModelScope.launch {
                interactions.toggleLike(intent.postId).onFailure { showError(it.toFeedUiText()) }
            }
            is Intent.BookmarkToggled -> viewModelScope.launch {
                interactions.toggleBookmark(intent.postId).onFailure { showError(it.toFeedUiText()) }
            }
            is Intent.RepostToggled -> viewModelScope.launch {
                interactions.toggleRepost(intent.postId).onFailure { showError(it.toFeedUiText()) }
            }
            is Intent.ShareClicked -> {
                val targetId = interactions.posts.value[intent.postId]?.threadId ?: intent.postId
                sendEffect(Effect.ShowShareSheet(targetId))
            }
            is Intent.PostDeleted -> removePostLocally(intent.postId)
            is Intent.PostUpdated -> updatePostLocally(intent.post)
            is Intent.AuthorMuted -> interactions.removeAuthor(intent.authorId)
            is Intent.ReplyAdded -> applyReplyAdded(intent.postId)
            Intent.ComposeClicked -> sendEffect(Effect.NavigateToCompose)
        }
    }

    override fun onCleared() {
        seenBatcher.flushOnDispose()
        views.clear()
        super.onCleared()
    }

    private fun loadFirstPage(refreshing: Boolean) {
        val request = ++generation
        val session = interactions.sessionVersion
        _state.update {
            it.copy(
                isLoading = it.posts.isEmpty(),
                isRefreshing = refreshing && it.posts.isNotEmpty(),
                isLoadingMore = false,
                error = if (refreshing && it.posts.isNotEmpty()) it.error else null,
                loadMoreError = null,
            )
        }
        viewModelScope.launch {
            val result = withContext(dispatchers.io) {
                feedRepository.fetchTimeline(PageCursor.FirstPage, refresh = refreshing)
            }
            if (request != generation || session != interactions.sessionVersion) return@launch

            when (result) {
                is AppResult.Success -> {
                    val page = result.value
                    val items = page.items.filter { it.isRoot }.distinctBy { it.id }
                    if (items.isEmpty() && exploreFetcher != null) {
                        val exploreResult = withContext(dispatchers.io) { exploreFetcher.invoke(PageCursor.FirstPage) }
                        if (request != generation || session != interactions.sessionVersion) return@launch
                        when (exploreResult) {
                            is AppResult.Success -> applyFirstPageSuccess(
                                page = exploreResult.value,
                                session = session,
                                fromExplore = true,
                            )
                            is AppResult.Failure -> handleFirstPageFailure(exploreResult.error, refreshing)
                        }
                    } else {
                        applyFirstPageSuccess(
                            page = page,
                            session = session,
                            fromExplore = false,
                        )
                    }
                }
                is AppResult.Failure -> handleFirstPageFailure(result.error, refreshing)
            }
        }
    }

    private fun applyFirstPageSuccess(
        page: PagedResult<Post>,
        session: Long,
        fromExplore: Boolean,
    ) {
        val items = page.items.filter { it.isRoot }.distinctBy { it.id }
        interactions.seed(items + items.flatMap { it.replies }, session)
        usingExplore = fromExplore
        val nextCursor = page.nextCursor?.takeIf { it != PageCursor.FirstPage }
        lastCursor = nextCursor
        val canContinue = if (fromExplore) {
            page.hasMore && nextCursor != null
        } else {
            // Keep paging enabled when an explore fallback is wired so exhausting personalized
            // home seamlessly transitions into global explore posts (mirrors iOS TimelineModel).
            (page.hasMore && nextCursor != null) || (exploreFetcher != null && items.isNotEmpty())
        }
        _state.update { current ->
            val rows = (confirmed.values.toList().asReversed() + items).distinctBy { it.id }
            current.copy(
                posts = rows.toPersistentList(),
                isLoading = false,
                isRefreshing = false,
                isLoadingMore = false,
                hasMore = canContinue,
                error = null,
                loadMoreError = null,
                isTrending = page.feedSource?.name == "Trending",
                usingExplore = fromExplore,
                hasLoadedOnce = true,
            )
        }
    }

    private fun handleFirstPageFailure(
        error: AppError,
        refreshing: Boolean,
    ) {
        val uiError = error.toFeedUiText()
        val hasExisting = _state.value.posts.isNotEmpty()
        _state.update {
            it.copy(
                isLoading = false,
                isRefreshing = false,
                isLoadingMore = false,
                error = if (refreshing && hasExisting) it.error else uiError,
            )
        }
        if (refreshing && hasExisting) {
            showError(uiError)
        }
    }

    private fun loadNextPage(isRetry: Boolean) {
        val snapshot = _state.value
        if (!snapshot.hasMore || snapshot.isLoading || snapshot.isRefreshing || snapshot.isLoadingMore) return
        if (!isRetry && snapshot.loadMoreError != null) return

        val request = generation
        val session = interactions.sessionVersion
        val currentCursor = lastCursor
        val currentlyExploring = usingExplore

        _state.update { it.copy(isLoadingMore = true, loadMoreError = null) }

        viewModelScope.launch {
            val outcome: AppResult<PageFetch, AppError> = withContext(dispatchers.io) {
                when {
                    currentlyExploring -> {
                        val fetcher = exploreFetcher ?: return@withContext AppResult.Success(
                            PageFetch(PagedResult.empty(), fromExplore = true, requestedCursor = currentCursor),
                        )
                        val cursor = currentCursor ?: return@withContext AppResult.Success(
                            PageFetch(PagedResult.empty(), fromExplore = true, requestedCursor = null),
                        )
                        when (val res = fetcher(cursor)) {
                            is AppResult.Success -> AppResult.Success(PageFetch(res.value, fromExplore = true, requestedCursor = cursor))
                            is AppResult.Failure -> res
                        }
                    }
                    currentCursor != null -> {
                        when (val res = feedRepository.fetchTimeline(currentCursor, refresh = false)) {
                            is AppResult.Success -> {
                                val homePage = res.value
                                val homeItems = homePage.items.filter { it.isRoot }.distinctBy { it.id }
                                val homeNext = homePage.nextCursor?.takeIf { it != currentCursor }
                                val homeExhausted = !homePage.hasMore || homeNext == null
                                if (homeExhausted && exploreFetcher != null) {
                                    // Personalized feed finished: immediately transition to explore page 1.
                                    when (val exploreRes = exploreFetcher.invoke(PageCursor.FirstPage)) {
                                        is AppResult.Success -> AppResult.Success(
                                            PageFetch(
                                                page = exploreRes.value.copy(
                                                    items = (homeItems + exploreRes.value.items).distinctBy { it.id }.toPersistentList(),
                                                ),
                                                fromExplore = true,
                                                requestedCursor = PageCursor.FirstPage,
                                            ),
                                        )
                                        is AppResult.Failure -> {
                                            // Keep already-fetched home tail if non-empty, and stay retryable for explore.
                                            if (homeItems.isNotEmpty()) {
                                                AppResult.Success(
                                                    PageFetch(
                                                        page = homePage.copy(nextCursor = null, hasMore = true),
                                                        fromExplore = false,
                                                        requestedCursor = currentCursor,
                                                        transitionPendingExplore = true,
                                                    ),
                                                )
                                            } else {
                                                exploreRes
                                            }
                                        }
                                    }
                                } else {
                                    AppResult.Success(PageFetch(homePage, fromExplore = false, requestedCursor = currentCursor))
                                }
                            }
                            is AppResult.Failure -> res
                        }
                    }
                    else -> {
                        val fetcher = exploreFetcher ?: return@withContext AppResult.Success(
                            PageFetch(PagedResult.empty(), fromExplore = true, requestedCursor = null),
                        )
                        when (val res = fetcher(PageCursor.FirstPage)) {
                            is AppResult.Success -> AppResult.Success(
                                PageFetch(res.value, fromExplore = true, requestedCursor = PageCursor.FirstPage),
                            )
                            is AppResult.Failure -> res
                        }
                    }
                }
            }

            if (request != generation || session != interactions.sessionVersion) return@launch

            when (outcome) {
                is AppResult.Success -> {
                    val fetch = outcome.value
                    val page = fetch.page
                    val items = page.items.filter { it.isRoot }.distinctBy { it.id }
                    interactions.seed(items + items.flatMap { it.replies }, session)
                    usingExplore = fetch.fromExplore
                    val advanced = page.nextCursor != null && page.nextCursor != fetch.requestedCursor
                    lastCursor = if (fetch.transitionPendingExplore) {
                        null
                    } else if (advanced) {
                        page.nextCursor
                    } else {
                        null
                    }
                    _state.update { current ->
                        val rows = (current.posts + items).distinctBy { it.id }
                        val grew = rows.size > current.posts.size
                        val moreAvailable = when {
                            fetch.transitionPendingExplore -> true
                            fetch.fromExplore -> page.hasMore && advanced && grew
                            else -> (page.hasMore && advanced && grew) || (exploreFetcher != null && grew)
                        }
                        current.copy(
                            posts = rows.toPersistentList(),
                            isLoadingMore = false,
                            hasMore = moreAvailable,
                            loadMoreError = null,
                            usingExplore = fetch.fromExplore,
                        )
                    }
                }
                is AppResult.Failure -> {
                    // Preserve `hasMore = true` and `lastCursor` so the user can retry (iOS bug #22).
                    _state.update { current ->
                        current.copy(
                            isLoadingMore = false,
                            loadMoreError = outcome.error.toFeedUiText(),
                        )
                    }
                }
            }
        }
    }

    private fun removePostLocally(postId: String) {
        confirmed.remove(postId)
        _state.update { current ->
            current.copy(posts = current.posts.filterNot { it.id == postId }.toPersistentList())
        }
    }

    private fun updatePostLocally(post: Post) {
        val session = interactions.sessionVersion
        interactions.seed(listOf(post), session)
        if (confirmed.containsKey(post.id)) confirmed[post.id] = post
        _state.update { current ->
            val updated = current.posts.map { existing -> if (existing.id == post.id) post else existing }
            current.copy(posts = updated.toPersistentList())
        }
    }

    private fun applyReplyAdded(postId: String) {
        _state.update { current ->
            val updated = current.posts.map { row ->
                val matches = (row.threadId == postId || row.id == postId) && row.isRoot
                if (matches) {
                    row.copy(engagement = row.engagement.copy(replyCount = row.engagement.replyCount + 1))
                } else {
                    row
                }
            }
            current.copy(posts = updated.toPersistentList())
        }
    }

    private fun showError(message: UiText) = sendEffect(Effect.ShowError(message))

    private fun sendEffect(effect: Effect) {
        viewModelScope.launch { _effect.send(effect) }
    }

    private data class PageFetch(
        val page: PagedResult<Post>,
        val fromExplore: Boolean,
        val requestedCursor: PageCursor?,
        val transitionPendingExplore: Boolean = false,
    )

    private companion object {
        const val MAX_CONFIRMED = 20
    }
}
