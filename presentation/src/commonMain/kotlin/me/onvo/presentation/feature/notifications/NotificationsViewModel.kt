package me.onvo.presentation.feature.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlin.time.Instant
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
import me.onvo.domain.common.PageCursor
import me.onvo.domain.events.AppEvent
import me.onvo.domain.events.AppEvents
import me.onvo.domain.feature.feed.PostInteractionStore
import me.onvo.domain.feature.notifications.AppNotification
import me.onvo.domain.feature.notifications.NotificationDestination
import me.onvo.domain.feature.notifications.NotificationKind
import me.onvo.domain.feature.profile.User
import me.onvo.domain.repository.BlockingRepository
import me.onvo.domain.repository.FollowerAction
import me.onvo.domain.repository.NotificationFilter
import me.onvo.domain.repository.NotificationsRepository
import me.onvo.domain.repository.SettingsRepository
import me.onvo.domain.repository.StatusRepository
import me.onvo.domain.repository.UserRepository

interface NotificationsContract {
    data class State(
        val filter: NotificationFilter = NotificationFilter.All,
        val items: ImmutableList<AppNotification> = persistentListOf(),
        val isLoading: Boolean = false,
        val isRefreshing: Boolean = false,
        val isLoadingMore: Boolean = false,
        val hasMore: Boolean = false,
        val error: UiText? = null,
        val pendingReads: Set<String> = emptySet(),
        val followRequests: ImmutableList<User> = persistentListOf(),
        val hasMoreRequests: Boolean = false,
        val requestsFailed: Boolean = false,
        val updatingRequests: Boolean = false,
        val guestAvatarUrl: String? = null,
    ) {
        val showFollowRequests: Boolean
            get() = (filter == NotificationFilter.All || filter == NotificationFilter.Follows) &&
                (followRequests.isNotEmpty() || hasMoreRequests || requestsFailed)
    }

    sealed interface Intent {
        data object OnAppear : Intent
        data class SelectFilter(val filter: NotificationFilter) : Intent
        data object Refresh : Intent
        data object LoadMore : Intent
        data object Retry : Intent
        data class ItemClicked(val notification: AppNotification) : Intent
        data class MarkRead(val id: String) : Intent
        data class Remove(val id: String) : Intent
        data class Mute(val id: String) : Intent
        data class MuteActor(val userId: String, val username: String) : Intent
        data class TurnOff(val kind: NotificationKind) : Intent
        data class LoadFollowRequests(val more: Boolean = false) : Intent
        data class ReviewFollowRequest(val userId: String, val approve: Boolean) : Intent
    }

    sealed interface Effect {
        data class Open(val destination: NotificationDestination) : Effect
        data object ReadFailed : Effect
        data object ActionFailed : Effect
        data object Muted : Effect
        data class ActorMuted(val username: String) : Effect
        data object TurnedOff : Effect
        data class ShowError(val message: UiText) : Effect
    }
}

/**
 * Notifications feed ViewModel mirroring iOS `NotificationsModel` (`NotificationsView.swift`),
 * with fixes for bookmark notifications, error feedback on turn-off/mute/remove, optimistic
 * rollback, badge clearing via [StatusRepository], and integrated follow-request review.
 */
class NotificationsViewModel(
    private val repository: NotificationsRepository,
    private val dispatchers: DispatcherProvider,
    private val userRepository: UserRepository? = null,
    private val blockingRepository: BlockingRepository? = null,
    private val settingsRepository: SettingsRepository? = null,
    private val statusRepository: StatusRepository? = null,
    private val appEvents: AppEvents? = null,
    private val interactions: PostInteractionStore? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(NotificationsContract.State())
    val state: StateFlow<NotificationsContract.State> = _state.asStateFlow()

    private val _effect = Channel<NotificationsContract.Effect>(Channel.BUFFERED)
    val effect: Flow<NotificationsContract.Effect> = _effect.receiveAsFlow()

    private var loadJob: Job? = null
    private var generation = 0
    private var cursor: PageCursor? = null
    private var requestsCursor: PageCursor? = null
    private var failedAppend = false
    private var clearBadgeOnNextLoad = false

    // Only the acknowledged activity revision is read; a newer grouped event stays unread.
    private val acknowledgedReads = mutableMapOf<String, Instant>()
    private val removed = mutableSetOf<String>()
    private val changing = mutableSetOf<String>()

    init {
        load(initial = true)
        if (userRepository != null) {
            loadFollowRequests(more = false)
        }
        statusRepository?.let { repo ->
            viewModelScope.launch {
                repo.status.collect { status ->
                    _state.update { it.copy(guestAvatarUrl = status?.guestAvatarUrl) }
                }
            }
        }
    }

    fun onIntent(intent: NotificationsContract.Intent) {
        when (intent) {
            NotificationsContract.Intent.OnAppear -> {
                statusRepository?.markNotificationsSeen()
                if (state.value.isLoading || state.value.isRefreshing) {
                    clearBadgeOnNextLoad = true
                } else if (state.value.items.isEmpty()) {
                    load(initial = true, clearBadgeAfter = true)
                } else {
                    load(initial = false, append = false, clearBadgeAfter = true)
                }
                if (userRepository != null) {
                    loadFollowRequests(more = false)
                }
            }
            is NotificationsContract.Intent.SelectFilter -> {
                if (intent.filter == state.value.filter) return
                cursor = null
                failedAppend = false
                _state.update { current ->
                    current.copy(
                        filter = intent.filter,
                        items = persistentListOf(),
                        isLoading = false,
                        isRefreshing = false,
                        isLoadingMore = false,
                        hasMore = false,
                        error = null,
                    )
                }
                load(initial = true)
            }
            NotificationsContract.Intent.Refresh -> {
                statusRepository?.markNotificationsSeen()
                load(initial = false, append = false, clearBadgeAfter = true)
                if (userRepository != null) {
                    loadFollowRequests(more = false)
                }
            }
            NotificationsContract.Intent.LoadMore -> load(append = true)
            NotificationsContract.Intent.Retry -> load(append = failedAppend)
            is NotificationsContract.Intent.ItemClicked -> {
                val n = state.value.items.firstOrNull { it.id == intent.notification.id } ?: return
                val target = n.destination ?: return
                if (n.id in state.value.pendingReads) return
                _effect.trySend(NotificationsContract.Effect.Open(target))
                markRead(n)
            }
            is NotificationsContract.Intent.Remove -> removeNotification(intent.id)
            is NotificationsContract.Intent.Mute -> muteSource(intent.id)
            is NotificationsContract.Intent.MuteActor -> muteActor(intent.userId, intent.username)
            is NotificationsContract.Intent.TurnOff -> turnOff(intent.kind)
            is NotificationsContract.Intent.MarkRead ->
                state.value.items.firstOrNull { it.id == intent.id }?.let(::markRead)
            is NotificationsContract.Intent.LoadFollowRequests -> loadFollowRequests(more = intent.more)
            is NotificationsContract.Intent.ReviewFollowRequest ->
                reviewFollowRequest(intent.userId, intent.approve)
        }
    }

    private fun removeNotification(id: String) {
        val currentItems = state.value.items
        val idx = currentItems.indexOfFirst { it.id == id }
        if (idx < 0 || !changing.add(id)) return
        val removedItem = currentItems[idx]
        removed += id
        _state.update { s -> s.copy(items = s.items.filterNot { it.id == id }.toPersistentList()) }
        viewModelScope.launch {
            try {
                withContext(dispatchers.io) { repository.remove(id) }
                    .onFailure { error ->
                        removed -= id
                        restoreItem(removedItem, idx)
                        _effect.trySend(NotificationsContract.Effect.ActionFailed)
                        _effect.trySend(NotificationsContract.Effect.ShowError(error.toUiText()))
                    }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                removed -= id
                restoreItem(removedItem, idx)
                _effect.trySend(NotificationsContract.Effect.ActionFailed)
            } finally {
                changing.remove(id)
            }
        }
    }

    private fun muteSource(id: String) {
        val currentItems = state.value.items
        val idx = currentItems.indexOfFirst { it.id == id }
        if (idx < 0) return
        val item = currentItems[idx]
        val targetPostId = (item.destination as? NotificationDestination.Post)?.postId ?: return
        if (!changing.add(id)) return
        removed += id
        _state.update { s -> s.copy(items = s.items.filterNot { it.id == id }.toPersistentList()) }
        viewModelScope.launch {
            try {
                withContext(dispatchers.io) { repository.muteSource(targetPostId) }
                    .onSuccess {
                        _effect.trySend(NotificationsContract.Effect.Muted)
                    }
                    .onFailure { error ->
                        removed -= id
                        restoreItem(item, idx)
                        _effect.trySend(NotificationsContract.Effect.ActionFailed)
                        _effect.trySend(NotificationsContract.Effect.ShowError(error.toUiText()))
                    }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                removed -= id
                restoreItem(item, idx)
                _effect.trySend(NotificationsContract.Effect.ActionFailed)
            } finally {
                changing.remove(id)
            }
        }
    }

    private fun muteActor(
        userId: String,
        username: String,
    ) {
        val blocking = blockingRepository ?: return
        val key = "actor:$userId"
        if (!changing.add(key)) return
        viewModelScope.launch {
            try {
                withContext(dispatchers.io) { blocking.block(userId) }
                    .onSuccess {
                        interactions?.relationshipsChanged()
                        appEvents?.emit(AppEvent.RelationshipChanged)
                        _effect.trySend(NotificationsContract.Effect.ActorMuted(username))
                    }
                    .onFailure { error ->
                        _effect.trySend(NotificationsContract.Effect.ShowError(error.toUiText()))
                    }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _effect.trySend(NotificationsContract.Effect.ShowError(UiText.Resource("toast.networkError")))
            } finally {
                changing.remove(key)
            }
        }
    }

    private fun turnOff(kind: NotificationKind) {
        val settings = settingsRepository ?: return
        if (!hasPreference(kind)) return
        val key = "pref:${kind.name}"
        if (!changing.add(key)) return
        viewModelScope.launch {
            try {
                val prefsResult = withContext(dispatchers.io) { settings.fetchNotificationPrefs() }
                when (prefsResult) {
                    is AppResult.Failure -> {
                        _effect.trySend(NotificationsContract.Effect.ShowError(prefsResult.error.toUiText()))
                    }
                    is AppResult.Success -> {
                        val current = prefsResult.value
                        val updated = when (kind) {
                            NotificationKind.MessageReceived -> current.copy(notifyNewQuestion = false)
                            NotificationKind.NewFollower -> current.copy(notifyNewFollower = false)
                            NotificationKind.PostReply -> current.copy(notifyNewReply = false)
                            NotificationKind.PostLike -> current.copy(notifyNewLike = false)
                            NotificationKind.StoryLike -> current.copy(notifyStoryLike = false)
                            NotificationKind.StoryView -> current.copy(notifyStoryViews = false)
                            NotificationKind.Recommendation -> current.copy(notifyRecommendation = false)
                            else -> return@launch
                        }
                        withContext(dispatchers.io) { settings.setNotifications(updated) }
                            .onSuccess { _effect.trySend(NotificationsContract.Effect.TurnedOff) }
                            .onFailure { error ->
                                _effect.trySend(NotificationsContract.Effect.ShowError(error.toUiText()))
                            }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _effect.trySend(NotificationsContract.Effect.ShowError(UiText.Resource("toast.networkError")))
            } finally {
                changing.remove(key)
            }
        }
    }

    private fun loadFollowRequests(more: Boolean) {
        val users = userRepository ?: return
        if (state.value.updatingRequests) return
        val requestCursor = if (more) (requestsCursor ?: return) else PageCursor.FirstPage
        _state.update { it.copy(updatingRequests = true) }
        viewModelScope.launch {
            try {
                withContext(dispatchers.io) { users.fetchFollowRequests(requestCursor) }
                    .onSuccess { page ->
                        val next = page.nextCursor?.takeIf { page.hasMore && it != requestCursor }
                        requestsCursor = next
                        _state.update { current ->
                            val merged = if (more) (current.followRequests + page.items) else page.items
                            val deduped = merged.distinctBy { it.id }.toPersistentList()
                            if (next == null) {
                                statusRepository?.updateRequestCount(deduped.size)
                            }
                            current.copy(
                                followRequests = deduped,
                                hasMoreRequests = next != null,
                                requestsFailed = false,
                                updatingRequests = false,
                            )
                        }
                    }
                    .onFailure {
                        _state.update { it.copy(requestsFailed = true, updatingRequests = false) }
                    }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _state.update { it.copy(requestsFailed = true, updatingRequests = false) }
            }
        }
    }

    private fun reviewFollowRequest(
        userId: String,
        approve: Boolean,
    ) {
        val users = userRepository ?: return
        if (state.value.updatingRequests) return
        _state.update { it.copy(updatingRequests = true) }
        viewModelScope.launch {
            try {
                val action = if (approve) FollowerAction.Approve else FollowerAction.Decline
                withContext(dispatchers.io) { users.manageFollower(userId, action) }
                    .onSuccess {
                        val remaining = state.value.followRequests.filterNot { it.id == userId }.toPersistentList()
                        _state.update {
                            it.copy(
                                followRequests = remaining,
                                requestsFailed = false,
                                updatingRequests = false,
                            )
                        }
                        val previous = statusRepository?.status?.value?.counts?.pendingFollowRequests ?: 0
                        val nextCount = if (requestsCursor == null) {
                            remaining.size
                        } else {
                            maxOf(previous - 1, remaining.size + 1)
                        }
                        statusRepository?.updateRequestCount(nextCount)
                        if (approve) {
                            interactions?.relationshipsChanged()
                            appEvents?.emit(AppEvent.RelationshipChanged)
                        }
                    }
                    .onFailure { error ->
                        _state.update { it.copy(requestsFailed = true, updatingRequests = false) }
                        _effect.trySend(NotificationsContract.Effect.ShowError(error.toUiText()))
                    }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _state.update { it.copy(requestsFailed = true, updatingRequests = false) }
                _effect.trySend(NotificationsContract.Effect.ShowError(UiText.Resource("toast.networkError")))
            }
        }
    }

    private fun restoreItem(
        item: AppNotification,
        index: Int,
    ) {
        _state.update { s ->
            if (s.items.any { it.id == item.id }) return@update s
            val mutable = s.items.toMutableList()
            mutable.add(index.coerceIn(0, mutable.size), item)
            s.copy(items = mutable.toPersistentList())
        }
    }

    private fun load(
        initial: Boolean = false,
        append: Boolean = false,
        clearBadgeAfter: Boolean = false,
    ) {
        if (state.value.isLoading || state.value.isRefreshing || (append && state.value.isLoadingMore)) return
        if (append && (!state.value.hasMore || cursor == null)) return
        // Refresh supersedes pagination and rejects even non-cooperative stale results.
        loadJob?.cancel()
        val request = ++generation
        val filter = state.value.filter
        val requestCursor = if (append) cursor!! else PageCursor.Offset()
        _state.update {
            it.copy(
                isLoading = initial,
                isRefreshing = !initial && !append,
                isLoadingMore = append,
                error = null,
            )
        }
        loadJob = viewModelScope.launch {
            try {
                withContext(dispatchers.io) { repository.fetch(requestCursor, filter) }
                    .onSuccess { page ->
                        if (request != generation) return@onSuccess
                        cursor = page.nextCursor
                        failedAppend = false
                        _state.update { old ->
                            val incoming = page.items
                                .filterNot { it.id in removed }
                                .map { n ->
                                    if (acknowledgedReads[n.id] == n.updatedAt) n.copy(isRead = true) else n
                                }
                            val merged = ((if (append) old.items else emptyList()) + incoming)
                                .distinctBy { it.id }
                                .toPersistentList()
                            old.copy(
                                items = merged,
                                hasMore = page.hasMore && cursor != null && cursor != requestCursor,
                            )
                        }
                        if (clearBadgeAfter || clearBadgeOnNextLoad) {
                            clearBadgeOnNextLoad = false
                            statusRepository?.markNotificationsSeen()
                        }
                    }
                    .onFailure { if (request == generation) fail(append) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (request == generation) fail(append)
            } finally {
                if (request == generation) {
                    _state.update {
                        it.copy(isLoading = false, isRefreshing = false, isLoadingMore = false)
                    }
                }
            }
        }
    }

    private fun fail(append: Boolean) {
        failedAppend = append
        _state.update { it.copy(error = UiText.Resource("toast.networkError")) }
    }

    private fun markRead(n: AppNotification) {
        if (n.isRead || n.id in state.value.pendingReads) return
        _state.update { it.copy(pendingReads = it.pendingReads + n.id) }
        viewModelScope.launch {
            try {
                withContext(dispatchers.io) { repository.markRead(n.id, n.updatedAt.toString()) }
                    .onSuccess {
                        acknowledgedReads[n.id] = n.updatedAt
                        _state.update { current ->
                            current.copy(
                                items = current.items.map {
                                    if (it.id == n.id && it.updatedAt == n.updatedAt) it.copy(isRead = true) else it
                                }.toPersistentList(),
                            )
                        }
                    }
                    .onFailure { _effect.trySend(NotificationsContract.Effect.ReadFailed) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _effect.trySend(NotificationsContract.Effect.ReadFailed)
            } finally {
                _state.update { it.copy(pendingReads = it.pendingReads - n.id) }
            }
        }
    }

    private fun AppError.toUiText(): UiText = when (this) {
        is AppError.Network.ClientError -> body?.takeIf { it.isNotBlank() }?.let(UiText::DynamicString)
            ?: UiText.Resource("toast.networkError")
        is AppError.Network.Conflict -> message?.takeIf { it.isNotBlank() }?.let(UiText::DynamicString)
            ?: UiText.Resource("toast.networkError")
        else -> UiText.Resource("toast.networkError")
    }

    companion object {
        /** Matches iOS `NotificationsModel.hasPref(_:)` (repost/storyComment/bookmark have no dedicated pref). */
        fun hasPreference(kind: NotificationKind): Boolean = when (kind) {
            NotificationKind.MessageReceived,
            NotificationKind.NewFollower,
            NotificationKind.PostReply,
            NotificationKind.PostLike,
            NotificationKind.StoryLike,
            NotificationKind.StoryView,
            NotificationKind.Recommendation,
            -> true
            NotificationKind.Repost,
            NotificationKind.StoryReply,
            NotificationKind.Bookmark,
            NotificationKind.MentionInPost,
            NotificationKind.MentionInStory,
            NotificationKind.System,
            -> false
        }
    }
}
