package me.onvo.data.repository

import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.data.config.ApiV3
import me.onvo.data.http.Envelope
import me.onvo.data.http.toAppError
import me.onvo.data.http.toAppErrorOrNull
import me.onvo.domain.common.FeedSource
import me.onvo.domain.common.PageCursor
import me.onvo.domain.common.PagedResult
import me.onvo.domain.feature.feed.MediaKind
import me.onvo.domain.feature.feed.MoviePreview
import me.onvo.domain.feature.feed.Post
import me.onvo.domain.feature.feed.PostCategory
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.feature.feed.PostEngagement
import me.onvo.domain.feature.feed.PostMedia
import me.onvo.domain.feature.feed.PostPreview
import me.onvo.domain.feature.feed.PostThread
import me.onvo.domain.feature.feed.PostViewCount
import me.onvo.domain.feature.feed.PostVisibility
import me.onvo.domain.feature.feed.Reposter
import me.onvo.domain.feature.feed.TrackPreview
import me.onvo.domain.feature.feed.ViewerActions
import me.onvo.domain.feature.media.UploadedMedia
import me.onvo.domain.feature.messaging.InboxSenderHint
import me.onvo.domain.feature.profile.SocialLink
import me.onvo.domain.feature.profile.User
import me.onvo.domain.repository.CatalogItem
import me.onvo.domain.repository.CatalogKind
import me.onvo.domain.repository.FeedEvent
import me.onvo.domain.repository.FeedRepository

/**
 * onvo-new-api (`/v3`) implementation of [FeedRepository].
 *
 * Every authenticated call goes through the shared Ktor client whose `defaultRequest` already pins
 * the `<host>/v3/` base and attaches the Bearer access token (refresh is handled transparently by
 * the `HttpSend` interceptor). Success bodies are the `{ data, meta? }` [Envelope]; failures arrive
 * with a real non-2xx status + `{ error:{code,message} }` and are mapped by [toAppErrorOrNull].
 *
 * Wire ↔ domain mapping (see `onvo-new-api/src/modules/posts/posts.service.ts MessageDto`):
 *  - `Post.id`        = `MessageDto.id`            (the MESSAGE id — like/bookmark/repost target).
 *  - `Post.threadId`  = `MessageDto.post_id`       (the POST/thread id — `GET /v3/posts/:id`).
 *  - `counts`         → [PostEngagement] (bookmarks now have a real count, unlike v2).
 *  - `viewer`         → [ViewerActions] (`liked`/`bookmarked`/`reposted` seeded from the server).
 *  - `body`+`media_type`+`media` → reused [buildPostContent] media mapper (image/gif/music/movie/draw).
 *  - `reposted_by`    → still rendered via the legacy thread `RepostContext` path on screens, but a v3
 *    pure repost only sets `reposted_by` (no aggregate count list), so we surface it as the author
 *    swap is left to the UI; the count + viewer flag come straight from `counts`/`viewer`.
 *
 * Pagination is the v3 OPAQUE cursor: the previous-page `next_cursor` string is carried back in
 * [PageCursor.IdRange.lastId] (repurposed as the opaque cursor slot — see [applyCursor]). The legacy
 * `first_id`/`fs`/`ls` keyset fields are no longer sent.
 */
class FeedRepositoryImpl(
    private val http: HttpClient,
) : FeedRepository {
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

    override suspend fun fetchTimeline(cursor: PageCursor): AppResult<PagedResult<Post>, AppError> = loadPage(ApiV3.FeedHome, cursor)
    override suspend fun fetchTimeline(cursor: PageCursor, refresh: Boolean): AppResult<PagedResult<Post>, AppError> = loadPage(ApiV3.FeedHome, cursor, refresh)
    override suspend fun fetchExplore(cursor: PageCursor): AppResult<PagedResult<Post>, AppError> = loadPage(ApiV3.Posts, cursor)
    override suspend fun markSeen(ids: List<String>): EmptyResult<AppError> = try {
        val numericIds = ids.mapNotNull { it.trim().toLongOrNull()?.takeIf { id -> id > 0 } }.distinct().take(200)
        if (numericIds.isEmpty()) return AppResult.success(Unit)
        val res =
            http.post {
                url(ApiV3.FeedSeen)
                setBody(buildJsonObject { put("ids", JsonArray(numericIds.map(::JsonPrimitive))) })
            }
        res.failureOrNull()?.let { return AppResult.failure(it) }
        AppResult.success(Unit)
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    override suspend fun recordFeedEvents(events: List<FeedEvent>): EmptyResult<AppError> = try {
        val payloadEvents =
            events.take(500).mapNotNull { event ->
                val id = event.id.trim().toLongOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
                val type = event.type.trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                buildJsonObject {
                    put("id", id)
                    put("type", type)
                    event.dwellMs?.let { put("dwell_ms", it) }
                }
            }
        if (payloadEvents.isEmpty()) return AppResult.success(Unit)
        when (
            val result =
                http.v3<EventReceipt>(
                    ApiV3.FeedEvents,
                    io.ktor.http.HttpMethod.Post,
                    buildJsonObject { put("events", JsonArray(payloadEvents)) },
                )
        ) {
            is AppResult.Failure -> result
            is AppResult.Success -> AppResult.success(Unit)
        }
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    override suspend fun editMessage(messageId: String, body: String): AppResult<Post, AppError> = try {
        if (messageId.trim().toLongOrNull()?.takeIf { it > 0 } == null) {
            return AppResult.failure(AppError.Network.ClientError(422, "Invalid message ID"))
        }
        val res =
            http.patch {
                url(ApiV3.messageById(messageId))
                setBody(buildJsonObject { put("body", body) })
            }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val edited =
            json.decodeFromString<Envelope<EditMessageV3Dto>>(raw).data
                ?: return AppResult.failure(AppError.Network.Serialization())
        AppResult.success(PostContent.Text(body).toCreatedPost(id = edited.id.ifBlank { messageId }, threadId = ""))
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    override suspend fun fetchOwnComments(cursor: PageCursor): AppResult<PagedResult<Post>, AppError> = loadPage("posts/comments", cursor)

    override suspend fun fetchCategoryFeed(
        category: PostCategory,
        cursor: PageCursor,
    ): AppResult<PagedResult<Post>, AppError> =
        loadPage(ApiV3.postsCategory(category.slug), cursor)

    override suspend fun fetchUserPosts(
        userId: String,
        cursor: PageCursor,
    ): AppResult<PagedResult<Post>, AppError> {
        if (userId.isBlank()) return AppResult.success(PagedResult.empty())
        return loadPage(ApiV3.userPosts(userId), cursor)
    }

    /**
     * v3 has no per-user reposts/likes listing endpoint. The legacy impl aliased both to
     * `fetchUserPosts`; we keep that behaviour so the Profile tabs render the author's posts rather
     * than crashing. TODO(onvo-new-api): add `GET /v3/users/:id/reposts` + `/likes` for true tabs.
     */
    override suspend fun fetchUserReposts(
        userId: String,
        cursor: PageCursor,
    ) = fetchUserPosts(userId, cursor)

    override suspend fun fetchUserLikes(
        userId: String,
        cursor: PageCursor,
    ) = fetchUserPosts(userId, cursor)

    override suspend fun fetchPost(
        id: String,
        threadId: String?,
    ): AppResult<Post, AppError> = when (val thread = fetchThread(id, threadId)) {
        is AppResult.Success -> {
            val value = thread.value
            // A known container identifies the route, not the selected message. In particular,
            // replying to an uncached comment must hydrate that comment rather than its root.
            val selected = when {
                threadId.isNullOrBlank() -> value.root // Legacy post-container-only navigation.
                value.root.id == id -> value.root
                value.root.question?.id == id -> value.root.question
                else -> value.replies.firstOrNull { it.id == id }
            }
            selected?.let { AppResult.success(it) }
                ?: AppResult.failure(AppError.Network.ClientError(404, "Message unavailable in this thread"))
        }
        is AppResult.Failure -> AppResult.failure(thread.error)
    }

    override suspend fun fetchThread(
        rootId: String,
        threadId: String?,
    ): AppResult<PostThread, AppError> = try {
        // onvo-new-api keys the thread route `GET /v3/posts/:id` by the POST id, not the message id.
        // [rootId] may also identify a focused comment. [threadId] always identifies the POST
        // container; the returned root remains canonical and each comment retains its own parent.
        // Without a known container, the legacy fallback treats [rootId] as the post id.
        val postIdForRoute = threadId?.takeIf { it.isNotBlank() } ?: rootId
        val res = http.get { url(ApiV3.postById(postIdForRoute)) }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        // `GET /v3/posts/:id` returns `{ data: MessageDto[] }`: the inbound question (parent==null),
        // the author's answer (the feed entry, parent==question), then replies (parent==answer).
        val posts = decodeMessageList(raw).mapNotNull { it.toPost() }
        if (posts.isEmpty()) {
            return AppResult.failure(
                AppError.Unknown(cause = RuntimeException("thread for $postIdForRoute returned no parseable posts")),
            )
        }
        // Only a server-marked canonical root can represent the thread. FK deletion may leave
        // comments parentless, and a named inbox question must never be promoted to the root.
        val root = posts.firstOrNull { it.isRoot }
            ?: return AppResult.failure(AppError.Network.ClientError(404, "Thread root unavailable"))
        val question = root.question?.let { q -> posts.firstOrNull { it.id == q.id } ?: q }
        AppResult.success(
            PostThread(
                root = root.copy(question = question),
                // Keep all comment rows and their exact parent links. Presentation groups this flat
                // collection; parentless surviving comments must not become canonical post roots.
                replies = posts.filter { it.id != root.id && it.id != question?.id && !it.isRoot }.distinctBy { it.id }.toPersistentList(),
                hasMoreReplies = false,
                previous = persistentListOf(),
            ),
        )
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    override suspend fun createPost(content: PostContent, anonymous: Boolean): AppResult<Post, AppError> =
        if (anonymous) AppResult.failure(AppError.Network.ClientError(422, "Originated posts require a named author"))
        else createPost(content, PostVisibility.Public, null)

    override suspend fun createPost(
        content: PostContent,
        visibility: PostVisibility,
        attachment: UploadedMedia?,
        category: me.onvo.domain.feature.feed.PostCategory?,
    ): AppResult<Post, AppError> = createPost(content, visibility, attachment, category, catalog = null)

    override suspend fun createPost(
        content: PostContent,
        visibility: PostVisibility,
        attachment: UploadedMedia?,
        category: me.onvo.domain.feature.feed.PostCategory?,
        catalog: CatalogItem?,
    ): AppResult<Post, AppError> = try {
        val res = http.post {
            url(ApiV3.Posts)
            setBody(buildJsonObject {
                putContent(content, attachment, catalog = catalog)
                put("visibility", visibility.wireValue())
                category?.let { put("category", it.slug) }
            })
        }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val created = json.decodeFromString<Envelope<CreatePostV3Dto>>(raw).data
            ?: return AppResult.failure(AppError.Network.Serialization())
        // A hydration failure must not turn a committed write into a retryable publish failure.
        val fallback = content.toCreatedPost(created.messageId, created.postId).copy(visibility = visibility)
        when (val hydrated = fetchPost(created.messageId, created.postId)) {
            is AppResult.Success -> hydrated
            is AppResult.Failure -> AppResult.success(fallback)
        }
    } catch (t: Throwable) { AppResult.failure(t.toAppError()) }

    override suspend fun quotePost(messageId: String, content: PostContent, attachment: UploadedMedia?): AppResult<Post, AppError> = try {
        if (content.bodyText().isNullOrBlank()) return AppResult.failure(AppError.Network.ClientError(422, "A quote needs text"))
        val res = http.post {
            url(ApiV3.MessagesRepost)
            setBody(buildJsonObject { put("message_id", messageId.toLongOrZero()); putContent(content, attachment) })
        }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val created = json.decodeFromString<Envelope<QuoteCreatedV3Dto>>(raw).data
            ?: return AppResult.failure(AppError.Network.Serialization())
        val fallback = content.toCreatedPost(created.id, created.postId).copy(originalPostId = messageId)
        when (val hydrated = fetchPost(created.id, created.postId)) {
            is AppResult.Success -> hydrated
            is AppResult.Failure -> AppResult.success(fallback)
        }
    } catch (t: Throwable) { AppResult.failure(t.toAppError()) }

    override suspend fun setVisibility(postId: String, visibility: PostVisibility): AppResult<PostVisibility, AppError> = try {
        if (visibility == PostVisibility.Followers) return AppResult.failure(AppError.Network.ClientError(422, "Choose Public or Only me"))
        val res = http.patch { url("posts/$postId/visibility"); setBody(buildJsonObject { put("visibility", visibility.wireValue()) }) }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val saved = json.decodeFromString<Envelope<VisibilityV3Dto>>(raw).data ?: return AppResult.failure(AppError.Network.Serialization())
        AppResult.success(parseVisibility(saved.visibility))
    } catch (t: Throwable) { AppResult.failure(t.toAppError()) }

    // The v3 event sink records impressions as seen and returns a receipt, not view totals.
    override suspend fun recordViews(ids: List<String>): AppResult<List<PostViewCount>, AppError> {
        val idsToSend = ids.mapNotNull { it.toLongOrNull()?.takeIf { id -> id > 0 } }.distinct()
        if (idsToSend.size > 50) return AppResult.failure(AppError.Network.ClientError(422, "At most 50 impressions"))
        if (idsToSend.isEmpty()) return AppResult.success(emptyList())
        val events = idsToSend.map { id -> buildJsonObject { put("id", id); put("type", "impression") } }
        return when (val result = http.v3<EventReceipt>(ApiV3.FeedEvents, io.ktor.http.HttpMethod.Post,
            buildJsonObject { put("events", JsonArray(events)) })) {
            is AppResult.Failure -> result
            is AppResult.Success -> AppResult.success(emptyList())
        }
    }

    /**
     * v3 deletes are HARD via `DELETE /v3/messages { ids: [<messageId>] }`. [id] is the MESSAGE id.
     */
    override suspend fun deletePost(id: String): EmptyResult<AppError> = try {
        val res =
            http.delete {
                url(ApiV3.Messages)
                setBody(buildJsonObject { put("ids", JsonArray(listOf(JsonPrimitive(id.toLongOrZero())))) })
            }
        res.failureOrNull()?.let { return AppResult.failure(it) }
        AppResult.success(Unit)
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    /**
     * Undo-delete / restore is UNSUPPORTED on onvo-new-api: `DELETE /v3/messages` is a HARD delete with
     * no restore route. Returns a clean failure so the UI can surface "couldn't undo" rather than
     * silently believing it worked.
     *
     * TODO(onvo-new-api): if soft-delete + restore is needed, add a `POST /v3/messages/restore`
     * endpoint and a soft-delete column; until then this can only fail.
     */
    override suspend fun undoDelete(id: String): EmptyResult<AppError> = AppResult.failure(
        AppError.Network.ClientError(
            404,
            "Undo-delete is not supported by onvo-new-api (deletes are hard; no restore endpoint).",
        ),
    )

    // Like / bookmark toggles: `POST` adds, `DELETE` removes, body `{ message_id }`. The id is the
    // MESSAGE id (== Post.id). The `{ data:{ liked|bookmarked } }` payload is idempotent; we only need
    // the success/failure of the call (PostInteractionStore owns the optimistic flip + rollback).
    override suspend fun like(id: String): EmptyResult<AppError> = messageIdAction(ApiV3.Likes, id, delete = false)

    override suspend fun unlike(id: String): EmptyResult<AppError> = messageIdAction(ApiV3.Likes, id, delete = true)

    override suspend fun bookmark(id: String): EmptyResult<AppError> = messageIdAction(ApiV3.Bookmarks, id, delete = false)

    override suspend fun unbookmark(id: String): EmptyResult<AppError> = messageIdAction(ApiV3.Bookmarks, id, delete = true)

    /**
     * Pure repost: `POST /v3/messages/repost { message_id }` (no `body` ⇒ thin repost row, no new
     * message). [id] is the MESSAGE id of the post being reposted — the same id like/bookmark use.
     * (This differs from v2, where repost targeted the THREAD/host id; [PostInteractionStore] now
     * passes `Post.id` straight through.)
     */
    override suspend fun repost(id: String): EmptyResult<AppError> = try {
        val res =
            http.post {
                url(ApiV3.MessagesRepost)
                setBody(buildJsonObject { put("message_id", id.toLongOrZero()) })
            }
        res.failureOrNull()?.let { return AppResult.failure(it) }
        AppResult.success(Unit)
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    /** Undo a pure repost: `DELETE /v3/messages/:id/reposts`. [id] is the MESSAGE id. Idempotent. */
    override suspend fun unrepost(id: String): EmptyResult<AppError> = try {
        val res = http.delete { url(ApiV3.messageReposts(id)) }
        res.failureOrNull()?.let { return AppResult.failure(it) }
        AppResult.success(Unit)
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    override suspend fun fetchBookmarks(cursor: PageCursor): AppResult<PagedResult<Post>, AppError> = loadPage(ApiV3.PostsBookmarks, cursor)

    override suspend fun fetchPostLikers(
        postId: String,
        cursor: PageCursor,
    ): AppResult<PagedResult<User>, AppError> = fetchUserCards(ApiV3.postLikers(postId))

    override suspend fun fetchReposters(
        messageId: String,
        cursor: PageCursor,
    ): AppResult<PagedResult<User>, AppError> = fetchUserCards(ApiV3.postReposters(messageId))

    // ─── Internal helpers ────────────────────────────────────────────────────────────────────────

    /** Shared loader for every paginated MessageDto listing (`{ data:{ items, next_cursor, has_more } }`). */
    private suspend fun loadPage(
        path: String,
        cursor: PageCursor,
        refresh: Boolean = false,
    ): AppResult<PagedResult<Post>, AppError> = try {
        val res =
            http.get {
                url(path)
                parameter("limit", 20)
                if (refresh && cursor == PageCursor.FirstPage) parameter("refresh", "true")
                applyCursor(cursor)
            }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val page =
            json.decodeFromString<Envelope<MessagePageV3Dto>>(raw).data
                ?: return AppResult.success(PagedResult.empty())
        val posts = page.items.mapNotNull { it.toPost() }
        AppResult.success(
            PagedResult(
                items = posts.toPersistentList(),
                // Carry the opaque v3 cursor in the IdRange.lastId slot (repurposed); applyCursor reads
                // it back as `?cursor=`. null next_cursor ⇒ no further pages.
                nextCursor = page.nextCursor?.let { PageCursor.IdRange(lastId = it) },
                hasMore = page.hasMore ?: (page.nextCursor != null),
                feedSource = when (page.feedSource) { "following" -> FeedSource.Following; "trending" -> FeedSource.Trending; else -> null },
                hasFollowing = page.hasFollowing,
            ),
        )
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    /**
     * `GET /v3/posts/:id/likers` and `/reposters` both return `{ data: Author[] }` (reposters add
     * `reposted_at`/`quote`, which we ignore here). v3 is cursor-paginated but these list routes are
     * single-page in practice; we return a terminal page (no further cursor) so the UI stops cleanly.
     */
    private suspend fun fetchUserCards(path: String): AppResult<PagedResult<User>, AppError> = try {
        val res = http.get { url(path) }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val cards =
            json
                .decodeFromString<Envelope<List<AuthorV3Dto>>>(raw)
                .data
                .orEmpty()
                .map { it.toUser() }
                .filter { it.id.isNotBlank() }
        AppResult.success(
            PagedResult(items = cards.toPersistentList(), nextCursor = null, hasMore = false),
        )
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    private suspend fun messageIdAction(
        path: String,
        id: String,
        delete: Boolean,
    ): EmptyResult<AppError> = try {
        val body = buildJsonObject { put("message_id", id.toLongOrZero()) }
        val res =
            if (delete) {
                http.delete {
                    url(path)
                    setBody(body)
                }
            } else {
                http.post {
                    url(path)
                    setBody(body)
                }
            }
        res.failureOrNull()?.let { return AppResult.failure(it) }
        AppResult.success(Unit)
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    private suspend fun HttpResponse.failureOrNull(): AppError? = toAppErrorOrNull(bodyAsText())

    private fun io.ktor.client.request.HttpRequestBuilder.applyCursor(cursor: PageCursor) {
        // v3 cursor pagination: the opaque next_cursor string is stashed in IdRange.lastId by loadPage.
        when (cursor) {
            is PageCursor.IdRange -> cursor.lastId?.let { parameter("cursor", it) }
            is PageCursor.Offset -> Unit // v3 listings are cursor-only; ignore any stray offset cursor.
            PageCursor.FirstPage -> Unit
        }
    }

    /** Decode `{ data: MessageDto[] }` (thread) tolerantly, skipping any individually undecodable row. */
    private fun decodeMessageList(raw: String): List<MessageDtoV3> {
        val data =
            runCatching { json.decodeFromString<Envelope<List<JsonElement>>>(raw).data }.getOrNull().orEmpty()
        return data.mapNotNull { el ->
            (el as? JsonObject)?.let {
                runCatching { json.decodeFromJsonElement(MessageDtoV3.serializer(), it) }.getOrNull()
            }
        }
    }
}

// ─── v3 DTOs ──────────────────────────────────────────────────────────────────────────────────────
//
// onvo-new-api MessageDto (confirmed live shape — posts.service.ts). All ids are STRINGS; timestamps
// are ISO-8601 UTC. `media` is an arbitrary JSON blob (Type.Unknown) and `category` is the INDUSTRY
// classification ("general" when unclassified) — distinct from the legacy media-type category.

@Serializable
internal data class MessagePageV3Dto(
    @SerialName("feed_source") val feedSource: String? = null,
    @SerialName("has_following") val hasFollowing: Boolean? = null,
    val items: List<MessageDtoV3> = emptyList(),
    @SerialName("next_cursor") val nextCursor: String? = null,
    @SerialName("has_more") val hasMore: Boolean? = null,
)

@Serializable
internal data class MessageDtoV3(
    val id: String,
    val visibility: String = "public",
    val question: MessageDtoV3? = null,
    val quote: MessageDtoV3? = null,
    @SerialName("reposted_at") val repostedAt: String? = null,
    @SerialName("post_id") val postId: String? = null,
    @SerialName("parent_message_id") val parentMessageId: String? = null,
    @SerialName("quote_message_id") val quoteMessageId: String? = null,
    val body: String? = null,
    @SerialName("media_type") val mediaType: String? = null,
    val category: String? = null,
    @SerialName("media_url") val mediaUrl: String? = null,
    val media: JsonElement? = null,
    @SerialName("is_anonymous") val isAnonymous: Boolean = false,
    @SerialName("is_reply") val isReply: Boolean = false,
    @SerialName("is_root") val isRoot: Boolean? = null,
    @SerialName("is_seen") val isSeen: Boolean = false,
    @SerialName("sender_vuse") val senderVuse: String? = null,
    @SerialName("sender_hint") val senderHint: InboxSenderHintV3Dto? = null,
    val flagged: Boolean = false,
    @SerialName("flagged_reason") val flaggedReason: String? = null,
    val author: AuthorV3Dto? = null,
    @SerialName("reposted_by") val repostedBy: AuthorV3Dto? = null,
    val counts: CountsV3Dto = CountsV3Dto(),
    val viewer: ViewerV3Dto = ViewerV3Dto(),
    @SerialName("last_activity_at") val lastActivityAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
internal data class AuthorV3Dto(
    val id: String? = null,
    val username: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("is_following") val isFollowing: Boolean = false,
    @SerialName("follow_requested") val followRequested: Boolean = false,
    @SerialName("is_private") val isPrivate: Boolean = false,
    @SerialName("is_verified") val isVerified: Boolean = false,
    val country: String? = null,
)

@Serializable
internal data class CountsV3Dto(
    val views: Int? = null,
    val likes: Int = 0,
    val reposts: Int = 0,
    val replies: Int = 0,
    val bookmarks: Int = 0,
)

@Serializable
internal data class ViewerV3Dto(
    val liked: Boolean = false,
    val bookmarked: Boolean = false,
    val reposted: Boolean = false,
)

/** `POST /v3/posts` success payload: `{ post_id, message_id }`. */
@Serializable
internal data class CreatePostV3Dto(
    @SerialName("post_id") val postId: String = "",
    @SerialName("message_id") val messageId: String = "",
)

// ─── v3 mappers ─────────────────────────────────────────────────────────────────────────────────

@OptIn(kotlin.time.ExperimentalTime::class)
internal fun MessageDtoV3.toPost(): Post? {
    val a = author
    val ts =
        createdAt?.let { runCatching { Instant.parse(it) }.getOrNull() }
            ?: Instant.fromEpochMilliseconds(0)
    return Post(
        // Post.id is the MESSAGE id — the like/bookmark/repost target and what /v3/posts/:id replies key on.
        id = id,
        authorId = a?.id.orEmpty(),
        authorUsername = a?.username.orEmpty(),
        authorFullname = a?.displayName?.takeIf { it.isNotBlank() },
        authorAvatarUrl = a?.avatarUrl,
        authorIsVerified = a?.isVerified == true,
        createdAt = ts,
        content = quote?.let { source -> PostContent.Repost(body, PostPreview(
            id = source.id, authorUsername = source.author?.username.orEmpty(), excerpt = source.body.orEmpty(),
            threadId = source.postId, authorFullname = source.author?.displayName, authorAvatarUrl = source.author?.avatarUrl,
            authorIsVerified = source.author?.isVerified == true, isAnonymous = source.isAnonymous,
            content = buildPostContent(source.body, source.mediaType, source.media, source.mediaUrl),
        )) } ?: buildPostContent(body, mediaType, media, mediaUrl),
        replyToId = parentMessageId,
        originalPostId = quoteMessageId,
        engagement =
            PostEngagement(
                likeCount = counts.likes,
                replyCount = counts.replies,
                repostCount = counts.reposts,
                bookmarkCount = counts.bookmarks,
                viewCount = counts.views?.coerceAtLeast(0) ?: 0,
            ),
        viewerActions =
            ViewerActions(
                liked = viewer.liked,
                bookmarked = viewer.bookmarked,
                reposted = viewer.reposted,
                muted = false,
            ),
        // threadId is the POST/thread id (`post_id`) — used for `GET /v3/posts/:id` (thread fetch).
        threadId = postId,
        isAnonymous = isAnonymous,
        flagged = flagged,
        flaggedReason = flaggedReason,
        visibility = parseVisibility(visibility),
        isRoot = postId != null && (isRoot ?: (counts.views != null || question != null)),
        question = question?.toPost()?.copy(isRoot = false),
        repostedBy = repostedBy?.let { Reposter(it.id.orEmpty(), it.username.orEmpty(), it.avatarUrl, it.isVerified) },
        repostedAt = repostedAt?.let { runCatching { Instant.parse(it) }.getOrNull() },
        senderHint = senderHint?.takeIf { isAnonymous }?.let { hint ->
            when (hint.state) {
                "locked" -> InboxSenderHint.Locked
                "revealed" -> InboxSenderHint.Revealed(
                    id = hint.id?.takeIf { it.isNotBlank() },
                    country = hint.country?.takeIf { it.isNotBlank() },
                    device = hint.device?.takeIf { it.isNotBlank() },
                )
                else -> null
            }
        },
    )
}

/** Map a v3 [AuthorV3Dto] (likers/reposters list) to the domain [User]. Thin — only id/name/avatar. */
private fun AuthorV3Dto.toUser(): User = User(
    id = id.orEmpty(),
    username = username.orEmpty(),
    fullName = displayName.orEmpty(),
    firstName = "",
    bio = "",
    avatarUrl = avatarUrl,
    coverUrl = null,
    isVerified = isVerified,
    hasPlus = false,
    postsCount = 0,
    followersCount = "0",
    followingCount = "0",
    socialLinks = persistentListOf<SocialLink>(),
    isBlocked = false,
    isMuted = false,
    isFollowing = isFollowing,
    followRequested = followRequested,
    isPrivate = isPrivate,
    isFollowedBy = false,
)

internal fun PostContent.bodyText(): String? = when (this) {
    is PostContent.Text -> text
    is PostContent.Media -> text
    is PostContent.Music -> text
    is PostContent.Drawing -> text
    is PostContent.Code -> text
    is PostContent.Repost -> text
    is PostContent.Movie -> text
}

private fun PostContent.mediaTypeOrNull(): String? = when (this) {
    is PostContent.Media -> if (media.firstOrNull()?.kind == MediaKind.Gif) "gif" else "image"
    is PostContent.Music -> "music"
    is PostContent.Drawing -> "draw"
    is PostContent.Movie -> "movie"
    is PostContent.Text, is PostContent.Code, is PostContent.Repost -> null
}

/** Parse a string id to Long for the v3 numeric `message_id`/`ids` bodies; 0 when blank/non-numeric. */
private fun String.toLongOrZero(): Long = trim().toLongOrNull() ?: 0L

/**
 * Builds a minimal local [Post] from a create-post response. The backend echoes only the ids, so
 * author/engagement default to empty/zero and the feed refresh fills the rest; the composer only
 * needs success + the new message id.
 */
@OptIn(kotlin.time.ExperimentalTime::class)
internal fun PostContent.toCreatedPost(
    id: String,
    threadId: String,
): Post = Post(
    id = id,
    authorId = "",
    authorUsername = "",
    authorFullname = null,
    authorAvatarUrl = null,
    authorIsVerified = false,
    createdAt =
        kotlin.time.Clock.System
            .now(),
    content = this,
    replyToId = null,
    originalPostId = null,
    engagement = PostEngagement(likeCount = 0, replyCount = 0, repostCount = 0, bookmarkCount = 0, viewCount = 0),
    viewerActions = ViewerActions(liked = false, bookmarked = false, reposted = false, muted = false),
    threadId = threadId.takeIf { it.isNotBlank() },
)

/** Lenient JSON used by the shared media parsers (skips unknown keys; tolerant of mixed shapes). */
private val LenientFeedJson =
    Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

private val JsonPrimitive.contentOrNull: String?
    get() =
        try {
            content
        } catch (_: Throwable) {
            null
        }

// ─── Shared media mapping (REUSED by the inbox parser in RealRepositories.kt — keep `internal`) ─────
//
// `buildPostContent` + the per-media parsers below are the single source of truth for turning a
// `media_type` + media blob into a [PostContent]. They are media-shape (not endpoint) specific and
// work for both the v3 `media` JSON blob and the legacy inbox `media_content`, so the not-yet-migrated
// inbox (`RealRepositories.InboxMessageDto.toDomain`) reuses them verbatim.

/**
 * Builds the post body from a node's `media_type` + media blob:
 *  - image/gif  → [PostContent.Media]
 *  - movie      → [PostContent.Movie]
 *  - music      → [PostContent.Music]
 *  - draw       → [PostContent.Drawing]
 *  - otherwise  → plain [PostContent.Text]
 *
 * Dispatches on `media_type` FIRST (RN `MediaRender.jsx` does `switch (type)`) so a reshaped music
 * object carrying a `title` isn't mis-claimed by the movie parser.
 */
internal fun buildPostContent(
    text: String?,
    mediaType: String?,
    mediaContent: JsonElement?,
    mediaUrl: String? = null,
): PostContent {
    val body = text?.takeIf { it.isNotBlank() }
    if (!mediaUrl.isNullOrBlank()) {
        val type = mediaType?.lowercase().orEmpty()
        if (type == "draw" || type == "drawing") return PostContent.Drawing(body, mediaUrl)
        if (type == "image" || type.startsWith("image/") || type == "gif" || type == "video" || type.startsWith("video/")) {
            val kind = when { type == "gif" || type == "image/gif" -> MediaKind.Gif; type.startsWith("video") -> MediaKind.Video; else -> MediaKind.Image }
            return PostContent.Media(body, persistentListOf(PostMedia(mediaUrl, kind, null, null)))
        }
    }
    when (mediaType?.lowercase()) {
        "draw", "drawing" -> parseDrawing(mediaType, mediaContent)?.let { return PostContent.Drawing(text = body, imageUrl = it) }
        "music", "song" -> parseTrackPreview(mediaType, mediaContent)?.let { return PostContent.Music(text = body, track = it) }
        "movie" -> parseMoviePreview(mediaType, mediaContent)?.let { return PostContent.Movie(text = body, movie = it) }
        "image", "gif" ->
            parsePostImage(mediaType, mediaContent)?.let {
                return PostContent.Media(text = body, media = persistentListOf(it))
            }
    }
    // Fallback: only the strictly-typed image parser is safe to apply blindly.
    parsePostImage(mediaType, mediaContent)?.let {
        return PostContent.Media(text = body, media = persistentListOf(it))
    }
    // A declared attachment with a lost URL is still an attachment. Keep its region and let
    // the message-authorized loader show unavailable/retry instead of an empty text card.
    val type = mediaType?.lowercase().orEmpty()
    if (type == "draw" || type == "drawing") return PostContent.Drawing(body, "")
    if (type == "image" || type.startsWith("image/") || type == "gif" || type == "video" || type.startsWith("video/")) {
        val kind = when { type == "gif" || type == "image/gif" -> MediaKind.Gif; type.startsWith("video") -> MediaKind.Video; else -> MediaKind.Image }
        return PostContent.Media(body, persistentListOf(PostMedia("", kind, null, null)))
    }
    return PostContent.Text(text.orEmpty())
}

private fun parseTrackPreview(
    type: String?,
    content: JsonElement?,
): TrackPreview? {
    val obj = unwrapMediaObject(content) ?: return null
    val title =
        obj["nm"]?.jsonPrimitive?.contentOrNull
            ?: obj["title"]?.jsonPrimitive?.contentOrNull
    val id =
        obj["id"]?.jsonPrimitive?.contentOrNull
            ?: obj["url"]?.jsonPrimitive?.contentOrNull
            ?: return null
    val meta = obj["meta"] as? JsonObject
    val artist =
        obj["subtitle"]?.jsonPrimitive?.contentOrNull
            ?: meta?.get("artist")?.jsonPrimitive?.contentOrNull
            ?: obj["art"]?.jsonPrimitive?.contentOrNull
            ?: obj["artist"]?.jsonPrimitive?.contentOrNull
            ?: ""
    val artwork =
        obj["image"]?.jsonPrimitive?.contentOrNull
            ?: obj["image_url"]?.jsonPrimitive?.contentOrNull
            ?: obj["bimg"]?.jsonPrimitive?.contentOrNull
            ?: obj["posterLarge"]?.jsonPrimitive?.contentOrNull
            ?: obj["poster"]?.jsonPrimitive?.contentOrNull
            ?: obj["img"]?.jsonPrimitive?.contentOrNull
    val durationMs =
        (meta?.get("duration") ?: obj["duration_ms"] ?: obj["duration"])?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
    return TrackPreview(
        trackId = id,
        title = title ?: if (type?.lowercase() == "music") id else "",
        artist = artist,
        artworkUrl = artwork?.takeIf { it.isNotBlank() },
        durationMs = durationMs,
    )
}

private fun parseDrawing(
    type: String?,
    content: JsonElement?,
): String? {
    if (type?.lowercase() != "draw") return null
    unwrapMediaObject(content)?.let { obj ->
        val url =
            obj["data"]?.jsonPrimitive?.contentOrNull
                ?: obj["url"]?.jsonPrimitive?.contentOrNull
                ?: obj["img"]?.jsonPrimitive?.contentOrNull
        if (!url.isNullOrBlank()) return url
    }
    val prim = content as? JsonPrimitive
    if (prim?.isString == true) {
        val raw = prim.content
        if (raw.isNotBlank() && !raw.trimStart().startsWith("{")) return raw
    }
    return null
}

/** Unwraps a media blob (JSON object inline, or a JSON-encoded string). */
private fun unwrapMediaObject(content: JsonElement?): JsonObject? = when (content) {
    is JsonObject -> content
    is JsonPrimitive ->
        if (content.isString) {
            runCatching { LenientFeedJson.parseToJsonElement(content.content) as? JsonObject }.getOrNull()
        } else {
            null
        }
    else -> null
}

private const val TMDB_W342 = "https://image.tmdb.org/t/p/w342/"
private const val TMDB_W1280 = "https://image.tmdb.org/t/p/w1280"

private fun parseMoviePreview(
    type: String?,
    content: JsonElement?,
): MoviePreview? {
    val obj = unwrapMediaObject(content) ?: return null
    val resolvedType = (type ?: obj["type"]?.jsonPrimitive?.contentOrNull)?.lowercase()
    if (type?.lowercase() != "movie" && resolvedType != "movie" && obj["title"] == null && obj["name"] == null) return null
    val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return null
    val meta = obj["meta"] as? JsonObject
    val kind = (meta?.get("kind") ?: obj["kind"] ?: obj["type"])?.jsonPrimitive?.contentOrNull ?: "movie"
    val title =
        obj["title"]?.jsonPrimitive?.contentOrNull
            ?: obj["name"]?.jsonPrimitive?.contentOrNull
            ?: ""
    val poster = (obj["image"] ?: obj["poster_url"] ?: obj["poster"])?.jsonPrimitive?.contentOrNull
    val background = (obj["backdrop"] ?: obj["background"])?.jsonPrimitive?.contentOrNull
    val logo = obj["logo"] as? JsonObject
    val logoImage = logo?.get("image")?.jsonPrimitive?.contentOrNull
    return MoviePreview(
        id = id,
        type = kind,
        title = title,
        posterUrl = poster?.takeIf { it.isNotBlank() }?.let { if (it.startsWith("https://")) it else TMDB_W342 + it },
        backdropUrl = background?.takeIf { it.isNotBlank() }?.let { if (it.startsWith("https://")) it else TMDB_W1280 + it },
        logoUrl = logoImage?.takeIf { it.isNotBlank() }?.let { if (it.startsWith("https://")) it else TMDB_W342 + it },
        logoWidth = logo?.get("width")?.jsonPrimitive?.intOrNull,
        logoHeight = logo?.get("height")?.jsonPrimitive?.intOrNull,
        rate = (meta?.get("rate") ?: obj["rate"])?.jsonPrimitive?.doubleOrNull ?: 0.0,
        raters = (meta?.get("raters") ?: obj["raters"])?.jsonPrimitive?.intOrNull ?: 0,
        runtimeMinutes = (meta?.get("runtime") ?: obj["runtime"])?.jsonPrimitive?.intOrNull,
        episodesCount = obj["episodes_count"]?.jsonPrimitive?.intOrNull,
        overview = (meta?.get("overview") ?: obj["overview"])?.jsonPrimitive?.contentOrNull.orEmpty(),
    )
}

private fun parsePostImage(
    type: String?,
    content: JsonElement?,
): PostMedia? {
    val obj: JsonObject =
        when (content) {
            is JsonObject -> content
            is JsonPrimitive ->
                if (content.isString) {
                    runCatching { LenientFeedJson.parseToJsonElement(content.content) as? JsonObject }.getOrNull() ?: return null
                } else {
                    return null
                }

            else -> return null
        }
    val resolvedType = (type ?: obj["type"]?.jsonPrimitive?.contentOrNull)?.lowercase()
    if (resolvedType != null && resolvedType != "image" && resolvedType != "gif") return null
    val url =
        obj["url"]?.jsonPrimitive?.contentOrNull
            ?: (obj["data"] as? JsonArray)?.firstOrNull()?.let { el ->
                (el as? JsonObject)?.get("url")?.jsonPrimitive?.contentOrNull
                    ?: (el as? JsonPrimitive)?.contentOrNull
            }
            ?: return null
    if (url.isBlank()) return null
    val kind = if (resolvedType == "gif") MediaKind.Gif else MediaKind.Image
    return PostMedia(url = url, kind = kind, width = null, height = null)
}

@Serializable private data class EditMessageV3Dto(val id: String = "")
@Serializable private data class QuoteCreatedV3Dto(val id: String, @SerialName("post_id") val postId: String)
@Serializable private data class VisibilityV3Dto(val visibility: String)
internal fun PostVisibility.wireValue(): String = name.lowercase()
internal fun parseVisibility(value: String): PostVisibility = when(value) {
    "public" -> PostVisibility.Public
    "followers" -> PostVisibility.Followers
    else -> PostVisibility.Private
}
internal fun kotlinx.serialization.json.JsonObjectBuilder.putContent(
    content: PostContent,
    attachment: UploadedMedia?,
    catalog: CatalogItem? = null,
    includeUploadId: Boolean = true,
) {
    put("body", content.bodyText().orEmpty())
    if (catalog != null) {
        put("media", buildJsonObject {
            when (catalog.kind) {
                CatalogKind.Song -> {
                    put("type", "song")
                    put("id", catalog.id)
                }
                CatalogKind.Movie -> {
                    put("type", "movie")
                    put("id", catalog.id)
                    put("kind", "movie")
                }
                CatalogKind.Television -> {
                    put("type", "movie")
                    put("id", catalog.id)
                    put("kind", "tv")
                }
            }
        })
        return
    }
    if (content is PostContent.Movie || content is PostContent.Music) {
        put("media", buildJsonObject {
            when (content) {
                is PostContent.Music -> {
                    put("type", "song")
                    put("id", content.track.trackId)
                }
                is PostContent.Movie -> {
                    put("type", "movie")
                    put("id", content.movie.id)
                    put("kind", if (content.movie.type in listOf("tv", "series")) "tv" else "movie")
                }
                else -> Unit
            }
        })
        return
    }
    val url = attachment?.mediaUrl ?: when(content) {
        is PostContent.Drawing -> content.imageUrl
        is PostContent.Media -> content.media.firstOrNull()?.url
        else -> null
    }
    if (!url.isNullOrBlank()) {
        put("media_url", url)
        put("media_type", attachment?.mediaType ?: content.mediaTypeOrNull().orEmpty())
        if (includeUploadId) {
            attachment?.mediaUploadId?.let { put("media_upload_id", it) }
        }
    }
}

@Serializable private data class EventReceipt(val recorded: Int)
