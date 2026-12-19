package me.onvo.presentation.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.persistentListOf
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
import me.onvo.domain.feature.feed.PostCategory
import me.onvo.domain.feature.feed.PostInteractionStore
import me.onvo.domain.repository.FeedRepository
import me.onvo.presentation.feature.home.ThreadListContract.Effect
import me.onvo.presentation.feature.home.ThreadListContract.Intent
import me.onvo.presentation.feature.home.ThreadListContract.State

/**
 * Shared cursor-paginated feed ViewModel backing Bookmarks and Category feeds (ports iOS
 * `ThreadListModel.swift`). Fixes the iOS pagination bug where transient load-more failures
 * permanently disabled `hasMore`: failures now set [State.loadMoreError] and stay retryable.
 */
class ThreadListViewModel(
    private val feedRepository: FeedRepository,
    private val interactions: PostInteractionStore,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private val _effect = Channel<Effect>(Channel.BUFFERED)
    val effect: Flow<Effect> = _effect.receiveAsFlow()

    private var activeSource: ThreadListSource? = null
    private var lastCursor: PageCursor? = PageCursor.FirstPage
    private var generation: Int = 0

    init {
        viewModelScope.launch {
            interactions.posts.collect { cache ->
                if (cache.isEmpty()) {
                    if (_state.value.posts.isNotEmpty()) {
                        generation++
                        lastCursor = PageCursor.FirstPage
                        _state.update { it.copy(posts = persistentListOf(), hasMore = false) }
                    }
                } else {
                    _state.update { current ->
                        val rows = current.posts.mapNotNull { cache[it.id] }
                        if (rows == current.posts) current else current.copy(posts = rows.toPersistentList())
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
                    activeSource?.let { loadPage(it, reset = true, refreshing = true) }
                } else {
                    session = interactions.sessionVersion
                    generation++
                    lastCursor = PageCursor.FirstPage
                    _state.value = State(source = activeSource)
                }
            }
        }
    }

    fun onIntent(intent: Intent) {
        when (intent) {
            is Intent.Load -> {
                val switching = activeSource != intent.source
                if (!switching && (_state.value.isLoading || _state.value.hasLoadedOnce)) return
                activeSource = intent.source
                if (switching) {
                    lastCursor = PageCursor.FirstPage
                    _state.value = State(source = intent.source)
                }
                loadPage(intent.source, reset = true, refreshing = false)
            }
            Intent.Refresh -> {
                val source = activeSource ?: return
                loadPage(source, reset = true, refreshing = true)
            }
            Intent.LoadMore -> {
                val source = activeSource ?: return
                if (_state.value.loadMoreError != null) return
                loadPage(source, reset = false, refreshing = false)
            }
            Intent.RetryLoadMore -> {
                val source = activeSource ?: return
                loadPage(source, reset = false, refreshing = false)
            }
            is Intent.LikeToggled -> viewModelScope.launch {
                interactions.toggleLike(intent.postId).onFailure { sendError(it.toFeedUiText()) }
            }
            is Intent.BookmarkToggled -> viewModelScope.launch {
                interactions.toggleBookmark(intent.postId).onFailure { sendError(it.toFeedUiText()) }
            }
            is Intent.RepostToggled -> viewModelScope.launch {
                interactions.toggleRepost(intent.postId).onFailure { sendError(it.toFeedUiText()) }
            }
            is Intent.PostDeleted -> _state.update { current ->
                current.copy(posts = current.posts.filterNot { it.id == intent.postId }.toPersistentList())
            }
            is Intent.PostUpdated -> {
                interactions.seed(listOf(intent.post), interactions.sessionVersion)
                _state.update { current ->
                    current.copy(
                        posts = current.posts.map { row -> if (row.id == intent.post.id) intent.post else row }.toPersistentList(),
                    )
                }
            }
            is Intent.AuthorMuted -> interactions.removeAuthor(intent.authorId)
            is Intent.ReplyAdded -> _state.update { current ->
                val updated = current.posts.map { row ->
                    val matches = (row.threadId == intent.postId || row.id == intent.postId) && row.isRoot
                    if (matches) {
                        row.copy(engagement = row.engagement.copy(replyCount = row.engagement.replyCount + 1))
                    } else {
                        row
                    }
                }
                current.copy(posts = updated.toPersistentList())
            }
        }
    }

    private fun loadPage(
        source: ThreadListSource,
        reset: Boolean,
        refreshing: Boolean,
    ) {
        val snapshot = _state.value
        if (!reset && (!snapshot.hasMore || snapshot.isLoading || snapshot.isRefreshing || snapshot.isLoadingMore)) return
        val cursor = if (reset) PageCursor.FirstPage else (lastCursor ?: return)
        val request = if (reset) ++generation else generation
        val session = interactions.sessionVersion

        _state.update {
            it.copy(
                source = source,
                isLoading = reset && it.posts.isEmpty(),
                isRefreshing = reset && refreshing && it.posts.isNotEmpty(),
                isLoadingMore = !reset,
                error = if (reset && (!refreshing || it.posts.isEmpty())) null else it.error,
                loadMoreError = null,
            )
        }

        viewModelScope.launch {
            val result = withContext(dispatchers.io) { fetchSource(source, cursor) }
            if (request != generation || session != interactions.sessionVersion) return@launch

            when (result) {
                is AppResult.Success -> {
                    val page = result.value
                    val items = page.items.distinctBy { it.id }
                    interactions.seed(items + items.flatMap { it.replies }, session)
                    val advanced = page.nextCursor != null && page.nextCursor != cursor
                    lastCursor = if (advanced) page.nextCursor else null
                    _state.update { current ->
                        val rows = if (reset) items else (current.posts + items).distinctBy { it.id }
                        val grew = reset || rows.size > current.posts.size
                        current.copy(
                            posts = rows.toPersistentList(),
                            isLoading = false,
                            isRefreshing = false,
                            isLoadingMore = false,
                            hasMore = page.hasMore && advanced && grew,
                            error = null,
                            loadMoreError = null,
                            hasLoadedOnce = true,
                        )
                    }
                }
                is AppResult.Failure -> {
                    val uiError = result.error.toFeedUiText()
                    if (reset) {
                        val hasExisting = _state.value.posts.isNotEmpty()
                        _state.update {
                            it.copy(
                                isLoading = false,
                                isRefreshing = false,
                                isLoadingMore = false,
                                error = if (refreshing && hasExisting) it.error else uiError,
                            )
                        }
                        if (refreshing && hasExisting) sendError(uiError)
                    } else {
                        // Stay retryable on transient pagination errors (fixes iOS ThreadListModel bug).
                        _state.update {
                            it.copy(
                                isLoadingMore = false,
                                loadMoreError = uiError,
                            )
                        }
                    }
                }
            }
        }
    }

    private suspend fun fetchSource(
        source: ThreadListSource,
        cursor: PageCursor,
    ): AppResult<PagedResult<Post>, AppError> = when (source) {
        ThreadListSource.Bookmarks -> feedRepository.fetchBookmarks(cursor)
        is ThreadListSource.Category -> {
            val category = PostCategory.entries.firstOrNull { it.slug == source.slug }
            if (category != null) {
                feedRepository.fetchCategoryFeed(category, cursor)
            } else {
                AppResult.Failure(AppError.Network.ClientError(404))
            }
        }
    }

    private fun sendError(message: UiText) {
        viewModelScope.launch { _effect.send(Effect.ShowError(message)) }
    }
}
