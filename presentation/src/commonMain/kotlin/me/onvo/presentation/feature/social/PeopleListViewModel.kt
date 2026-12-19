package me.onvo.presentation.feature.social

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.onFailure
import me.onvo.core.result.onSuccess
import me.onvo.core.ui.UiText
import me.onvo.domain.common.PageCursor
import me.onvo.domain.feature.profile.User
import me.onvo.domain.repository.FeedRepository

enum class PeopleListTab {
    Likes,
    Reposts,
}

data class PeopleTabPageState(
    val users: ImmutableList<User> = persistentListOf(),
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasLoaded: Boolean = false,
    val hasMore: Boolean = true,
    val error: UiText? = null,
    val loadMoreError: UiText? = null,
)

interface PeopleListContract {
    data class State(
        val messageId: String = "",
        val selectedTab: PeopleListTab = PeopleListTab.Likes,
        val likes: PeopleTabPageState = PeopleTabPageState(),
        val reposts: PeopleTabPageState = PeopleTabPageState(),
    ) {
        val activePage: PeopleTabPageState
            get() = pageFor(selectedTab)

        fun pageFor(tab: PeopleListTab): PeopleTabPageState =
            when (tab) {
                PeopleListTab.Likes -> likes
                PeopleListTab.Reposts -> reposts
            }
    }

    sealed interface Intent {
        data class Bind(
            val messageId: String,
            val initialTab: PeopleListTab,
        ) : Intent

        data class TabSelected(
            val tab: PeopleListTab,
        ) : Intent

        data object LoadMore : Intent

        data object Retry : Intent

        data object RetryLoadMore : Intent
    }
}

class PeopleListViewModel(
    private val feedRepository: FeedRepository,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val _state = MutableStateFlow(PeopleListContract.State())
    val state: StateFlow<PeopleListContract.State> = _state.asStateFlow()

    private val cursors = mutableMapOf<PeopleListTab, PageCursor?>()
    private val jobs = mutableMapOf<PeopleListTab, Job>()
    private var generation = 0

    fun onIntent(intent: PeopleListContract.Intent) {
        when (intent) {
            is PeopleListContract.Intent.Bind -> bind(intent.messageId, intent.initialTab)
            is PeopleListContract.Intent.TabSelected -> selectTab(intent.tab)
            PeopleListContract.Intent.LoadMore -> loadNextPage(_state.value.selectedTab, retry = false)
            PeopleListContract.Intent.Retry -> loadFirstPage(_state.value.selectedTab)
            PeopleListContract.Intent.RetryLoadMore -> loadNextPage(_state.value.selectedTab, retry = true)
        }
    }

    private fun bind(
        messageId: String,
        initialTab: PeopleListTab,
    ) {
        val current = _state.value
        if (current.messageId == messageId) {
            val page = current.pageFor(current.selectedTab)
            if (!page.hasLoaded && !page.isLoading) {
                loadFirstPage(current.selectedTab)
            }
            return
        }
        generation++
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        cursors.clear()
        _state.value =
            PeopleListContract.State(
                messageId = messageId,
                selectedTab = initialTab,
            )
        loadFirstPage(initialTab)
    }

    private fun selectTab(tab: PeopleListTab) {
        val current = _state.value
        if (current.selectedTab == tab) return
        _state.update { it.copy(selectedTab = tab) }
        val target = _state.value.pageFor(tab)
        if (!target.hasLoaded && !target.isLoading) {
            loadFirstPage(tab)
        }
    }

    private fun loadFirstPage(tab: PeopleListTab) {
        val messageId = _state.value.messageId
        if (messageId.isBlank()) return
        jobs[tab]?.cancel()
        val requestGeneration = generation
        cursors[tab] = null
        updateTab(tab) {
            it.copy(
                isLoading = true,
                isLoadingMore = false,
                error = null,
                loadMoreError = null,
            )
        }
        jobs[tab] =
            viewModelScope.launch {
                fetchPage(tab, messageId, PageCursor.FirstPage)
                    .onSuccess { page ->
                        if (requestGeneration != generation) return@onSuccess
                        cursors[tab] = page.nextCursor
                        updateTab(tab) {
                            it.copy(
                                users = page.items.distinctBy { u -> u.id }.toPersistentList(),
                                isLoading = false,
                                hasLoaded = true,
                                hasMore = page.hasMore && page.nextCursor != null,
                                error = null,
                                loadMoreError = null,
                            )
                        }
                    }.onFailure { error ->
                        if (requestGeneration != generation) return@onFailure
                        updateTab(tab) {
                            it.copy(
                                isLoading = false,
                                error = errorToUiText(error),
                            )
                        }
                    }
            }
    }

    private fun loadNextPage(
        tab: PeopleListTab,
        retry: Boolean,
    ) {
        val current = _state.value
        val messageId = current.messageId
        if (messageId.isBlank()) return
        val pageState = current.pageFor(tab)
        if (pageState.isLoading || pageState.isLoadingMore || !pageState.hasMore) return
        if (!retry && pageState.loadMoreError != null) return
        val cursor = cursors[tab] ?: return
        val requestGeneration = generation
        updateTab(tab) { it.copy(isLoadingMore = true, loadMoreError = null) }
        jobs[tab] =
            viewModelScope.launch {
                fetchPage(tab, messageId, cursor)
                    .onSuccess { page ->
                        if (requestGeneration != generation) return@onSuccess
                        cursors[tab] = page.nextCursor
                        updateTab(tab) { existing ->
                            val seen = existing.users.mapTo(HashSet()) { it.id }
                            val appended = page.items.filter { seen.add(it.id) }
                            existing.copy(
                                users = (existing.users + appended).toPersistentList(),
                                isLoadingMore = false,
                                hasMore = page.hasMore && page.nextCursor != null,
                                loadMoreError = null,
                            )
                        }
                    }.onFailure { error ->
                        if (requestGeneration != generation) return@onFailure
                        updateTab(tab) {
                            it.copy(
                                isLoadingMore = false,
                                loadMoreError = errorToUiText(error),
                            )
                        }
                    }
            }
    }

    private suspend fun fetchPage(
        tab: PeopleListTab,
        messageId: String,
        cursor: PageCursor,
    ) = withContext(dispatchers.io) {
        when (tab) {
            PeopleListTab.Likes -> feedRepository.fetchPostLikers(messageId, cursor)
            PeopleListTab.Reposts -> feedRepository.fetchReposters(messageId, cursor)
        }
    }

    private fun updateTab(
        tab: PeopleListTab,
        transform: (PeopleTabPageState) -> PeopleTabPageState,
    ) {
        _state.update { current ->
            when (tab) {
                PeopleListTab.Likes -> current.copy(likes = transform(current.likes))
                PeopleListTab.Reposts -> current.copy(reposts = transform(current.reposts))
            }
        }
    }

    private fun errorToUiText(error: AppError): UiText =
        when (error) {
            is AppError.Network.ClientError ->
                error.body?.takeIf { it.isNotBlank() }?.let { UiText.DynamicString(it) }
                    ?: UiText.Resource("toast.networkError")
            else -> UiText.Resource("toast.networkError")
        }
}
