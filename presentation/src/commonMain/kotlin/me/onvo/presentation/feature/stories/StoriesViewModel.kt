package me.onvo.presentation.feature.stories

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.result.onFailure
import me.onvo.core.result.onSuccess
import me.onvo.domain.common.PageCursor
import me.onvo.domain.feature.profile.User
import me.onvo.domain.feature.stories.Story
import me.onvo.domain.feature.stories.StoryFeed
import me.onvo.domain.feature.stories.StoryGroup
import me.onvo.domain.repository.StoriesRepository
import me.onvo.domain.repository.StoryDiscussion
import me.onvo.domain.repository.UserRepository

/**
 * Presentation state for the horizontal stories rail and full-screen story viewer.
 *
 * Mirrors iOS `StoriesModel` (`StoriesRow.swift`): stories are kept in feed order and grouped
 * per author into [groups] so each author renders as one rail ring and one viewer page.
 */
data class StoriesUiState(
    val stories: ImmutableList<Story> = persistentListOf(),
    val groups: ImmutableList<StoryGroup> = persistentListOf(),
    val currentUserId: String? = null,
    val currentUserName: String = "",
    val currentUserAvatarUrl: String? = null,
    val loaded: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = true,
) {
    /** Index of the signed-in user's own active story group in [groups], or null if none. */
    val ownGroupIndex: Int?
        get() = currentUserId?.takeIf(String::isNotBlank)?.let { uid ->
            groups.indexOfFirst { it.authorId == uid }.takeIf { it >= 0 }
        }
}

/**
 * Whether this story is still active at [at]. Honors [Story.expiresAt] when present (> epoch),
 * falling back to `createdAt + 24h` (matches `mainsa` `Story.isActive(at:)`).
 */
@OptIn(ExperimentalTime::class)
fun Story.isActive(at: Instant = Clock.System.now()): Boolean {
    val deadline = if (expiresAt > Instant.fromEpochSeconds(0)) expiresAt else createdAt + 24.hours
    return deadline > at
}

/**
 * Group a flat list of stories by author, preserving exact backend feed order.
 */
fun groupStoriesByAuthor(stories: List<Story>): ImmutableList<StoryGroup> {
    if (stories.isEmpty()) return persistentListOf()
    val order = mutableListOf<String>()
    val byAuthor = LinkedHashMap<String, MutableList<Story>>()
    for (story in stories) {
        val key = story.authorId.ifBlank { story.authorUsername.ifBlank { story.id } }
        val bucket = byAuthor[key]
        if (bucket == null) {
            order += key
            byAuthor[key] = mutableListOf(story)
        } else {
            bucket += story
        }
    }
    return order.mapNotNull { key ->
        val items = byAuthor[key] ?: return@mapNotNull null
        val first = items.first()
        StoryGroup(
            authorId = first.authorId,
            authorUsername = first.authorUsername,
            authorFullname = first.authorFullname,
            authorAvatarUrl = first.authorAvatarUrl,
            stories = items.toPersistentList(),
            hasUnviewed = items.any { !it.viewerHasViewed },
        )
    }.toPersistentList()
}

/**
 * Deduplicate stories by [Story.id] while preserving the first occurrence's position.
 */
fun appendDeduplicatedStories(existing: List<Story>, incoming: List<Story>): ImmutableList<Story> {
    if (incoming.isEmpty()) return existing.toPersistentList()
    val seen = HashSet<String>(existing.size + incoming.size)
    val result = ArrayList<Story>(existing.size + incoming.size)
    for (story in existing) {
        if (seen.add(story.id)) result += story
    }
    for (story in incoming) {
        if (seen.add(story.id)) result += story
    }
    return result.toPersistentList()
}

/**
 * Shared stories rail + viewer ViewModel.
 *
 * Fixes iOS bugs:
 * - Caption edits update the local story model immediately on success.
 * - Like toggling performs optimistic count/flag updates with rollback on failure.
 * - Deletion drops the story immediately from the local rail/viewer without waiting for reload.
 */
class StoriesViewModel(
    private val storiesRepository: StoriesRepository,
    private val storyDiscussion: StoryDiscussion,
    private val userRepository: UserRepository,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val _state = MutableStateFlow(StoriesUiState())
    val state: StateFlow<StoriesUiState> = _state.asStateFlow()

    private var currentUser: User? = null
    private var loadedRawCount: Int = 0
    private var nextCursor: PageCursor? = null
    private var pagingInFlight: Boolean = false

    init {
        viewModelScope.launch {
            userRepository.currentUser.collect { cu ->
                val user = cu?.user
                currentUser = user
                _state.update { s ->
                    val updatedStories = if (user != null) {
                        s.stories.map { it.enrichIfSelf(user) }.toPersistentList()
                    } else {
                        s.stories
                    }
                    s.copy(
                        stories = updatedStories,
                        groups = groupStoriesByAuthor(updatedStories),
                        currentUserId = user?.id?.takeIf(String::isNotBlank),
                        currentUserName = user?.displayNameOrUsername().orEmpty(),
                        currentUserAvatarUrl = user?.avatarUrl,
                    )
                }
            }
        }
    }

    /**
     * Supplies the signed-in user's identity from `StatusRepository` when `UserRepository.currentUser`
     * has not been populated yet (e.g. cold start / DemoMode).
     */
    fun bindCurrentUser(
        userId: String?,
        displayName: String?,
        avatarUrl: String?,
    ) {
        val cleanId = userId?.takeIf(String::isNotBlank)
        _state.update { s ->
            val resolvedId = s.currentUserId ?: cleanId
            val resolvedName = s.currentUserName.ifBlank { displayName.orEmpty() }
            val resolvedAvatar = s.currentUserAvatarUrl ?: avatarUrl
            if (resolvedId == s.currentUserId &&
                resolvedName == s.currentUserName &&
                resolvedAvatar == s.currentUserAvatarUrl
            ) {
                s
            } else {
                s.copy(
                    currentUserId = resolvedId,
                    currentUserName = resolvedName,
                    currentUserAvatarUrl = resolvedAvatar,
                )
            }
        }
    }

    /** Load first page once if not yet loaded (matches iOS `.task { if !stories.loaded }`). */
    fun loadIfNeeded() {
        if (_state.value.loaded) return
        refresh()
    }

    /** Reset cursor and load page 1 from the server (pull-to-refresh / post-create). */
    fun refresh() {
        viewModelScope.launch {
            try {
                val result = withContext(dispatchers.io) {
                    storiesRepository.fetchStoriesFeed(PageCursor.FirstPage)
                }
                result.onSuccess { feed ->
                    val flat = flattenFeed(feed, currentUser)
                    loadedRawCount = flat.size
                    nextCursor = feed.nextCursor
                    _state.update { s ->
                        s.copy(
                            stories = flat,
                            groups = groupStoriesByAuthor(flat),
                            loaded = true,
                            isLoadingMore = false,
                            hasMore = feed.hasMore,
                        )
                    }
                }.onFailure {
                    _state.update { s ->
                        s.copy(
                            loaded = true,
                            isLoadingMore = false,
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                _state.update { it.copy(loaded = true, isLoadingMore = false) }
            }
        }
    }

    /** Load next page as the horizontal rail or viewer nears the end. */
    fun loadMore() {
        val snapshot = _state.value
        if (!snapshot.loaded || !snapshot.hasMore || pagingInFlight) return
        pagingInFlight = true
        _state.update { it.copy(isLoadingMore = true) }
        viewModelScope.launch {
            try {
                val cursorToRequest = nextCursor ?: PageCursor.Offset(offset = loadedRawCount)
                val result = withContext(dispatchers.io) {
                    storiesRepository.fetchStoriesFeed(cursorToRequest)
                }
                result.onSuccess { page ->
                    val incoming = flattenFeed(page, currentUser)
                    loadedRawCount += incoming.size
                    nextCursor = page.nextCursor
                    _state.update { s ->
                        val merged = appendDeduplicatedStories(s.stories, incoming)
                        s.copy(
                            stories = merged,
                            groups = groupStoriesByAuthor(merged),
                            isLoadingMore = false,
                            hasMore = page.hasMore && incoming.isNotEmpty(),
                        )
                    }
                }.onFailure {
                    _state.update { it.copy(isLoadingMore = false, hasMore = false) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                _state.update { it.copy(isLoadingMore = false, hasMore = false) }
            } finally {
                pagingInFlight = false
            }
        }
    }

    /**
     * Mark a story seen optimistically (dims its ring immediately) and record the view remotely.
     */
    fun markSeen(storyId: String) {
        updateStories { list ->
            list.map { story ->
                if (story.id == storyId && !story.viewerHasViewed) {
                    story.copy(viewerHasViewed = true)
                } else {
                    story
                }
            }
        }
        viewModelScope.launch {
            runCatching {
                withContext(dispatchers.io) { storiesRepository.markViewed(storyId) }
            }
        }
    }

    /**
     * Optimistically toggle like state and count; rolls back cleanly if the server request fails.
     */
    suspend fun toggleLike(storyId: String): AppResult<Boolean, AppError> {
        val current = _state.value.stories.firstOrNull { it.id == storyId }
            ?: return AppResult.failure(AppError.Local.NotFound(storyId))
        val wasLiked = current.viewerHasLiked
        val targetLiked = !wasLiked
        applyLiked(storyId, targetLiked)
        val result = withContext(dispatchers.io) {
            if (targetLiked) storiesRepository.like(storyId) else storiesRepository.unlike(storyId)
        }
        return when (result) {
            is AppResult.Success -> AppResult.success(targetLiked)
            is AppResult.Failure -> {
                applyLiked(storyId, wasLiked)
                result
            }
        }
    }

    /**
     * Persist an edited caption and update the local [Story] immediately on success (fixes iOS bug #16).
     */
    suspend fun editCaption(storyId: String, caption: String): EmptyResult<AppError> {
        val trimmed = caption.trim()
        val result = withContext(dispatchers.io) {
            storyDiscussion.editCaption(storyId, trimmed)
        }
        result.onSuccess {
            val normalized = trimmed.ifEmpty { null }
            updateStories { list ->
                list.map { story ->
                    if (story.id == storyId) story.copy(caption = normalized) else story
                }
            }
        }
        return result
    }

    /**
     * Delete a story remotely and drop it from the local rail/viewer immediately on success.
     */
    suspend fun deleteStory(storyId: String): EmptyResult<AppError> {
        val result = withContext(dispatchers.io) {
            storiesRepository.delete(storyId)
        }
        result.onSuccess {
            removeLocal(storyId)
        }
        return result
    }

    /** Insert a newly created own story immediately so the rail reflects it without waiting. */
    fun onStoryCreated(story: Story) {
        val enriched = currentUser?.let { story.enrichIfSelf(it) } ?: story
        updateStories { list ->
            val withoutDuplicate = list.filterNot { it.id == enriched.id }
            listOf(enriched) + withoutDuplicate
        }
    }

    /** Remove a story locally (used after delete or expiry). */
    fun removeLocal(storyId: String) {
        updateStories { list -> list.filterNot { it.id == storyId } }
    }

    private fun applyLiked(storyId: String, liked: Boolean) {
        updateStories { list ->
            list.map { story ->
                if (story.id == storyId && story.viewerHasLiked != liked) {
                    val nextCount = (story.likeCount + if (liked) 1 else -1).coerceAtLeast(0)
                    story.copy(viewerHasLiked = liked, likeCount = nextCount)
                } else {
                    story
                }
            }
        }
    }

    private fun updateStories(transform: (List<Story>) -> List<Story>) {
        _state.update { s ->
            val updated = transform(s.stories).toPersistentList()
            s.copy(
                stories = updated,
                groups = groupStoriesByAuthor(updated),
            )
        }
    }

    private fun flattenFeed(feed: StoryFeed, me: User?): ImmutableList<Story> {
        val combined = ArrayList<Story>(
            feed.ownStories.size + feed.followedStories.sumOf { it.stories.size },
        )
        for (own in feed.ownStories) {
            combined += if (me != null) own.enrichIfSelf(me) else own
        }
        for (group in feed.followedStories) {
            combined.addAll(group.stories)
        }
        return appendDeduplicatedStories(emptyList(), combined)
    }

    private fun Story.enrichIfSelf(me: User): Story {
        val isOwnOrBlank = authorId.isBlank() || authorId == me.id
        if (!isOwnOrBlank) return this
        return copy(
            authorId = authorId.ifBlank { me.id },
            authorUsername = authorUsername.ifBlank { me.username },
            authorFullname = authorFullname.ifBlank { me.displayNameOrUsername() },
            authorAvatarUrl = authorAvatarUrl ?: me.avatarUrl,
        )
    }

    private fun User.displayNameOrUsername(): String =
        fullName.ifBlank { username }
}
