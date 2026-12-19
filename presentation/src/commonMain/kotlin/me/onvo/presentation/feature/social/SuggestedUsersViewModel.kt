package me.onvo.presentation.feature.social

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.ImmutableList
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
import me.onvo.core.result.AppResult
import me.onvo.core.result.onFailure
import me.onvo.core.result.onSuccess
import me.onvo.domain.feature.profile.User
import me.onvo.domain.repository.FollowState
import me.onvo.domain.repository.SearchRepository
import me.onvo.domain.repository.UserRepository

interface SuggestedUsersContract {
    data class State(
        val users: ImmutableList<User> = persistentListOf(),
        val isLoading: Boolean = false,
        val pendingFollowIds: Set<String> = emptySet(),
        val currentUserId: String? = null,
    )

    sealed interface Intent {
        data object Load : Intent

        data class FollowToggled(
            val userId: String,
        ) : Intent
    }

    sealed interface Effect {
        data object FollowUpdated : Effect

        data object FollowFailed : Effect
    }
}

class SuggestedUsersViewModel(
    private val searchRepository: SearchRepository,
    private val userRepository: UserRepository,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val _state = MutableStateFlow(SuggestedUsersContract.State())
    val state: StateFlow<SuggestedUsersContract.State> = _state.asStateFlow()

    private val _effect = Channel<SuggestedUsersContract.Effect>(Channel.BUFFERED)
    val effect: Flow<SuggestedUsersContract.Effect> = _effect.receiveAsFlow()

    private var followVersion = 0L
    private val confirmedFollows = mutableMapOf<String, Pair<Long, FollowState>>()

    init {
        viewModelScope.launch {
            userRepository.currentUser.collect { current ->
                _state.update { it.copy(currentUserId = current?.user?.id) }
            }
        }
    }

    fun onIntent(intent: SuggestedUsersContract.Intent) {
        when (intent) {
            SuggestedUsersContract.Intent.Load -> load()
            is SuggestedUsersContract.Intent.FollowToggled -> toggleFollow(intent.userId)
        }
    }

    private fun load() {
        val current = _state.value
        if (current.users.isNotEmpty() || current.isLoading) return
        _state.update { it.copy(isLoading = true) }
        val relationshipsAtStart = followVersion
        viewModelScope.launch {
            withContext(dispatchers.io) { searchRepository.suggestedUsers(limit = CAROUSEL_LIMIT) }
                .onSuccess { fetched ->
                    _state.update { s ->
                        val merged =
                            fetched
                                .distinctBy { it.id }
                                .filter { it.id != s.currentUserId }
                                .map { user ->
                                    confirmedFollows[user.id]
                                        ?.takeIf { it.first > relationshipsAtStart }
                                        ?.let {
                                            user.copy(
                                                isFollowing = it.second.following,
                                                followRequested = it.second.requested,
                                            )
                                        } ?: user
                                }.toPersistentList()
                        s.copy(users = merged, isLoading = false)
                    }
                }.onFailure {
                    _state.update { it.copy(isLoading = false) }
                }
        }
    }

    private fun toggleFollow(userId: String) {
        val current = _state.value
        if (userId in current.pendingFollowIds) return
        val target = current.users.firstOrNull { it.id == userId } ?: return
        val newFollowing = !target.isFollowing && !target.followRequested
        _state.update { it.copy(pendingFollowIds = it.pendingFollowIds + userId) }
        viewModelScope.launch {
            val result =
                withContext(dispatchers.io) {
                    if (newFollowing) userRepository.follow(userId) else userRepository.unfollow(userId)
                }
            if (result is AppResult.Success) {
                confirmedFollows[userId] = ++followVersion to result.value
                _state.update { s ->
                    s.copy(
                        users =
                            s.users
                                .map {
                                    if (it.id == userId) {
                                        it.copy(
                                            isFollowing = result.value.following,
                                            followRequested = result.value.requested,
                                        )
                                    } else {
                                        it
                                    }
                                }.toPersistentList(),
                    )
                }
                _effect.send(SuggestedUsersContract.Effect.FollowUpdated)
            } else {
                _effect.send(SuggestedUsersContract.Effect.FollowFailed)
            }
            _state.update { it.copy(pendingFollowIds = it.pendingFollowIds - userId) }
        }
    }

    companion object {
        const val CAROUSEL_LIMIT = 10
    }
}
