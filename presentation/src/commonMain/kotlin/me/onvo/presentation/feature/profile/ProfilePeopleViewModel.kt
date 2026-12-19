package me.onvo.presentation.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.onFailure
import me.onvo.core.result.onSuccess
import me.onvo.domain.common.PageCursor
import me.onvo.domain.feature.feed.PostInteractionStore
import me.onvo.domain.feature.profile.User
import me.onvo.domain.repository.FollowerAction
import me.onvo.domain.repository.UserRepository

data class PeoplePage(
    val rows: ImmutableList<User> = persistentListOf(),
    val cursor: PageCursor? = null,
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val hasMore: Boolean = false,
    val error: Boolean = false,
    val failedMore: Boolean = false,
)

data class ProfilePeopleState(
    val following: Boolean = false,
    val followers: PeoplePage = PeoplePage(),
    val followees: PeoplePage = PeoplePage(),
    val isOwnProfile: Boolean = false,
    val isRemoving: Boolean = false,
) {
    val page: PeoplePage get() = if (following) followees else followers
}

sealed interface ProfilePeopleEffect {
    data class ShowError(
        val message: String? = null,
    ) : ProfilePeopleEffect
}

class ProfilePeopleViewModel(
    private val repository: UserRepository,
    private val dispatchers: DispatcherProvider,
    private val interactions: PostInteractionStore? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(ProfilePeopleState())
    val state: StateFlow<ProfilePeopleState> = _state.asStateFlow()

    private val _effect = Channel<ProfilePeopleEffect>(Channel.BUFFERED)
    val effect: Flow<ProfilePeopleEffect> = _effect.receiveAsFlow()

    private var userId = ""
    private var generation = 0
    private val requests = mutableMapOf<Boolean, Int>()
    private val jobs = mutableMapOf<Boolean, Job>()

    fun open(
        id: String,
        following: Boolean,
    ) {
        if (id == userId) return
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        requests.clear()
        val identity = ++generation
        userId = id
        _state.value = ProfilePeopleState(following = following)
        viewModelScope.launch {
            val currentId = repository.currentUser.firstOrNull()?.user?.id
            if (identity == generation) {
                _state.update { it.copy(isOwnProfile = currentId != null && currentId == id) }
            }
        }
        load()
    }

    fun select(following: Boolean) {
        _state.update { it.copy(following = following) }
        if (!page(following).loaded && !page(following).loading) load()
    }

    fun retry() = load(more = state.value.page.failedMore)

    fun refresh() = load()

    fun more() {
        if (!state.value.page.error) load(more = true)
    }

    fun removeFollower(targetUserId: String) {
        val current = state.value
        if (current.isRemoving || !current.isOwnProfile || targetUserId.isBlank()) return
        val identity = generation
        _state.update { it.copy(isRemoving = true) }
        viewModelScope.launch {
            try {
                val result =
                    withContext(dispatchers.io) {
                        repository.manageFollower(targetUserId, FollowerAction.Remove)
                    }
                if (identity != generation) return@launch
                result
                    .onSuccess {
                        _state.update { s ->
                            val updatedRows = s.followers.rows.filterNot { it.id == targetUserId }.toPersistentList()
                            s.copy(
                                followers = s.followers.copy(rows = updatedRows),
                                isRemoving = false,
                            )
                        }
                        interactions?.relationshipsChanged()
                    }.onFailure { err ->
                        _state.update { it.copy(isRemoving = false) }
                        _effect.send(ProfilePeopleEffect.ShowError(err.extractMessage()))
                    }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (identity == generation) {
                    _state.update { it.copy(isRemoving = false) }
                    _effect.send(ProfilePeopleEffect.ShowError(null))
                }
            }
        }
    }

    private fun page(following: Boolean) = if (following) _state.value.followees else _state.value.followers

    private fun set(
        following: Boolean,
        page: PeoplePage,
    ) {
        _state.update { if (following) it.copy(followees = page) else it.copy(followers = page) }
    }

    private fun load(more: Boolean = false) {
        if (userId.isBlank()) return
        val following = state.value.following
        val current = page(following)
        if (more && (current.loading || !current.hasMore)) return
        jobs[following]?.cancel()
        val request = (requests[following] ?: 0) + 1
        requests[following] = request
        val identity = generation
        val id = userId
        val cursor = if (more) current.cursor ?: return else PageCursor.FirstPage
        set(following, current.copy(loading = true, error = false, failedMore = false))
        jobs[following] =
            viewModelScope.launch {
                try {
                    val result =
                        withContext(dispatchers.io) {
                            if (following) repository.fetchFollowing(id, cursor) else repository.fetchFollowers(id, cursor)
                        }
                    if (identity != generation || requests[following] != request) return@launch
                    result
                        .onSuccess { pageResult ->
                            val rows =
                                ((if (more) page(following).rows else emptyList()) + pageResult.items)
                                    .distinctBy { it.id }
                                    .toPersistentList()
                            set(
                                following,
                                PeoplePage(
                                    rows = rows,
                                    cursor = pageResult.nextCursor,
                                    loaded = true,
                                    hasMore = pageResult.hasMore && pageResult.nextCursor != null && pageResult.nextCursor != cursor,
                                ),
                            )
                        }.onFailure {
                            if (identity == generation && requests[following] == request) {
                                set(following, page(following).copy(loading = false, error = true, failedMore = more))
                            }
                        }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    if (identity == generation && requests[following] == request) {
                        set(following, page(following).copy(loading = false, error = true, failedMore = more))
                    }
                }
            }
    }
}

private fun AppError.extractMessage(): String? =
    when (this) {
        is AppError.Network.ClientError -> body?.takeIf { it.isNotBlank() }
        is AppError.Network.Conflict -> message?.takeIf { it.isNotBlank() }
        else -> null
    }
