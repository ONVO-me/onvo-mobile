package me.onvo.presentation.feature.search

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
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
import me.onvo.core.result.onSuccess
import me.onvo.core.ui.UiText
import me.onvo.domain.feature.profile.User
import me.onvo.domain.repository.FollowState
import me.onvo.domain.repository.SearchRepository
import me.onvo.domain.repository.UserRepository

interface SearchContract {
    data class State(
        val query: String = "",
        val suggested: ImmutableList<User> = persistentListOf(),
        val suggestedLoading: Boolean = false,
        val suggestedError: UiText? = null,
        val results: ImmutableList<User> = persistentListOf(),
        val isLoading: Boolean = false,
        val error: UiText? = null,
        val pendingFollowIds: Set<String> = emptySet(),
        val currentUserId: String? = null,
    )

    sealed interface Intent {
        data class QueryChanged(
            val query: String,
        ) : Intent

        data object RetrySearch : Intent

        data class LoadSuggested(
            val force: Boolean = false,
        ) : Intent

        data class CategoryClicked(
            val slug: String,
        ) : Intent

        data class UserClicked(
            val userId: String,
        ) : Intent

        data class FollowToggled(
            val userId: String,
        ) : Intent
    }

    sealed interface Effect {
        data object FollowFailed : Effect

        data object FollowUpdated : Effect

        data class NavigateToProfile(
            val userId: String,
        ) : Effect

        data class NavigateToCategory(
            val slug: String,
        ) : Effect
    }
}

class SearchViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val repository: SearchRepository,
    private val userRepository: UserRepository,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val _state =
        MutableStateFlow(
            SearchContract.State(query = savedStateHandle.get<String>(KEY_QUERY).orEmpty()),
        )
    val state: StateFlow<SearchContract.State> = _state.asStateFlow()

    private val _effect = Channel<SearchContract.Effect>(Channel.BUFFERED)
    val effect: Flow<SearchContract.Effect> = _effect.receiveAsFlow()

    private var searchJob: Job? = null
    private var suggestedJob: Job? = null
    private var searchVersion = 0
    private var suggestedVersion = 0
    private var followVersion = 0L
    private val confirmedFollows = mutableMapOf<String, Pair<Long, FollowState>>()

    init {
        viewModelScope.launch {
            userRepository.currentUser.collect { current ->
                _state.update { it.copy(currentUserId = current?.user?.id) }
            }
        }
        val restored = _state.value.query.trim()
        if (restored.isNotEmpty()) {
            scheduleSearch(restored, debounce = false)
        }
    }

    fun onIntent(intent: SearchContract.Intent) {
        when (intent) {
            is SearchContract.Intent.QueryChanged -> {
                savedStateHandle[KEY_QUERY] = intent.query
                _state.update { it.copy(query = intent.query) }
                scheduleSearch(intent.query.trim(), debounce = true)
            }
            SearchContract.Intent.RetrySearch -> {
                val trimmed = _state.value.query.trim()
                if (trimmed.isNotEmpty()) {
                    scheduleSearch(trimmed, debounce = false)
                }
            }
            is SearchContract.Intent.LoadSuggested -> loadSuggested(force = intent.force)
            is SearchContract.Intent.CategoryClicked ->
                viewModelScope.launch {
                    _effect.send(SearchContract.Effect.NavigateToCategory(intent.slug))
                }
            is SearchContract.Intent.UserClicked ->
                viewModelScope.launch {
                    _effect.send(SearchContract.Effect.NavigateToProfile(intent.userId))
                }
            is SearchContract.Intent.FollowToggled -> toggleFollow(intent.userId)
        }
    }

    private fun loadSuggested(force: Boolean) {
        val current = _state.value
        if (!force && (current.suggested.isNotEmpty() || current.suggestedLoading)) return
        suggestedJob?.cancel()
        val request = ++suggestedVersion
        _state.update { it.copy(suggestedLoading = true, suggestedError = null) }
        suggestedJob =
            viewModelScope.launch {
                val relationshipsAtStart = followVersion
                withContext(dispatchers.io) { repository.suggestedUsers(limit = SUGGESTED_LIMIT) }
                    .onSuccess { users ->
                        if (request != suggestedVersion) return@onSuccess
                        _state.update { s ->
                            s.copy(
                                suggested = mergeConfirmedFollows(users, relationshipsAtStart),
                                suggestedLoading = false,
                                suggestedError = null,
                            )
                        }
                    }.onFailure { error ->
                        if (request == suggestedVersion) {
                            _state.update { s ->
                                s.copy(
                                    suggestedLoading = false,
                                    suggestedError = errorToUiText(error),
                                )
                            }
                        }
                    }
            }
    }

    private fun toggleFollow(userId: String) {
        val current = _state.value
        if (userId in current.pendingFollowIds) return
        val target =
            current.results.firstOrNull { it.id == userId }
                ?: current.suggested.firstOrNull { it.id == userId }
                ?: return
        val newFollowing = !target.isFollowing && !target.followRequested
        _state.update { it.copy(pendingFollowIds = it.pendingFollowIds + userId) }
        viewModelScope.launch {
            val result =
                withContext(dispatchers.io) {
                    if (newFollowing) userRepository.follow(userId) else userRepository.unfollow(userId)
                }
            if (result is AppResult.Success) {
                confirmedFollows[userId] = ++followVersion to result.value
                _state.update { currentState ->
                    currentState.copy(
                        results = applyFollowState(currentState.results, userId, result.value),
                        suggested = applyFollowState(currentState.suggested, userId, result.value),
                    )
                }
                _effect.send(SearchContract.Effect.FollowUpdated)
            } else {
                _effect.send(SearchContract.Effect.FollowFailed)
            }
            _state.update { it.copy(pendingFollowIds = it.pendingFollowIds - userId) }
        }
    }

    private fun scheduleSearch(
        trimmedQuery: String,
        debounce: Boolean,
    ) {
        searchJob?.cancel()
        val request = ++searchVersion
        if (trimmedQuery.isEmpty()) {
            _state.update { it.copy(results = persistentListOf(), isLoading = false, error = null) }
            return
        }
        _state.update { it.copy(isLoading = true, error = null) }
        searchJob =
            viewModelScope.launch {
                if (debounce) {
                    delay(DEBOUNCE_MS)
                    if (request != searchVersion) return@launch
                }
                val relationshipsAtStart = followVersion
                withContext(dispatchers.io) { repository.searchUsers(trimmedQuery) }
                    .onSuccess { users ->
                        if (request != searchVersion) return@onSuccess
                        _state.update { current ->
                            current.copy(
                                results = mergeConfirmedFollows(users, relationshipsAtStart),
                                isLoading = false,
                                error = null,
                            )
                        }
                    }.onFailure { error ->
                        if (request == searchVersion) {
                            _state.update { s ->
                                s.copy(
                                    results = persistentListOf(),
                                    isLoading = false,
                                    error = errorToUiText(error),
                                )
                            }
                        }
                    }
            }
    }

    private fun mergeConfirmedFollows(
        users: ImmutableList<User>,
        relationshipsAtStart: Long,
    ): ImmutableList<User> =
        users
            .distinctBy { it.id }
            .map { user ->
                confirmedFollows[user.id]
                    ?.takeIf { it.first > relationshipsAtStart }
                    ?.let { user.copy(isFollowing = it.second.following, followRequested = it.second.requested) }
                    ?: user
            }.toPersistentList()

    private fun applyFollowState(
        list: ImmutableList<User>,
        userId: String,
        followState: FollowState,
    ): ImmutableList<User> {
        if (list.none { it.id == userId }) return list
        return list
            .map {
                if (it.id == userId) {
                    it.copy(isFollowing = followState.following, followRequested = followState.requested)
                } else {
                    it
                }
            }.toPersistentList()
    }

    private fun errorToUiText(error: AppError): UiText =
        when (error) {
            is AppError.Network.ClientError ->
                error.body?.takeIf { it.isNotBlank() }?.let { UiText.DynamicString(it) }
                    ?: UiText.Resource("toast.networkError")
            else -> UiText.Resource("toast.networkError")
        }

    companion object {
        private const val KEY_QUERY = "search.query"
        const val DEBOUNCE_MS = 280L
        const val SUGGESTED_LIMIT = 12
    }
}
