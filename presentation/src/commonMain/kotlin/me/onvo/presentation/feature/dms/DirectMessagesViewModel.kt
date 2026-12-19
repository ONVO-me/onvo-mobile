package me.onvo.presentation.feature.dms

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.result.AppResult
import me.onvo.domain.common.PageCursor
import me.onvo.domain.repository.DirectConversation
import me.onvo.domain.repository.DirectMessagesRepository

/**
 * Private 1:1 DM conversation list, ordered by most recent activity.
 * Mirrors iOS `DMConversationsView.swift` with cursor pagination, deduplication,
 * pull-to-refresh, and distinct empty vs. retryable error states.
 */
class DirectMessagesViewModel(
    private val repository: DirectMessagesRepository,
    private val unreadStore: DirectMessagesUnreadStore,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    data class State(
        val conversations: ImmutableList<DirectConversation> = persistentListOf(),
        val isLoading: Boolean = false,
        val isRefreshing: Boolean = false,
        val isLoadingMore: Boolean = false,
        val hasMore: Boolean = true,
        val loadedOnce: Boolean = false,
        val failed: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private var nextCursor: PageCursor? = null
    private var loadJob: Job? = null
    private var generation: Int = 0

    fun loadInitial() {
        if (_state.value.loadedOnce || _state.value.isLoading) return
        load(reset = true, refreshing = false)
    }

    fun refresh() {
        load(reset = true, refreshing = _state.value.conversations.isNotEmpty())
    }

    fun loadMore() {
        val current = _state.value
        if (!current.hasMore || current.isLoading || current.isRefreshing || current.isLoadingMore) return
        if (nextCursor == null) return
        load(reset = false, refreshing = false)
    }

    fun retry() {
        val current = _state.value
        if (current.isLoading || current.isRefreshing || current.isLoadingMore) return
        val reset = current.conversations.isEmpty() || nextCursor == null
        load(reset = reset, refreshing = false)
    }

    private fun load(
        reset: Boolean,
        refreshing: Boolean,
    ) {
        val requestCursor = if (reset) PageCursor.FirstPage else (nextCursor ?: return)
        if (reset) {
            loadJob?.cancel()
            nextCursor = null
        }
        val token = ++generation
        _state.update { current ->
            current.copy(
                isLoading = reset && !refreshing && current.conversations.isEmpty(),
                isRefreshing = reset && refreshing,
                isLoadingMore = !reset,
                failed = false,
            )
        }
        loadJob = viewModelScope.launch {
            try {
                val result = withContext(dispatchers.io) { repository.conversations(requestCursor) }
                if (token != generation) return@launch
                when (result) {
                    is AppResult.Success -> {
                        val page = result.value
                        val resolvedNext = page.nextCursor?.takeIf { page.hasMore && it != requestCursor }
                        nextCursor = resolvedNext
                        _state.update { current ->
                            val merged = if (reset) page.items else (current.conversations + page.items)
                            current.copy(
                                conversations = merged.distinctBy { it.userId }.toPersistentList(),
                                isLoading = false,
                                isRefreshing = false,
                                isLoadingMore = false,
                                hasMore = resolvedNext != null,
                                loadedOnce = true,
                                failed = false,
                            )
                        }
                        if (reset) {
                            launch { unreadStore.refresh() }
                        }
                    }
                    is AppResult.Failure -> {
                        _state.update { current ->
                            current.copy(
                                isLoading = false,
                                isRefreshing = false,
                                isLoadingMore = false,
                                loadedOnce = true,
                                failed = true,
                            )
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (token != generation) return@launch
                _state.update { current ->
                    current.copy(
                        isLoading = false,
                        isRefreshing = false,
                        isLoadingMore = false,
                        loadedOnce = true,
                        failed = true,
                    )
                }
            }
        }
    }
}
