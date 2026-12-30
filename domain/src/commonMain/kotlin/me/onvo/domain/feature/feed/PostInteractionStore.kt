package me.onvo.domain.feature.feed

import kotlin.concurrent.Volatile
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.repository.FeedRepository
import me.onvo.domain.session.SessionScopedCache

/**
 * App-scoped single source of truth for per-post engagement state (likes / bookmarks / reposts).
 *
 * Every feed surface — Home, PostDetails, Profile, Discovery, Bookmarks — [seed]s the posts it
 * loads into [posts] and observes [posts] to overlay the latest engagement onto its own ordered
 * list. Because the store is a DI `single`, an action on one screen is immediately visible on all
 * the others: liking a post in PostDetails mutates the cache, so the Home feed item reflects it the
 * moment you navigate back. (Previously each ViewModel held a private copy of the post, so
 * detail-screen changes never propagated — that was the like/bookmark sync bug.)
 *
 * The optimistic flip + rollback live here ONCE, instead of being duplicated in every feed
 * ViewModel: [toggleLike]/[toggleBookmark]/[toggleRepost] flip the cached post immediately (so every
 * observer re-renders at once), fire the backend call, and revert on failure. The [EmptyResult] is
 * returned so a caller can still surface an error if it wants.
 *
 * Two concurrency hazards are handled so the shared cache cannot silently diverge from the server:
 *  - **Field-scoped rollback.** A failed toggle restores ONLY its own field(s) onto the *current*
 *    cached post, never a whole-post snapshot — so a failed like can't wipe a concurrent successful
 *    bookmark on the same post.
 *  - **Pending-aware seed.** While a post has an in-flight toggle it is "pending"; [seed] won't
 *    overwrite a pending post's engagement with (possibly stale) server values, so a refresh landing
 *    inside the toggle's network window can't clobber the optimistic state.
 *
 * This deliberately wraps [FeedRepository] rather than adding the cache to it, so the repository
 * interface, its Ktor implementation, and the stub/fakes stay unchanged.
 */
class PostInteractionStore(
    private val feedRepository: FeedRepository,
    private val dispatchers: DispatcherProvider,
) : SessionScopedCache {
    @Volatile
    var sessionVersion: Long = 0
        private set
    private val _publications = MutableSharedFlow<Post>(extraBufferCapacity = 64)
    val publications: SharedFlow<Post> = _publications.asSharedFlow()
    private val _revision = MutableStateFlow(0L)
    val revision: StateFlow<Long> = _revision.asStateFlow()
    private val _relationshipRevision = MutableStateFlow(0L)
    /** Monotonic signal for confirmed follow/block changes and session resets; no feed rows are discarded. */
    val relationshipRevision: StateFlow<Long> = _relationshipRevision.asStateFlow()
    private val actionLocks = MutableStateFlow<Set<String>>(emptySet())
    fun invalidate() { _revision.update { it + 1 } }
    fun relationshipsChanged() {
        _relationshipRevision.update { it + 1 }
        invalidate()
    }
    /**
     * Merge a confirmed publication. The API counts direct children on the selected parent,
     * not all descendants on the thread root. A comment already present from a prior publish
     * or authoritative seed must not increment that count again.
     */
    fun publish(post: Post, sessionVersion: Long = this.sessionVersion) {
        if (sessionVersion != this.sessionVersion) return
        _posts.update { current ->
            if (sessionVersion != this.sessionVersion) return@update current
            val firstPublication = !current.containsKey(post.id)
            val merged = current.toMutableMap()
            val parent = post.replyToId?.let { current[it] }?.takeIf { it.threadId == post.threadId }
            val knownVisibility = if (!post.isRoot && post.threadId != null) {
                current.values.firstOrNull { it.isRoot && it.threadId == post.threadId }?.visibility ?: parent?.visibility
            } else null
            // An audience change may complete while the comment request is in flight. Do not
            // reintroduce public controls from its older response into a now-restricted thread.
            val confirmed = if (post.visibility == PostVisibility.Public && knownVisibility != null && knownVisibility != PostVisibility.Public) {
                post.copy(visibility = knownVisibility)
            } else post
            if (firstPublication || (pending.value[post.id] ?: 0) == 0) merged[post.id] = confirmed
            if (firstPublication && !post.isRoot && post.threadId != null) {
                if (parent != null) {
                    merged[parent.id] = parent.copy(engagement = parent.engagement.copy(
                        replyCount = (parent.engagement.replyCount.toLong() + 1).coerceIn(0, Int.MAX_VALUE.toLong()).toInt(),
                    ))
                }
            }
            merged
        }
        if (sessionVersion != this.sessionVersion) return
        _publications.tryEmit(_posts.value[post.id] ?: post)
        invalidate()
    }
    fun removeAuthor(userId: String) {
        _posts.update { current ->
            val removed = current.values.filter { it.authorId == userId }.map { it.id }.toSet()
            current.filterValues { it.authorId != userId && it.repostedBy?.id != userId }.mapValues { (_, post) ->
                val quote = post.content as? PostContent.Repost
                if (quote?.originalPost?.id in removed) post.copy(content = PostContent.Text(quote?.text.orEmpty())) else post
            }
        }
        invalidate()
    }
    fun updateViews(items: List<PostViewCount>) {
        val counts = items.associate { it.id to it.views.coerceAtLeast(0) }
        _posts.update { posts -> posts.mapValues { (id, post) ->
            if (post.isRoot && counts.containsKey(id)) post.copy(engagement = post.engagement.copy(viewCount = counts.getValue(id))) else post
        } }
    }
    suspend fun setVisibility(postId: String, visibility: PostVisibility): EmptyResult<AppError> {
        val version = sessionVersion
        val key = "visibility:$postId"
        if (!acquire(key)) return AppResult.success(Unit)
        try {
            return when (val result = withContext(dispatchers.io) { feedRepository.setVisibility(postId, visibility) }) {
                is AppResult.Failure -> AppResult.failure(result.error)
                is AppResult.Success -> {
                    if (version != sessionVersion) return AppResult.failure(AppError.Auth.SessionExpired())
                    _posts.update { posts ->
                        val rootIds = posts.values.filter { it.threadId == postId && it.isRoot }.map { it.id }.toSet()
                        posts.mapValues { (_, post) ->
                            val quote = post.content as? PostContent.Repost
                            val content = if (result.value != PostVisibility.Public && quote?.originalPost?.id in rootIds)
                                PostContent.Text(quote?.text.orEmpty()) else post.content
                            post.copy(visibility = if (post.threadId == postId) result.value else post.visibility, content = content)
                        }
                    }
                    invalidate()
                    AppResult.success(Unit)
                }
            }
        } finally { if (version == sessionVersion) actionLocks.update { it - key } }
    }

    private val _posts = MutableStateFlow<Map<String, Post>>(emptyMap())

    /** Latest engagement state per post id. Feed screens collect this and overlay it onto their lists. */
    val posts: StateFlow<Map<String, Post>> = _posts.asStateFlow()

    // Per-id in-flight toggle COUNT (a count, not a flag, so overlapping toggles on one post are
    // tracked correctly). A post is "pending" while its count > 0 and seed() leaves it untouched.
    private val pending = MutableStateFlow<Map<String, Int>>(emptyMap())

    /**
     * Record posts loaded from the network so the cache has a baseline to mutate + overlay. Server
     * values win on (re)load and reconcile counts EXCEPT for posts with an in-flight optimistic
     * toggle (kept as-is until the toggle resolves, so a racing fetch can't revert it).
     */
    fun seed(posts: Collection<Post>, sessionVersion: Long = this.sessionVersion) {
        if (sessionVersion != this.sessionVersion || posts.isEmpty()) return
        _posts.update { current ->
            val inFlight = pending.value
            val merged = current.toMutableMap()
            posts.forEach { server ->
                val keepOptimistic = (inFlight[server.id] ?: 0) > 0 && current.containsKey(server.id)
                if (!keepOptimistic) merged[server.id] = server
            }
            merged
        }
    }

    suspend fun toggleLike(postId: String): EmptyResult<AppError> {
        val snapshot = _posts.value[postId] ?: return AppResult.success(Unit)
        val liked = !snapshot.viewerActions.liked
        return toggle(
            postId = postId,
            action = "like",
            optimistic = {
                it.copy(
                    viewerActions = it.viewerActions.copy(liked = liked),
                    engagement = it.engagement.copy(likeCount = (it.engagement.likeCount + if (liked) 1 else -1).coerceAtLeast(0)),
                )
            },
            restore = { current ->
                current.copy(
                    viewerActions = current.viewerActions.copy(liked = snapshot.viewerActions.liked),
                    engagement = current.engagement.copy(likeCount = snapshot.engagement.likeCount),
                )
            },
            call = { if (liked) feedRepository.like(postId) else feedRepository.unlike(postId) },
        )
    }

    suspend fun toggleBookmark(postId: String): EmptyResult<AppError> {
        val snapshot = _posts.value[postId] ?: return AppResult.success(Unit)
        val bookmarked = !snapshot.viewerActions.bookmarked
        return toggle(
            postId = postId,
            action = "bookmark",
            optimistic = {
                it.copy(
                    viewerActions = it.viewerActions.copy(bookmarked = bookmarked),
                    engagement =
                        it.engagement.copy(
                            bookmarkCount = (it.engagement.bookmarkCount + if (bookmarked) 1 else -1).coerceAtLeast(0),
                        ),
                )
            },
            restore = { current ->
                current.copy(
                    viewerActions = current.viewerActions.copy(bookmarked = snapshot.viewerActions.bookmarked),
                    engagement = current.engagement.copy(bookmarkCount = snapshot.engagement.bookmarkCount),
                )
            },
            call = { if (bookmarked) feedRepository.bookmark(postId) else feedRepository.unbookmark(postId) },
        )
    }

    suspend fun toggleRepost(postId: String): EmptyResult<AppError> {
        val snapshot = _posts.value[postId] ?: return AppResult.success(Unit)
        val reposted = !snapshot.viewerActions.reposted
        if (reposted && (!snapshot.isRoot || snapshot.visibility != PostVisibility.Public)) return AppResult.failure(AppError.Network.ClientError(403, "Only public posts can be reposted"))
        // onvo-new-api: the repost action targets the MESSAGE id, not the thread/host id.
        // `POST /v3/messages/repost { message_id }` and `DELETE /v3/messages/:id/reposts` both key on
        // the message id — exactly what `Post.id` (and like/bookmark) already carry. (This reverses the
        // v2 behaviour, where repost targeted the thread id `posts.id`; the v3 `reposts` index is
        // `(user_id, message_id)`.) So pass `postId` straight through — no thread-id resolution.
        val repostTargetId = postId
        return toggle(
            postId = postId,
            action = "repost",
            optimistic = {
                it.copy(
                    viewerActions = it.viewerActions.copy(reposted = reposted),
                    engagement = it.engagement.copy(repostCount = (it.engagement.repostCount + if (reposted) 1 else -1).coerceAtLeast(0)),
                )
            },
            restore = { current ->
                current.copy(
                    viewerActions = current.viewerActions.copy(reposted = snapshot.viewerActions.reposted),
                    engagement = current.engagement.copy(repostCount = snapshot.engagement.repostCount),
                )
            },
            call = { if (reposted) feedRepository.repost(repostTargetId) else feedRepository.unrepost(repostTargetId) },
        )
    }

    /**
     * Optimistically apply [optimistic], mark the post pending, run [call] off the main thread, and
     * on failure apply [restore] (field-scoped) to the CURRENT cached post. The pending mark is
     * always cleared in `finally`.
     */
    private suspend fun toggle(
        postId: String,
        action: String,
        optimistic: (Post) -> Post,
        restore: (Post) -> Post,
        call: suspend () -> EmptyResult<AppError>,
    ): EmptyResult<AppError> {
        val version = sessionVersion
        val key = "$action:$postId"
        if (!acquire(key)) return AppResult.success(Unit)
        markPending(postId, +1)
        mutate(postId, optimistic)
        try {
            val result = withContext(dispatchers.io) { call() }
            if (version != sessionVersion) return AppResult.failure(AppError.Auth.SessionExpired())
            if (result is AppResult.Failure) mutate(postId, restore)
            return result
        } finally {
            if (version == sessionVersion) {
                markPending(postId, -1)
                actionLocks.update { it - key }
            }
        }
    }

    private fun acquire(key: String): Boolean {
        while (true) {
            val current = actionLocks.value
            if (key in current) return false
            if (actionLocks.compareAndSet(current, current + key)) return true
        }
    }

    private fun markPending(
        id: String,
        delta: Int,
    ) {
        pending.update { current ->
            val next = (current[id] ?: 0) + delta
            if (next <= 0) current - id else current + (id to next)
        }
    }

    private fun mutate(
        id: String,
        transform: (Post) -> Post,
    ) {
        _posts.update { current -> current[id]?.let { current + (id to transform(it)) } ?: current }
    }

    /**
     * Drop the cached posts and any in-flight pending marks. Called on logout so the next account
     * doesn't inherit the previous user's engagement state (a `single`, this cache outlives a session).
     * Both revisions remain monotonic and advance once after the identity/cache reset. Readers
     * must still capture [sessionVersion] to reject results started for the previous account.
     */
    override fun clearSession() {
        sessionVersion++
        actionLocks.value = emptySet()
        _posts.value = emptyMap()
        pending.value = emptyMap()
        relationshipsChanged()
    }
}
