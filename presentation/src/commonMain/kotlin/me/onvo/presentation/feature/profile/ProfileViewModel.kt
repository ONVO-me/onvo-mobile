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
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.onFailure
import me.onvo.core.result.onSuccess
import me.onvo.core.ui.UiText
import me.onvo.domain.common.PageCursor
import me.onvo.domain.feature.feed.Post
import me.onvo.domain.feature.feed.PostInteractionStore
import me.onvo.domain.feature.profile.User
import me.onvo.domain.feature.stories.Story
import me.onvo.domain.repository.BlockingRepository
import me.onvo.domain.repository.FeedRepository
import me.onvo.domain.repository.StoriesRepository
import me.onvo.domain.repository.UserRepository

interface ProfileContract {
    /**
     * Profile load lifecycle (mirrors iOS `ProfileModel.LoadState`).
     * [NotFound] represents HTTP 404 (account missing, suspended, deactivated, or deleted)
     * and intentionally has no retry action. [Failed] is a retryable error.
     */
    sealed interface LoadState {
        data object Loading : LoadState

        data object Loaded : LoadState

        data object NotFound : LoadState

        data class Failed(
            val message: String? = null,
        ) : LoadState
    }

    /** Threads-section lifecycle, independent of header load. */
    enum class ThreadsState { Loading, Content, Empty, Error }

    data class State(
        val loadState: LoadState = LoadState.Loading,
        val user: User = User.EMPTY,
        val posts: ImmutableList<Post> = persistentListOf(),
        val stories: ImmutableList<Story> = persistentListOf(),
        val postsLoading: Boolean = false,
        val postsFailed: Boolean = false,
        val isRefreshing: Boolean = false,
        val isLoadingMore: Boolean = false,
        val hasMore: Boolean = false,
        val error: UiText? = null,
        val isSelf: Boolean = false,
        val isActing: Boolean = false,
        val updatingFollow: Boolean = false,
    ) {
        val isLoading: Boolean
            get() = loadState is LoadState.Loading

        val plusActive: Boolean
            get() = user.hasPlus

        val isLocked: Boolean
            get() = user.isPrivate && !isSelf && !user.isFollowing

        val isBlockedOrMuted: Boolean
            get() = user.isMuted || user.isBlocked

        val hasActiveStory: Boolean
            get() = stories.isNotEmpty() && !isLocked && !isBlockedOrMuted

        val allStoriesSeen: Boolean
            get() = stories.isNotEmpty() && stories.all { it.viewerHasViewed }

        val threadsState: ThreadsState
            get() =
                when {
                    posts.isNotEmpty() -> ThreadsState.Content
                    postsFailed -> ThreadsState.Error
                    postsLoading -> ThreadsState.Loading
                    else -> ThreadsState.Empty
                }
    }

    sealed interface Intent {
        data class Open(
            val userId: String? = null,
            val username: String? = null,
        ) : Intent

        data object Refresh : Intent

        data object LoadMore : Intent

        data object RetryThreads : Intent

        data object FollowToggle : Intent

        /** Block = mute on v3/iOS. */
        data object ToggleMute : Intent

        /** Legacy alias for [ToggleMute]. */
        data object BlockClicked : Intent

        data class RemoveThread(
            val postId: String,
        ) : Intent

        data class UpdateThread(
            val post: Post,
        ) : Intent

        data class ReplyAdded(
            val postId: String,
        ) : Intent

        data class LikeToggled(
            val postId: String,
        ) : Intent

        data class BookmarkToggled(
            val postId: String,
        ) : Intent

        data class RepostToggled(
            val postId: String,
        ) : Intent

        data object MessageClicked : Intent

        data object ComposeClicked : Intent

        data object ShareClicked : Intent

        data object FollowersClicked : Intent

        data object FollowingClicked : Intent

        data object EditProfileClicked : Intent

        data class SocialLinkClicked(
            val url: String,
        ) : Intent
    }

    sealed interface Effect {
        data class ShowError(
            val message: String? = null,
        ) : Effect

        data class NavigateToConversation(
            val userId: String,
        ) : Effect

        data object NavigateToCompose : Effect

        data class ShareUrl(
            val url: String,
        ) : Effect

        data class NavigateToFollowers(
            val userId: String,
            val showFollowing: Boolean,
        ) : Effect

        data object NavigateToEditProfile : Effect

        data class OpenExternalUrl(
            val url: String,
        ) : Effect
    }
}

private data class ProfileTargetKey(
    val userId: String?,
    val username: String?,
)

class ProfileViewModel(
    private val userRepository: UserRepository,
    private val feedRepository: FeedRepository,
    private val interactions: PostInteractionStore,
    private val dispatchers: DispatcherProvider,
    private val blocking: BlockingRepository,
    private var storiesRepository: StoriesRepository? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(ProfileContract.State())
    val state: StateFlow<ProfileContract.State> = _state.asStateFlow()

    private val _effect = Channel<ProfileContract.Effect>(Channel.BUFFERED)
    val effect: Flow<ProfileContract.Effect> = _effect.receiveAsFlow()

    private var profileKey: ProfileTargetKey? = null
    private var loadedKey: ProfileTargetKey? = null
    private var generation = 0
    private var postsGeneration = 0
    private var headerPending: Int? = null
    private var headerJob: Job? = null
    private var postsJob: Job? = null
    private var storiesJob: Job? = null
    private var actionJob: Job? = null
    private var nextCursor: PageCursor? = null
    private var failedOnMore: Boolean = false
    private var storiesLoadedForUserId: String? = null
    private var knownCurrentUserId: String? = null
    private var knownCurrentUsername: String? = null
    private var isRootProfileTab: Boolean = false

    init {
        viewModelScope.launch {
            interactions.posts.collect { cache ->
                _state.update { s ->
                    val posts = s.posts.map { cache[it.id] ?: it }.toPersistentList()
                    if (posts == s.posts) s else s.copy(posts = posts)
                }
            }
        }
        viewModelScope.launch {
            userRepository.currentUser.drop(1).collect { cu ->
                val me = cu?.user
                if (me != null && me.id.isNotBlank()) {
                    knownCurrentUserId = me.id
                    knownCurrentUsername = me.username.takeIf(String::isNotBlank)
                }
                val current = _state.value
                val nowSelf = computeIsSelf(current.user, profileKey?.userId, profileKey?.username, me?.id)
                if (nowSelf != current.isSelf && current.user.id.isNotBlank()) {
                    _state.update { it.copy(isSelf = nowSelf) }
                }
                if (nowSelf && !current.isActing && !current.updatingFollow) {
                    val key = profileKey
                    load(key?.userId, key?.username, refreshing = true)
                }
            }
        }
    }

    /**
     * Supplies the signed-in user's identity from `StatusRepository` and whether this screen is
     * the root Profile tab (`isRoot = true`). Fixes self-profile detection when `OnvoNavHost`
     * passes `idOrUsername = currentUserHandle` before `UserRepository.currentUser` is populated.
     */
    fun updateSelfIdentity(
        currentUserId: String?,
        currentUsername: String?,
        isRootTab: Boolean = false,
    ) {
        val cleanId = currentUserId?.takeIf(String::isNotBlank)
        val cleanUsername = currentUsername?.removePrefix("@")?.takeIf(String::isNotBlank)
        if (cleanId != null) knownCurrentUserId = cleanId
        if (cleanUsername != null) knownCurrentUsername = cleanUsername
        isRootProfileTab = isRootTab
        val current = _state.value
        if (current.user.id.isNotBlank()) {
            val nowSelf = computeIsSelf(current.user, profileKey?.userId, profileKey?.username, knownCurrentUserId)
            if (nowSelf != current.isSelf) {
                _state.update { it.copy(isSelf = nowSelf) }
            }
        }
    }

    private fun computeIsSelf(
        user: User,
        requestedUserId: String?,
        requestedUsername: String?,
        resolvedCurrentId: String?,
    ): Boolean {
        val selfId = resolvedCurrentId?.takeIf(String::isNotBlank) ?: knownCurrentUserId
        val selfUsername = knownCurrentUsername
        return isRootProfileTab ||
            (requestedUserId == null && requestedUsername == null) ||
            (selfId != null && user.id == selfId) ||
            (selfUsername != null && user.username.equals(selfUsername, ignoreCase = true))
    }

    /**
     * Allows UI callers to bind [StoriesRepository] if the host DI container has not yet wired the
     * optional constructor parameter. Safe to call repeatedly; no-ops once bound.
     */
    fun bindStoriesRepository(repository: StoriesRepository) {
        if (storiesRepository != null) return
        storiesRepository = repository
        val current = _state.value
        if (current.loadState is ProfileContract.LoadState.Loaded &&
            current.user.id.isNotBlank() &&
            storiesLoadedForUserId != current.user.id
        ) {
            loadStories(current.user, current.isSelf, generation)
        }
    }

    fun onIntent(intent: ProfileContract.Intent) {
        when (intent) {
            is ProfileContract.Intent.Open -> loadIfNeeded(intent.userId, intent.username)
            ProfileContract.Intent.Refresh -> {
                val key = profileKey
                load(key?.userId, key?.username, refreshing = true)
            }
            ProfileContract.Intent.LoadMore -> loadPosts(more = true)
            ProfileContract.Intent.RetryThreads -> {
                if (!state.value.isRefreshing) {
                    loadPosts(more = failedOnMore && nextCursor != null)
                }
            }
            ProfileContract.Intent.FollowToggle -> toggleFollow()
            ProfileContract.Intent.ToggleMute,
            ProfileContract.Intent.BlockClicked,
            -> toggleMute()
            is ProfileContract.Intent.RemoveThread -> removeThread(intent.postId)
            is ProfileContract.Intent.UpdateThread -> updateThread(intent.post)
            is ProfileContract.Intent.ReplyAdded -> applyReplyAdded(intent.postId)
            is ProfileContract.Intent.LikeToggled -> viewModelScope.launch { interactions.toggleLike(intent.postId) }
            is ProfileContract.Intent.BookmarkToggled -> viewModelScope.launch { interactions.toggleBookmark(intent.postId) }
            is ProfileContract.Intent.RepostToggled -> viewModelScope.launch { interactions.toggleRepost(intent.postId) }
            ProfileContract.Intent.MessageClicked -> {
                val user = state.value.user
                if (!user.isBlocked && !user.isMuted && user.id.isNotBlank()) {
                    emit(ProfileContract.Effect.NavigateToConversation(user.id))
                }
            }
            ProfileContract.Intent.ComposeClicked -> emit(ProfileContract.Effect.NavigateToCompose)
            ProfileContract.Intent.ShareClicked -> {
                if (state.value.user.username.isNotBlank()) {
                    emit(ProfileContract.Effect.ShareUrl("https://onvo.me/${state.value.user.username}"))
                }
            }
            ProfileContract.Intent.FollowersClicked -> openPeople(following = false)
            ProfileContract.Intent.FollowingClicked -> openPeople(following = true)
            ProfileContract.Intent.EditProfileClicked -> emit(ProfileContract.Effect.NavigateToEditProfile)
            is ProfileContract.Intent.SocialLinkClicked -> emit(ProfileContract.Effect.OpenExternalUrl(intent.url))
        }
    }

    fun loadIfNeeded(
        userId: String? = null,
        username: String? = null,
    ) {
        val target = ProfileTargetKey(userId, username)
        if (loadedKey == target) return
        if (profileKey == target && headerPending != null) return
        load(userId, username, refreshing = false)
    }

    fun load(
        userId: String? = null,
        username: String? = null,
        refreshing: Boolean = false,
    ) {
        val target = ProfileTargetKey(userId, username)
        val current = state.value
        val changed = target != profileKey
        if (refreshing && !changed && (
                current.isActing ||
                    current.updatingFollow ||
                    current.isLoading ||
                    current.isRefreshing ||
                    (postsJob?.isActive == true && current.posts.isEmpty() && current.postsLoading)
                )
        ) {
            return
        }
        val knownUserId = current.user.id.takeIf { refreshing && !changed && it.isNotBlank() }
        loadedKey = null
        profileKey = target
        val request = ++generation
        postsGeneration++
        headerPending = request
        headerJob?.cancel()
        postsJob?.cancel()
        storiesJob?.cancel()
        if (changed) {
            actionJob?.cancel()
            storiesLoadedForUserId = null
            nextCursor = null
            failedOnMore = false
        }

        _state.update {
            if (changed) {
                ProfileContract.State(loadState = ProfileContract.LoadState.Loading, postsLoading = true)
            } else {
                it.copy(
                    loadState = if (it.user.id.isBlank()) ProfileContract.LoadState.Loading else it.loadState,
                    isRefreshing = refreshing,
                    postsLoading = true,
                    postsFailed = false,
                    isLoadingMore = false,
                    error = null,
                )
            }
        }

        headerJob =
            viewModelScope.launch {
                try {
                    val currentId =
                        userRepository.currentUser.firstOrNull()?.user?.id?.takeIf(String::isNotBlank)
                            ?: knownCurrentUserId
                    val effectiveId = userId ?: knownUserId ?: currentId.takeIf { username == null }
                    val result = withContext(dispatchers.io) { userRepository.fetchUser(effectiveId, username) }
                    if (request != generation) return@launch
                    result
                        .onSuccess { user ->
                            val wrongIdentity =
                                user.id.isBlank() ||
                                    (effectiveId != null && user.id != effectiveId) ||
                                    (
                                        effectiveId == null &&
                                            username != null &&
                                            !user.username.equals(username.removePrefix("@"), ignoreCase = true)
                                        )
                            if (wrongIdentity) {
                                headerPending = null
                                if (state.value.user.id.isBlank()) {
                                    _state.update {
                                        it.copy(
                                            loadState = ProfileContract.LoadState.NotFound,
                                            user = User.EMPTY,
                                            posts = persistentListOf(),
                                            stories = persistentListOf(),
                                            postsLoading = false,
                                            isRefreshing = false,
                                        )
                                    }
                                } else {
                                    _state.update {
                                        it.copy(
                                            postsLoading = false,
                                            isRefreshing = false,
                                        )
                                    }
                                }
                                return@onSuccess
                            }

                            val isSelf = computeIsSelf(user, userId, username, currentId)
                            val locked = user.isPrivate && !isSelf && !user.isFollowing
                            val blocked = user.isMuted || user.isBlocked
                            headerPending = null
                            nextCursor = null
                            _state.update {
                                it.copy(
                                    loadState = ProfileContract.LoadState.Loaded,
                                    user = user,
                                    isSelf = isSelf,
                                    posts = if (locked || blocked) persistentListOf() else it.posts,
                                    stories = if (locked || blocked) persistentListOf() else it.stories,
                                    hasMore = if (locked || blocked) false else it.hasMore,
                                    postsLoading = !(locked || blocked),
                                    postsFailed = false,
                                    isRefreshing = if (locked || blocked) false else refreshing,
                                    error = null,
                                )
                            }
                            if (!locked && !blocked) {
                                loadStories(user, isSelf, request)
                                loadPosts(more = false, refreshing = refreshing, parentRequest = request)
                            } else {
                                storiesLoadedForUserId = user.id
                                if (request == generation) loadedKey = target
                            }
                        }.onFailure { err ->
                            if (request != generation) return@onFailure
                            headerPending = null
                            handleHeaderError(err)
                        }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    if (request == generation) {
                        headerPending = null
                        handleHeaderError(AppError.Unknown())
                    }
                } finally {
                    if (request == generation && headerPending == request) {
                        headerPending = null
                        _state.update { it.copy(postsLoading = false, isRefreshing = false) }
                    }
                }
            }
    }

    private fun handleHeaderError(err: AppError) {
        if (err.isNotFoundError()) {
            _state.update {
                it.copy(
                    loadState = ProfileContract.LoadState.NotFound,
                    user = User.EMPTY,
                    posts = persistentListOf(),
                    stories = persistentListOf(),
                    hasMore = false,
                    postsLoading = false,
                    postsFailed = false,
                    isRefreshing = false,
                    error = UiText.Resource("profile.notFound.title"),
                )
            }
        } else if (state.value.user.id.isBlank()) {
            _state.update {
                it.copy(
                    loadState = ProfileContract.LoadState.Failed(err.userMessageOrNull()),
                    postsLoading = false,
                    postsFailed = false,
                    isRefreshing = false,
                    error = UiText.Resource("toast.networkError"),
                )
            }
        } else {
            // Refresh failed while profile already loaded: keep profile + existing posts, mark retryable.
            _state.update {
                it.copy(
                    postsLoading = false,
                    postsFailed = true,
                    isRefreshing = false,
                    error = UiText.Resource("toast.networkError"),
                )
            }
        }
    }

    private fun loadStories(
        user: User,
        isSelf: Boolean,
        request: Int,
    ) {
        val repo = storiesRepository ?: return
        val locked = user.isPrivate && !isSelf && !user.isFollowing
        if (locked || user.isMuted || user.isBlocked || user.id.isBlank()) {
            _state.update { it.copy(stories = persistentListOf()) }
            return
        }
        storiesJob?.cancel()
        val targetId = user.id
        storiesJob =
            viewModelScope.launch {
                try {
                    val result = withContext(dispatchers.io) { repo.fetchStoriesFeed(PageCursor.FirstPage) }
                    if (request != generation || state.value.user.id != targetId) return@launch
                    result.onSuccess { feed ->
                        // Fix iOS bug: filter strictly to stories authored by this profile.
                        val matching =
                            (feed.ownStories + feed.followedStories.flatMap { it.stories })
                                .filter { it.authorId == targetId }
                                .distinctBy { it.id }
                                .toPersistentList()
                        storiesLoadedForUserId = targetId
                        _state.update { s ->
                            if (s.isLocked || s.isBlockedOrMuted) {
                                s.copy(stories = persistentListOf())
                            } else {
                                s.copy(stories = matching)
                            }
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Story ring is non-critical; ignore transient errors so the profile stays usable.
                }
            }
    }

    private fun loadPosts(
        more: Boolean = false,
        refreshing: Boolean = false,
        parentRequest: Int = generation,
    ) {
        val current = state.value
        if (headerPending != null) return
        if (current.user.id.isBlank()) return
        if (current.isBlockedOrMuted || current.isLocked) {
            postsGeneration++
            postsJob?.cancel()
            nextCursor = null
            _state.update {
                it.copy(
                    posts = persistentListOf(),
                    hasMore = false,
                    postsLoading = false,
                    postsFailed = false,
                    isRefreshing = false,
                    isLoadingMore = false,
                )
            }
            return
        }
        if (more && (current.isRefreshing || current.isLoadingMore || (!current.hasMore && !current.postsFailed))) return
        val requestedCursor =
            if (more) {
                nextCursor ?: return
            } else {
                PageCursor.FirstPage
            }

        val request = parentRequest
        val pageRequest = ++postsGeneration
        postsJob?.cancel()
        val requestedUser = current.user.id

        fun isCurrent() = generation == request && postsGeneration == pageRequest && state.value.user.id == requestedUser

        _state.update {
            it.copy(
                postsLoading = !more,
                postsFailed = false,
                isLoadingMore = more,
                isRefreshing = refreshing || it.isRefreshing,
                error = null,
            )
        }

        postsJob =
            viewModelScope.launch {
                try {
                    val result = withContext(dispatchers.io) { feedRepository.fetchUserPosts(requestedUser, requestedCursor) }
                    if (!isCurrent()) return@launch
                    result
                        .onSuccess { page ->
                            val roots = page.items.filter { it.isRoot }
                            interactions.seed(roots)
                            val candidateNext = page.nextCursor
                            val canContinue = page.hasMore && candidateNext != null && candidateNext != requestedCursor
                            nextCursor = if (canContinue) candidateNext else null
                            failedOnMore = false
                            _state.update { s ->
                                val rows =
                                    ((if (more) s.posts else emptyList()) + roots)
                                        .distinctBy { post -> post.id }
                                        .toPersistentList()
                                s.copy(
                                    posts = rows,
                                    hasMore = canContinue,
                                    postsLoading = false,
                                    postsFailed = false,
                                    isLoadingMore = false,
                                    isRefreshing = false,
                                    error = null,
                                )
                            }
                            if (!more && request == generation) {
                                loadedKey = profileKey
                            }
                        }.onFailure {
                            if (isCurrent()) {
                                failedOnMore = more
                                _state.update {
                                    it.copy(
                                        postsLoading = false,
                                        postsFailed = true,
                                        isLoadingMore = false,
                                        isRefreshing = false,
                                        error = UiText.Resource("toast.networkError"),
                                    )
                                }
                            }
                        }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    if (isCurrent()) {
                        failedOnMore = more
                        _state.update {
                            it.copy(
                                postsLoading = false,
                                postsFailed = true,
                                isLoadingMore = false,
                                isRefreshing = false,
                                error = UiText.Resource("toast.networkError"),
                            )
                        }
                    }
                } finally {
                    if (isCurrent()) {
                        _state.update { it.copy(postsLoading = false, isLoadingMore = false, isRefreshing = false) }
                    }
                }
            }
    }

    fun removeThread(postId: String) {
        _state.update { s ->
            val filtered = s.posts.filterNot { it.id == postId }.toPersistentList()
            if (filtered.size == s.posts.size) s else s.copy(posts = filtered)
        }
    }

    fun updateThread(post: Post) {
        _state.update { s ->
            val updated = s.posts.map { if (it.id == post.id) post else it }.toPersistentList()
            if (updated == s.posts) s else s.copy(posts = updated)
        }
    }

    fun applyReplyAdded(postId: String) {
        _state.update { s ->
            val updated =
                s.posts
                    .map { post ->
                        if (post.id == postId) {
                            post.copy(
                                engagement = post.engagement.copy(replyCount = post.engagement.replyCount + 1),
                            )
                        } else {
                            post
                        }
                    }.toPersistentList()
            if (updated == s.posts) s else s.copy(posts = updated)
        }
    }

    private fun toggleFollow() {
        val before = state.value
        if (before.isSelf || before.isActing || before.updatingFollow || before.user.id.isBlank()) return
        if (before.isBlockedOrMuted) return
        val user = before.user
        val shouldFollow = !user.isFollowing && !user.followRequested
        val request = ++generation
        postsGeneration++
        headerPending = null
        headerJob?.cancel()
        postsJob?.cancel()
        storiesJob?.cancel()
        _state.update { it.copy(isActing = true, updatingFollow = true, isRefreshing = false, isLoadingMore = false) }

        actionJob =
            viewModelScope.launch {
                try {
                    val result =
                        withContext(dispatchers.io) {
                            if (shouldFollow) userRepository.follow(user.id) else userRepository.unfollow(user.id)
                        }
                    if (request != generation) return@launch
                    result
                        .onSuccess { followState ->
                            val delta =
                                when {
                                    followState.following == user.isFollowing -> 0
                                    followState.following -> 1
                                    else -> -1
                                }
                            val requested = followState.requested && !followState.following
                            _state.update { s ->
                                val confirmed =
                                    s.user.copy(
                                        isFollowing = followState.following,
                                        followRequested = requested,
                                        isPrivate = s.user.isPrivate || requested,
                                        followersCount =
                                            s.user.followersCount.toLongOrNull()?.let { count ->
                                                (count + delta).coerceAtLeast(0).toString()
                                            } ?: s.user.followersCount,
                                    )
                                val nowLocked = confirmed.isPrivate && !s.isSelf && !confirmed.isFollowing
                                s.copy(
                                    user = confirmed,
                                    posts = if (nowLocked) persistentListOf() else s.posts,
                                    stories = if (nowLocked) persistentListOf() else s.stories,
                                    hasMore = if (nowLocked) false else s.hasMore,
                                )
                            }
                            interactions.relationshipsChanged()
                            // Refresh authoritative profile & current user counts; failure must not undo confirmed follow.
                            withContext(dispatchers.io) { userRepository.fetchUser(user.id) }.onSuccess { refreshed ->
                                if (request == generation && state.value.user.id == user.id && refreshed.id == user.id) {
                                    _state.update { it.copy(user = refreshed) }
                                }
                            }
                            withContext(dispatchers.io) { userRepository.fetchCurrentUser() }
                            if (request == generation) {
                                _state.update { it.copy(isActing = false, updatingFollow = false) }
                                val latest = state.value
                                if (!latest.isLocked && !latest.isBlockedOrMuted) {
                                    loadStories(latest.user, latest.isSelf, request)
                                    loadPosts(more = false, parentRequest = request)
                                }
                            }
                        }.onFailure { err ->
                            if (request == generation) {
                                _state.update { it.copy(isActing = false, updatingFollow = false) }
                                emit(ProfileContract.Effect.ShowError(err.userMessageOrNull()))
                            }
                        }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    if (request == generation) {
                        _state.update { it.copy(isActing = false, updatingFollow = false) }
                        emit(ProfileContract.Effect.ShowError(null))
                    }
                }
            }
    }

    /** Block = mute on iOS/v3, with optimistic toggle and full rollback on failure. */
    private fun toggleMute() {
        val before = state.value
        if (before.isSelf || before.isActing || before.updatingFollow || before.user.id.isBlank()) return
        val previousUser = before.user
        val previousPosts = before.posts
        val previousStories = before.stories
        val previousHasMore = before.hasMore
        val previousPostsFailed = before.postsFailed
        val wasMuted = before.isBlockedOrMuted
        val nowMuted = !wasMuted

        val request = ++generation
        postsGeneration++
        headerPending = null
        headerJob?.cancel()
        postsJob?.cancel()
        storiesJob?.cancel()

        // Optimistic update (mirrors iOS ProfileModel.toggleMute)
        _state.update { s ->
            val optimisticUser =
                if (nowMuted) {
                    s.user.copy(
                        isMuted = true,
                        isBlocked = true,
                        isFollowing = false,
                        followRequested = false,
                        isFollowedBy = false,
                    )
                } else {
                    s.user.copy(isMuted = false, isBlocked = false)
                }
            s.copy(
                user = optimisticUser,
                posts = if (nowMuted) persistentListOf() else s.posts,
                stories = if (nowMuted) persistentListOf() else s.stories,
                hasMore = if (nowMuted) false else s.hasMore,
                postsFailed = false,
                isActing = true,
                isRefreshing = false,
                isLoadingMore = false,
            )
        }

        actionJob =
            viewModelScope.launch {
                try {
                    val result =
                        withContext(dispatchers.io) {
                            if (wasMuted) blocking.unblock(previousUser.id) else blocking.block(previousUser.id)
                        }
                    if (request != generation) return@launch
                    result
                        .onSuccess {
                            if (nowMuted) interactions.removeAuthor(previousUser.id)
                            interactions.relationshipsChanged()
                            withContext(dispatchers.io) { userRepository.fetchUser(previousUser.id) }.onSuccess { refreshed ->
                                if (request == generation && state.value.user.id == previousUser.id && refreshed.id == previousUser.id) {
                                    _state.update { it.copy(user = refreshed) }
                                }
                            }
                            withContext(dispatchers.io) { userRepository.fetchCurrentUser() }
                            if (request == generation) {
                                _state.update { it.copy(isActing = false) }
                                val latest = state.value
                                if (!latest.isBlockedOrMuted && !latest.isLocked) {
                                    loadStories(latest.user, latest.isSelf, request)
                                    loadPosts(more = false, parentRequest = request)
                                }
                            }
                        }.onFailure { err ->
                            if (request == generation) {
                                // Rollback optimistic mute/block on failure.
                                _state.update {
                                    it.copy(
                                        user = previousUser,
                                        posts = previousPosts,
                                        stories = previousStories,
                                        hasMore = previousHasMore,
                                        postsFailed = previousPostsFailed,
                                        isActing = false,
                                    )
                                }
                                emit(ProfileContract.Effect.ShowError(err.userMessageOrNull()))
                            }
                        }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    if (request == generation) {
                        _state.update {
                            it.copy(
                                user = previousUser,
                                posts = previousPosts,
                                stories = previousStories,
                                hasMore = previousHasMore,
                                postsFailed = previousPostsFailed,
                                isActing = false,
                            )
                        }
                        emit(ProfileContract.Effect.ShowError(null))
                    }
                }
            }
    }

    private fun openPeople(following: Boolean) {
        val current = state.value
        if (current.isLocked) return
        current.user.id.takeIf { it.isNotBlank() }?.let {
            emit(ProfileContract.Effect.NavigateToFollowers(it, following))
        }
    }

    private fun emit(effect: ProfileContract.Effect) {
        viewModelScope.launch { _effect.send(effect) }
    }
}

private fun AppError.isNotFoundError(): Boolean =
    (this is AppError.Network.ClientError && statusCode == 404) ||
        this is AppError.Local.NotFound

private fun AppError.userMessageOrNull(): String? =
    when (this) {
        is AppError.Network.ClientError -> body?.takeIf { it.isNotBlank() }
        is AppError.Network.Conflict -> message?.takeIf { it.isNotBlank() }
        else -> null
    }
