package me.onvo.domain.repository

import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.common.PageCursor
import me.onvo.domain.common.PagedResult
import me.onvo.domain.feature.feed.Post
import me.onvo.domain.feature.feed.PostCategory
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.feature.feed.PostThread
import me.onvo.domain.feature.profile.User

/** Behavioral engagement event sent to `POST /v3/feed/events`. */
data class FeedEvent(
    val id: String,
    val type: String,
    val dwellMs: Long? = null,
)

interface FeedRepository {
    suspend fun fetchTimeline(cursor: PageCursor, refresh: Boolean): AppResult<PagedResult<Post>, AppError> = fetchTimeline(cursor)
    suspend fun fetchExplore(cursor: PageCursor): AppResult<PagedResult<Post>, AppError> = AppResult.success(PagedResult.empty())
    suspend fun markSeen(ids: List<String>): EmptyResult<AppError> = AppResult.success(Unit)
    suspend fun recordFeedEvents(events: List<FeedEvent>): EmptyResult<AppError> = AppResult.success(Unit)
    suspend fun editMessage(messageId: String, body: String): AppResult<Post, AppError> =
        AppResult.failure(AppError.Network.ClientError(501, "Edit unavailable"))
    suspend fun fetchOwnComments(cursor: PageCursor): AppResult<PagedResult<Post>, AppError> = AppResult.success(PagedResult.empty())
    suspend fun createPost(
        content: PostContent,
        visibility: me.onvo.domain.feature.feed.PostVisibility,
        attachment: me.onvo.domain.feature.media.UploadedMedia? = null,
        category: PostCategory? = null,
    ): AppResult<Post, AppError> =
        if (visibility == me.onvo.domain.feature.feed.PostVisibility.Public && attachment == null && category == null) {
            createPost(content)
        } else {
            AppResult.failure(AppError.Network.ClientError(501, "Audience/media publication unavailable"))
        }
    suspend fun createPost(
        content: PostContent,
        visibility: me.onvo.domain.feature.feed.PostVisibility,
        attachment: me.onvo.domain.feature.media.UploadedMedia? = null,
        category: PostCategory? = null,
        catalog: CatalogItem?,
    ): AppResult<Post, AppError> = createPost(content, visibility, attachment, category)
    suspend fun quotePost(
        messageId: String,
        content: PostContent,
        attachment: me.onvo.domain.feature.media.UploadedMedia? = null,
    ): AppResult<Post, AppError> =
        AppResult.failure(AppError.Network.ClientError(501, "Quote unavailable"))
    suspend fun setVisibility(
        postId: String,
        visibility: me.onvo.domain.feature.feed.PostVisibility,
    ): AppResult<me.onvo.domain.feature.feed.PostVisibility, AppError> =
        AppResult.failure(AppError.Network.ClientError(501, "Audience change unavailable"))
    suspend fun recordViews(ids: List<String>): AppResult<List<me.onvo.domain.feature.feed.PostViewCount>, AppError> =
        AppResult.success(emptyList())

    suspend fun fetchTimeline(cursor: PageCursor): AppResult<PagedResult<Post>, AppError>

    suspend fun fetchCategoryFeed(
        category: PostCategory,
        cursor: PageCursor,
    ): AppResult<PagedResult<Post>, AppError>

    suspend fun fetchUserPosts(
        userId: String,
        cursor: PageCursor,
    ): AppResult<PagedResult<Post>, AppError>

    suspend fun fetchUserReposts(
        userId: String,
        cursor: PageCursor,
    ): AppResult<PagedResult<Post>, AppError>

    suspend fun fetchUserLikes(
        userId: String,
        cursor: PageCursor,
    ): AppResult<PagedResult<Post>, AppError>

    /**
     * Fetch a single post by its MESSAGE id. [threadId] is the post-container id (`Post.threadId`):
     * onvo-new-api keys `GET /v3/posts/:id` by the POST id, not the message id, so callers that have
     * the post in hand should pass its `threadId` (e.g. from [PostInteractionStore]) to resolve it
     * directly. When [threadId] is null the impl best-effort treats [id] as a post id.
     */
    suspend fun fetchPost(
        id: String,
        threadId: String? = null,
    ): AppResult<Post, AppError>

    /**
     * Fetch the thread containing message [rootId], which may be a focused comment. [threadId]
     * is the post-container id (`Post.threadId`) used for the API route. [PostThread.root] always
     * remains the canonical authored post/answer; replies retain their own message and parent IDs.
     * When [threadId] is null, the legacy fallback treats [rootId] as a post-container id.
     */
    suspend fun fetchThread(
        rootId: String,
        threadId: String? = null,
    ): AppResult<PostThread, AppError>

    /**
     * Create a public post. [anonymous] sends it as an "ONVO Guest" (RN `is_anon`);
     * an anonymous post may be text-only, whereas a named public post requires media
     * (the backend rejects text-only named posts).
     */
    suspend fun createPost(
        content: PostContent,
        anonymous: Boolean = false,
    ): AppResult<Post, AppError>

    suspend fun deletePost(id: String): EmptyResult<AppError>

    suspend fun undoDelete(id: String): EmptyResult<AppError>

    suspend fun like(id: String): EmptyResult<AppError>

    suspend fun unlike(id: String): EmptyResult<AppError>

    /** Repost (RN `POST /v2/message {repost:true, action:'repost', id}`). */
    suspend fun repost(id: String): EmptyResult<AppError>

    /** Undo a repost (RN `POST /v2/message {repost:true, action:'undo', id}`). */
    suspend fun unrepost(id: String): EmptyResult<AppError>

    suspend fun bookmark(id: String): EmptyResult<AppError>

    suspend fun unbookmark(id: String): EmptyResult<AppError>

    suspend fun fetchBookmarks(cursor: PageCursor): AppResult<PagedResult<Post>, AppError>

    /**
     * Users who liked a post (RN "View interactions" → Likes tab → `GET /v2/posts/{id}/likes`).
     * [postId] is the MESSAGE id (`Post.id`).
     */
    suspend fun fetchPostLikers(
        postId: String,
        cursor: PageCursor,
    ): AppResult<PagedResult<User>, AppError>

    /**
     * Users who reposted a message ("View interactions" → Reposts tab → `GET /v3/posts/{id}/reposters`).
     * [messageId] is the MESSAGE id (`Post.id`) — onvo-new-api keys reposters by the message id, NOT
     * the post/thread id (the `reposts` index is `(user_id, message_id)`), exactly like likers.
     */
    suspend fun fetchReposters(
        messageId: String,
        cursor: PageCursor,
    ): AppResult<PagedResult<User>, AppError>
}
