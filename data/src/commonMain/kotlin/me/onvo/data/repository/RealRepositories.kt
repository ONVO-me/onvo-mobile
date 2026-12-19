package me.onvo.data.repository

import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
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
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.data.cache.ResponseCache
import me.onvo.data.config.ApiV3
import me.onvo.data.http.Envelope
import me.onvo.data.http.toAppError
import me.onvo.data.http.toAppErrorOrNull
import me.onvo.domain.common.PageCursor
import me.onvo.domain.common.PagedResult
import me.onvo.domain.feature.feed.Post
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.feature.media.UploadedMedia
import me.onvo.domain.feature.messaging.Conversation
import me.onvo.domain.feature.messaging.InboxBucket
import me.onvo.domain.feature.messaging.InboxRules
import me.onvo.domain.feature.messaging.InboxSenderHint
import me.onvo.domain.feature.messaging.InboxTab
import me.onvo.domain.feature.messaging.Message
import me.onvo.domain.feature.messaging.MessageSnippet
import me.onvo.domain.feature.profile.User
import me.onvo.domain.feature.profile.UserSettings
import me.onvo.domain.feature.stories.Story
import me.onvo.domain.feature.stories.StoryFeed
import me.onvo.domain.feature.stories.StoryGroup
import me.onvo.domain.feature.stories.StoryViewer
import me.onvo.domain.feature.stories.StoryViewersPage
import me.onvo.domain.repository.AccountDeletionType
import me.onvo.domain.repository.BlockedRow
import me.onvo.domain.repository.BlockingRepository
import me.onvo.domain.repository.CatalogItem
import me.onvo.domain.repository.DirectConversation
import me.onvo.domain.repository.DirectMessagesRepository
import me.onvo.domain.repository.DmMediaAttachment
import me.onvo.domain.repository.InboxPrefs
import me.onvo.domain.repository.LinkCard
import me.onvo.domain.repository.MessagingRepository
import me.onvo.domain.repository.NotificationPrefs
import me.onvo.domain.repository.ProfileLinkItem
import me.onvo.domain.repository.ReportTarget
import me.onvo.domain.repository.ReportingRepository
import me.onvo.domain.repository.SafetySettings
import me.onvo.domain.repository.SettingsAccountInfo
import me.onvo.domain.repository.SettingsInfo
import me.onvo.domain.repository.SettingsRepository
import me.onvo.domain.repository.StoriesRepository

/**
 * onvo-new-api (`/v3`) implementations of the Stories / Messaging / Settings / Blocking / Reporting
 * repositories.
 *
 * Every authenticated call goes through the shared Ktor client whose `defaultRequest` pins the
 * `<host>/v3/` base and attaches the Bearer access token (transparent refresh handled by the
 * `HttpSend` interceptor). Success bodies are the `{ data, meta? }` [Envelope]; failures arrive with
 * a real non-2xx status + `{ error:{code,message} }` and are mapped by [toAppErrorOrNull].
 *
 * Each catch block rethrows [kotlin.coroutines.cancellation.CancellationException] via
 * [Throwable.toAppError] before mapping, so structured concurrency stays intact.
 */
private val lenientJson =
    Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

private suspend fun HttpResponse.failureOrNull(): AppError? = toAppErrorOrNull(bodyAsText())

// ─── Stories ──────────────────────────────────────────────────────────────────

/**
 * `/v3` implementation of [StoriesRepository]:
 *  - tray:   `GET /v3/stories` (cursor/limit paginated via `meta`) grouped by `user_id` into
 *    [StoryGroup] rings, splitting the caller's own stories into `ownStories`.
 *  - create: uploads bytes via Oblien permit (`uploadPermitMedia`), then `POST /v3/stories`.
 *  - view:   `POST /v3/stories/views` body `{ id }` (numeric).
 *  - delete: `DELETE /v3/stories` body `{ id }` (numeric).
 *  - like:   `POST` / `DELETE /v3/stories/:id/likes`.
 *  - viewers:`GET /v3/stories/viewers?story_id=` (author-only; `[]` for non-authors).
 */
class StoriesRepositoryImpl(
    private val http: HttpClient,
    @Suppress("unused") private val baseUrlProvider: me.onvo.data.config.BaseUrlProvider,
    private val fileReader: me.onvo.platform.storage.LocalFileReader,
) : StoriesRepository {
    private val json = lenientJson

    override suspend fun fetchStory(id: String): AppResult<Story?, AppError> = try {
        val res = http.get { url("stories/$id") }
        val raw = res.bodyAsText()
        if (res.status.value == 404 || res.status.value == 410) return AppResult.success(null)
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val story = json.decodeFromString<Envelope<StoryV3Dto>>(raw).data?.toDomain()
            ?: return AppResult.failure(AppError.Network.ClientError(502, "Invalid story response"))
        AppResult.success(story.takeIf { it.id == id && it.expiresAt > kotlin.time.Clock.System.now() })
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (t: Throwable) { AppResult.failure(t.toAppError()) }

    override suspend fun fetchStoriesFeed(cursor: PageCursor): AppResult<StoryFeed, AppError> = try {
        val viewerId = currentUserIdOrNull()
        val res =
            http.get {
                url(ApiV3.Stories)
                when (cursor) {
                    is PageCursor.IdRange -> cursor.lastId?.let { parameter("cursor", it) }
                    is PageCursor.Offset -> {
                        if (cursor.offset > 0) parameter("cursor", cursor.offset.toString())
                        parameter("limit", cursor.limit)
                    }
                    PageCursor.FirstPage -> parameter("limit", 12)
                }
            }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val envelope = json.decodeFromString<Envelope<List<StoryV3Dto>>>(raw)
        val stories = envelope.data.orEmpty().map { it.toDomain() }
        val own = stories.filter { viewerId != null && it.authorId == viewerId }
        val followed =
            stories
                .filter { viewerId == null || it.authorId != viewerId }
                .groupBy { it.authorId }
                .map { (_, group) ->
                    val first = group.first()
                    StoryGroup(
                        authorId = first.authorId,
                        authorUsername = first.authorUsername,
                        authorFullname = first.authorFullname,
                        authorAvatarUrl = first.authorAvatarUrl,
                        stories = group.toPersistentList(),
                        hasUnviewed = group.any { !it.viewerHasViewed },
                    )
                }
        val nextCursor = envelope.meta?.cursor?.takeIf { it.isNotBlank() }?.let { PageCursor.IdRange(lastId = it) }
        val hasMore = envelope.meta?.hasMore == true && nextCursor != null
        AppResult.success(
            StoryFeed(
                ownStories = own.toPersistentList(),
                followedStories = followed.toPersistentList(),
                hasMore = hasMore,
                nextCursor = nextCursor,
            ),
        )
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    override suspend fun fetchStoryViews(
        storyId: String,
        cursor: PageCursor,
    ): AppResult<StoryViewersPage, AppError> = try {
        // Author-only: `GET /v3/stories/viewers?story_id=` returns `[]` for non-authors (no error).
        // No total/pagination ship, so totalCount = the page size and there's no further page.
        val res =
            http.get {
                url(ApiV3.StoriesViewers)
                parameter("story_id", storyId)
            }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val viewers =
            json
                .decodeFromString<Envelope<List<StoryViewerV3Dto>>>(raw)
                .data
                .orEmpty()
                .map { it.toDomain() }
        AppResult.success(
            StoryViewersPage(
                viewers = viewers.toPersistentList(),
                totalCount = viewers.size,
                nextCursor = null,
                hasMore = false,
            ),
        )
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    /** `POST /v3/stories/views` body `{ id }` (numeric). Idempotent. */
    override suspend fun markViewed(storyId: String): EmptyResult<AppError> = try {
        val res =
            http.post {
                url(ApiV3.StoriesViews)
                setBody(buildJsonObject { put("id", storyId.toLongOrZero()) })
            }
        res.failureOrNull()?.let { return AppResult.failure(it) }
        AppResult.success(Unit)
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    /** `POST /v3/stories/:id/likes`. Idempotent. */
    override suspend fun like(storyId: String): EmptyResult<AppError> = try {
        val res = http.post { url(ApiV3.storyLikes(storyId)) }
        res.failureOrNull()?.let { return AppResult.failure(it) }
        AppResult.success(Unit)
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    /** `DELETE /v3/stories/:id/likes`. Idempotent. */
    override suspend fun unlike(storyId: String): EmptyResult<AppError> = try {
        val res = http.delete { url(ApiV3.storyLikes(storyId)) }
        res.failureOrNull()?.let { return AppResult.failure(it) }
        AppResult.success(Unit)
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    /** `DELETE /v3/stories` body `{ id }` (numeric). Removes the caller's own story; idempotent. */
    override suspend fun delete(storyId: String): EmptyResult<AppError> = try {
        val res =
            http.delete {
                url(ApiV3.Stories)
                setBody(buildJsonObject { put("id", storyId.toLongOrZero()) })
            }
        res.failureOrNull()?.let { return AppResult.failure(it) }
        AppResult.success(Unit)
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    /**
     * Uploads local image bytes via the Oblien permit flow (`POST /v3/uploads/permit` -> CDN ->
     * `GET /v3/uploads/status/{id}`) and publishes the story via `POST /v3/stories`.
     */
    override suspend fun createStory(
        imageLocalPath: String,
        caption: String?,
    ): AppResult<Story, AppError> = try {
        val generation = me.onvo.domain.session.SessionGeneration.current
        val bytes = fileReader.readBytes(imageLocalPath) ?: return AppResult.failure(AppError.Local.NotFound(imageLocalPath))
        requireSession(generation)
        val type = if (bytes.size >= 8 && bytes[0] == (-119).toByte() && bytes[1] == 80.toByte()) "image/png" else "image/jpeg"
        val uploaded = when (val result = uploadPermitMedia(http, bytes, "story", type)) {
            is AppResult.Success -> result.value
            is AppResult.Failure -> return result
        }
        val res =
            http.post {
                url(ApiV3.Stories)
                setBody(
                    buildJsonObject {
                        put("upload_id", uploaded.mediaUploadId)
                        if (!caption.isNullOrBlank()) put("caption", caption)
                    },
                )
            }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val created =
            json.decodeFromString<Envelope<CreateStoryV3Dto>>(raw).data
                ?: return AppResult.failure(AppError.Network.Serialization())
        // The response is only `{ id }`; build a minimal domain Story from the id + inputs. Counts and
        // viewer flags default to zero/false (the tray refresh hydrates the rest) — nothing fabricated.
        AppResult.success(minimalStory(id = created.id, mediaUrl = uploaded.mediaUrl, caption = caption))
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    /** `GET /v3/auth/status` → the caller's numeric id as a String, or null on any failure. */
    private suspend fun currentUserIdOrNull(): String? = try {
        val res = http.get { url(ApiV3.AuthStatus) }
        val raw = res.bodyAsText()
        if (res.toAppErrorOrNull(raw) != null) {
            null
        } else {
            json
                .decodeFromString<Envelope<StoryStatusV3Dto>>(raw)
                .data
                ?.user
                ?.id
        }
    } catch (t: Throwable) {
        if (t is kotlin.coroutines.cancellation.CancellationException) throw t
        null
    }
}

// ─── Stories v3 DTOs + mappers ──────────────────────────────────────────────────────────────────

/** `GET /v3/stories` array element (stories.routes.ts `StoryDto`). All ids STRING; timestamps ISO-8601. */
@Serializable
internal data class StoryV3Dto(
    val id: String = "",
    @SerialName("user_id") val userId: String = "",
    val username: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("image_url") val imageUrl: String? = null,
    @SerialName("image_id") val imageId: String? = null,
    val caption: String? = null,
    @SerialName("likes_count") val likesCount: Int = 0,
    @SerialName("viewers_count") val viewersCount: Int = 0,
    val liked: Boolean = false,
    val seen: Boolean = false,
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

/** `GET /v3/stories/viewers` array element (stories.routes.ts `ViewerDto`). */
@Serializable
internal data class StoryViewerV3Dto(
    val id: String = "",
    val username: String = "",
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("viewed_at") val viewedAt: String? = null,
    val liked: Boolean = false,
)

/** `POST /v3/stories` success payload: `{ id }`. */
@Serializable
internal data class CreateStoryV3Dto(
    val id: String = "",
)

/** Minimal `GET /v3/auth/status` shape — only the viewer's id (to split the own story). */
@Serializable
internal data class StoryStatusV3Dto(
    val user: StoryStatusUserV3Dto = StoryStatusUserV3Dto(),
)

@Serializable
internal data class StoryStatusUserV3Dto(
    val id: String = "",
)

@OptIn(kotlin.time.ExperimentalTime::class)
internal fun StoryV3Dto.toDomain(): Story = Story(
    id = id,
    authorId = userId,
    authorUsername = username.orEmpty().removePrefix("@"),
    authorFullname = displayName.orEmpty(),
    authorAvatarUrl = avatarUrl,
    createdAt = createdAt.toInstantOrEpoch(),
    expiresAt = expiresAt.toInstantOrEpoch(),
    // The header prefers `relativeTime` when present; v3 ships ISO instants, not a label, so leave null
    // (the header computes from createdAt).
    relativeTime = null,
    mediaUrl = imageUrl.orEmpty(),
    caption = caption,
    likeCount = likesCount,
    viewCount = viewersCount,
    viewerHasLiked = liked,
    viewerHasViewed = seen,
)

internal fun StoryViewerV3Dto.toDomain(): StoryViewer = StoryViewer(
    id = id,
    fullname = displayName?.takeIf { it.isNotBlank() } ?: username.removePrefix("@"),
    avatarUrl = avatarUrl,
    isLiked = liked,
    // The viewers list never includes ghost (hide_stories_view) viewers — every listed viewer is real.
    isAnonymous = false,
    time = viewedAt,
    username = username.removePrefix("@"),
)

@OptIn(kotlin.time.ExperimentalTime::class)
private fun minimalStory(
    id: String,
    mediaUrl: String,
    caption: String?,
): Story = Story(
    id = id,
    authorId = "",
    authorUsername = "",
    authorFullname = "",
    authorAvatarUrl = null,
    createdAt =
        kotlin.time.Clock.System
            .now(),
    expiresAt =
        kotlin.time.Clock.System
            .now(),
    relativeTime = null,
    mediaUrl = mediaUrl,
    caption = caption,
    likeCount = 0,
    viewCount = 0,
    viewerHasLiked = false,
    viewerHasViewed = false,
)

// ─── Messaging ────────────────────────────────────────────────────────────────

/**
 * onvo-new-api (`/v3`) [MessagingRepository].
 *
 * Wire ↔ domain (see `onvo-new-api/src/modules/{posts,messages,dms,user_actions}`):
 *  - inbox:  `GET /v3/posts/inbox?cursor=&limit=` (Archive tab → there is no archived inbox listing on
 *    v3 — archived messages are simply removed from the inbox, so Archive returns the same inbox feed.
 *    ADAPTATION documented at [fetchInbox]). Each inbound message maps to a [Conversation] card.
 *  - send anon question: `POST /v3/messages` body `{ recipient, body, is_anonymous?, media_type?,
 *    media_url? }` (`recipient` accepts id or username; we pass the user id).
 *  - reply (publish): `POST /v3/posts/:threadId/replies` body `{ body, parent_message_id? }`
 *    ([threadId] = the post id passed by the caller).
 *  - conversation: `GET /v3/dms/:user_id` (DM thread) → [Message]s.
 *  - archive/unarchive: `POST /v3/messages/{archive,unarchive}` body `{ ids:[<numeric>] }`.
 *  - mute/unmute: NO per-conversation mute on v3. ADAPTED to the user-level block: `POST /v3/mutes`
 *    keyed by the OTHER user's id ([conversationId] is the conversation card id which == the message
 *    id, NOT a user id) — see the SEMANTIC SHIFT note at [mute]. Because the card id is not a user id
 *    we can't reliably mute from a conversation id, so mute/unmute fail cleanly rather than mute the
 *    wrong account.
 *  - delete conversation: `DELETE /v3/messages` body `{ ids:[<numeric>] }` (hard delete of the card).
 *  - inbox rules: read/written via the settings preferences `inbox` blob (`GET /v3/settings` +
 *    `POST /v3/settings/preferences`).
 */
class MessagingRepositoryImpl(
    private val http: HttpClient,
    private val responseCache: ResponseCache? = null,
) : MessagingRepository, DirectMessagesRepository {
    private val json = lenientJson

    override suspend fun markSeen(ids: List<String>): EmptyResult<AppError> = try {
        val numericIds = ids.distinct().map { it.toLongOrNull()?.takeIf { number -> number > 0 } }
        if (numericIds.isEmpty()) return AppResult.success(Unit)
        if (numericIds.size > 200 || numericIds.any { it == null }) {
            return AppResult.failure(AppError.Network.ClientError(422, "Invalid message IDs"))
        }
        val res = http.post {
            url("${ApiV3.Messages}/seen")
            setBody(buildJsonObject { put("ids", JsonArray(numericIds.map { JsonPrimitive(it!!) })) })
        }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        // A blank/malformed 200 response must not silently clear the unread cue.
        val confirmation = json.decodeFromString<Envelope<InboxSeenV3Dto>>(raw).data
        if (confirmation?.affected != numericIds.size) AppResult.failure(AppError.Network.Serialization())
        else AppResult.success(Unit)
    } catch (t: Throwable) { AppResult.failure(t.toAppError()) }

    override suspend fun fetchInboxMessage(id: String): AppResult<Conversation?, AppError> = try {
        val res = http.get { url(ApiV3.PostsInbox); parameter("message_id", id) }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val page = json.decodeFromString<Envelope<InboxPageV3Dto>>(raw).data
            ?: return AppResult.failure(AppError.Network.ClientError(502, "Invalid inbox response"))
        // An old API may ignore the query. It must never open a different question.
        AppResult.success(page.items.firstOrNull { it.id == id }?.toConversation(InboxTab.Inbox))
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (t: Throwable) { AppResult.failure(t.toAppError()) }

    override suspend fun fetchInbox(
        tab: InboxTab,
        cursor: PageCursor,
    ): AppResult<InboxBucket, AppError> {
        // v3 inbound listings: `GET /v3/posts/sent` (questions the caller SENT), and
        // `GET /v3/posts/inbox` for received questions — with `?archived=1` selecting the ARCHIVE tab.
        val path = if (tab == InboxTab.Sent) ApiV3.PostsSent else ApiV3.PostsInbox
        val cacheKey =
            ResponseCache.cacheKey(
                method = "GET",
                path = path,
                query =
                    mapOf(
                        "archived" to if (tab == InboxTab.Archive) "1" else null,
                        "cursor" to (cursor as? PageCursor.IdRange)?.lastId,
                    ),
            )
        return try {
            val res =
                http.get {
                    url(path)
                    if (tab == InboxTab.Archive) parameter("archived", "1")
                    applyOpaqueCursor(cursor)
                }
            val raw = res.bodyAsText()
            res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
            val bucket = decodeInboxBucket(raw, tab)
            responseCache?.writeText(cacheKey, raw)
            AppResult.success(bucket)
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            if (responseCache != null && ResponseCache.isNetworkThrowable(t)) {
                val cached = responseCache.readText(cacheKey)
                if (cached != null) {
                    runCatching { decodeInboxBucket(cached, tab) }
                        .getOrNull()
                        ?.let { return AppResult.success(it) }
                }
            }
            AppResult.failure(t.toAppError())
        }
    }

    private fun decodeInboxBucket(
        raw: String,
        tab: InboxTab,
    ): InboxBucket {
        val page =
            json.decodeFromString<Envelope<InboxPageV3Dto>>(raw).data
                ?: return InboxBucket(tab = tab, conversations = persistentListOf(), hasMore = false)
        val items = page.items.map { it.toConversation(tab) }
        val nextCursor = page.nextCursor
        return InboxBucket(
            tab = tab,
            conversations = items.toPersistentList(),
            hasMore = page.hasMore ?: (nextCursor != null),
            nextCursor = nextCursor?.let { PageCursor.IdRange(lastId = it) },
        )
    }

    override suspend fun conversations(cursor: PageCursor): AppResult<PagedResult<DirectConversation>, AppError> = try {
        val res = http.get { url(ApiV3.Dms); applyOpaqueCursor(cursor) }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val page = json.decodeFromString<Envelope<ConversationsDto>>(raw).data
            ?: return AppResult.failure(AppError.Network.Serialization())
        val rows = page.items.mapNotNull { item ->
            val id = item.peer.id?.takeIf { (it.toLongOrNull() ?: 0) > 0 } ?: return@mapNotNull null
            val last = item.last.toMessage(id)
            val username = item.peer.username.orEmpty()
            val unreadFallback = if (!last.isFromMe && !item.last.isSeen && item.last.readAt == null) 1 else 0
            DirectConversation(
                userId = id,
                username = username,
                displayName = item.peer.displayName?.takeIf { it.isNotBlank() } ?: username,
                avatarUrl = item.peer.avatarUrl,
                lastMessage = last,
                unread = item.unread?.let { it > 0 } ?: (unreadFallback > 0),
                unreadCount = item.unread?.coerceAtLeast(0) ?: unreadFallback,
                peerIsVerified = item.peer.isVerified,
            )
        }
        val next = page.nextCursor?.let { PageCursor.IdRange(lastId = it) }
        AppResult.success(PagedResult(rows.toPersistentList(), next, page.hasMore && next != null))
    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
    catch (t: Throwable) { AppResult.failure(t.toAppError()) }

    override suspend fun sendPrivateMessage(peerId: String, text: String): AppResult<String, AppError> =
        sendPrivateMessage(peerId = peerId, text = text, media = null)

    override suspend fun sendPrivateMessage(
        peerId: String,
        text: String?,
        media: DmMediaAttachment?,
    ): AppResult<String, AppError> = try {
        val recipient = peerId.toLongOrNull()?.takeIf { it > 0 }
            ?: return AppResult.failure(AppError.Network.ClientError(422, "Invalid recipient"))
        val trimmedText = text?.trim()?.takeIf { it.isNotEmpty() }
        if (trimmedText != null && trimmedText.length > 5000) {
            return AppResult.failure(AppError.Network.ClientError(422, "Invalid message"))
        }
        val mediaType = media?.mediaType?.trim()?.takeIf { it.isNotEmpty() }
        val mediaUrl = media?.mediaUrl?.trim()?.takeIf { it.isNotEmpty() }
        val mediaElement =
            media?.mediaJson?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
                runCatching { json.parseToJsonElement(raw) }.getOrNull()
                    ?: return AppResult.failure(AppError.Network.ClientError(422, "Invalid media payload"))
            }
        if (trimmedText == null && mediaUrl == null && mediaElement == null) {
            return AppResult.failure(AppError.Network.ClientError(422, "Invalid message"))
        }
        val res = http.post {
            url(ApiV3.Dms)
            setBody(
                buildJsonObject {
                    put("recipient_id", recipient)
                    trimmedText?.let { put("body", it) }
                    mediaType?.let { put("media_type", it) }
                    mediaUrl?.let { put("media_url", it) }
                    mediaElement?.let { put("media", it) }
                },
            )
        }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val id = json.decodeFromString<Envelope<SentDmDto>>(raw).data?.id
            ?: return AppResult.failure(AppError.Network.Serialization())
        AppResult.success(id)
    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
    catch (t: Throwable) { AppResult.failure(t.toAppError()) }

    override suspend fun readConversation(peerId: String): EmptyResult<AppError> = try {
        if ((peerId.toLongOrNull() ?: 0) <= 0) return AppResult.failure(AppError.Network.ClientError(422, "Invalid recipient"))
        val res = http.post { url(ApiV3.dmRead(peerId)) }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        AppResult.success(Unit)
    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
    catch (t: Throwable) { AppResult.failure(t.toAppError()) }

    override suspend fun unreadCount(): AppResult<Int, AppError> = try {
        val res = http.get { url(ApiV3.DmsUnreadCount) }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val count = json.decodeFromString<Envelope<DmUnreadCountV3Dto>>(raw).data?.unread
            ?: return AppResult.failure(AppError.Network.Serialization())
        AppResult.success(count.coerceAtLeast(0))
    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
    catch (t: Throwable) { AppResult.failure(t.toAppError()) }

    /**
     * DM thread with one peer: `GET /v3/dms/:user_id?cursor=&limit=`. [id] is the OTHER user's id.
     * (The legacy stub returned empty; this is the v3 implementation.)
     */
    override suspend fun fetchConversation(
        id: String,
        cursor: PageCursor,
    ): AppResult<PagedResult<Message>, AppError> = try {
        if ((id.toLongOrNull() ?: 0) <= 0) return AppResult.failure(AppError.Network.ClientError(422, "Invalid recipient"))
        val res =
            http.get {
                url(ApiV3.dmThread(id))
                applyOpaqueCursor(cursor)
            }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val page =
            json.decodeFromString<Envelope<DmPageV3Dto>>(raw).data
                ?: return AppResult.failure(AppError.Network.Serialization())
        val messages = page.items.map { it.toMessage(peerId = id) }
        val nextCursor = page.nextCursor
        AppResult.success(
            PagedResult(
                items = messages.toPersistentList(),
                nextCursor = nextCursor?.let { PageCursor.IdRange(lastId = it) },
                hasMore = page.hasMore ?: (nextCursor != null),
            ),
        )
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    /**
     * Send an inbound (anon or named) message: `POST /v3/messages` body `{ recipient, body,
     * is_anonymous?, media_type?, media_url? }`. (This is the anon-question / "ask" path — DMs use
     * `POST /v3/dms`, but the domain contract routes [sendDirectMessage] to a recipient's inbox.)
     */
    override suspend fun sendDirectMessage(toUserId: String, content: PostContent, anonymous: Boolean): EmptyResult<AppError> =
        sendQuestion(toUserId, content, anonymous, null)

    override suspend fun sendQuestion(
        recipient: String,
        content: PostContent,
        anonymous: Boolean,
        attachment: UploadedMedia?,
    ): EmptyResult<AppError> = try {
        val res = http.post {
            url(ApiV3.Messages)
            setBody(buildJsonObject {
                put("recipient", recipient)
                put("is_anonymous", anonymous)
                // Anonymous sends have no user id to scope upload ownership — omit media_upload_id
                // and pass CDN media_url + media_type instead (matching iOS MessagesAPI.send).
                putContent(content, attachment, includeUploadId = !anonymous)
            })
        }
        res.failureOrNull()?.let { return AppResult.failure(it) }
        AppResult.success(Unit)
    } catch (t: Throwable) { AppResult.failure(t.toAppError()) }

    override suspend fun replyToPost(
        messageId: String,
        threadId: String?,
        content: PostContent,
        anonymous: Boolean,
    ): EmptyResult<AppError> =
        when (val result = if (threadId.isNullOrBlank()) answerQuestion(messageId, content, null)
            else createComment(threadId, messageId, content, anonymous, null)) {
            is AppResult.Success -> AppResult.success(Unit)
            is AppResult.Failure -> AppResult.failure(result.error)
        }

    override suspend fun answerQuestion(messageId: String, content: PostContent, attachment: UploadedMedia?): AppResult<Post, AppError> =
        answerQuestion(messageId = messageId, content = content, attachment = attachment, catalog = null)

    override suspend fun answerQuestion(
        messageId: String,
        content: PostContent,
        attachment: UploadedMedia?,
        catalog: CatalogItem?,
    ): AppResult<Post, AppError> = try {
        val res = http.post {
            url(ApiV3.MessagesReply)
            setBody(
                buildJsonObject {
                    put("message_id", messageId.toLongOrZero())
                    putContent(content, attachment, catalog = catalog)
                },
            )
        }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val saved = json.decodeFromString<Envelope<AnswerCreatedV3Dto>>(raw).data
            ?: return AppResult.failure(AppError.Network.Serialization())
        when (val hydrated = FeedRepositoryImpl(http).fetchPost(saved.replyId, saved.postId)) {
            is AppResult.Success -> hydrated
            is AppResult.Failure -> AppResult.success(content.toCreatedPost(saved.replyId, saved.postId).copy(replyToId = messageId))
        }
    } catch (t: Throwable) { AppResult.failure(t.toAppError()) }

    override suspend fun createComment(
        postId: String,
        parentMessageId: String?,
        content: PostContent,
        anonymous: Boolean,
        attachment: UploadedMedia?,
    ): AppResult<Post, AppError> = try {
        if (postId.toLongOrNull()?.takeIf { it > 0 } == null) {
            return AppResult.failure(AppError.Network.ClientError(422, "Invalid post ID"))
        }
        val parentId = parentMessageId?.toLongOrNull()?.takeIf { it > 0 }
        if (parentMessageId != null && parentId == null) {
            // Silently dropping a bad selected parent would publish an unrelated top-level reply.
            return AppResult.failure(AppError.Network.ClientError(422, "Invalid parent message ID"))
        }
        val res = http.post {
            url(ApiV3.postReplies(postId))
            setBody(buildJsonObject {
                putContent(content, attachment)
                put("is_anonymous", anonymous)
                parentId?.let { put("parent_message_id", it) }
            })
        }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val saved = json.decodeFromString<Envelope<MessageDtoV3>>(raw).data?.toPost()
            ?: return AppResult.failure(AppError.Network.Serialization())
        AppResult.success(saved.copy(isRoot = false))
    } catch (t: Throwable) { AppResult.failure(t.toAppError()) }

    /** Archive a message: `POST /v3/messages/archive` body `{ ids:[<numeric>] }`. */
    override suspend fun archive(conversationId: String): EmptyResult<AppError> = idsAction("${ApiV3.Messages}/archive", conversationId)

    /** Restore an archived message: `POST /v3/messages/unarchive` body `{ ids:[<numeric>] }`. */
    override suspend fun unarchive(conversationId: String): EmptyResult<AppError> = idsAction("${ApiV3.Messages}/unarchive", conversationId)

    /**
     * Per-conversation mute is superseded in `/v3` by user-level blocks (`BlockingRepository.block`
     * for real users and `QuestionActions.muteGuest` for anonymous `sender_vuse` targets).
     */
    override suspend fun mute(conversationId: String): EmptyResult<AppError> = AppResult.failure(
        AppError.Network.ClientError(
            501,
            "Use BlockingRepository.block(userId) or QuestionActions.muteGuest(vuse) instead.",
        ),
    )

    override suspend fun unmute(conversationId: String): EmptyResult<AppError> = AppResult.failure(
        AppError.Network.ClientError(
            501,
            "Use BlockingRepository.unblock(userId) or QuestionActions.muteGuest(vuse, false) instead.",
        ),
    )

    /** Delete a message the caller owns: `DELETE /v3/messages` body `{ ids:[<numeric>] }`. */
    override suspend fun deleteConversation(conversationId: String): EmptyResult<AppError> =
        idsAction(ApiV3.Messages, conversationId, io.ktor.http.HttpMethod.Delete)

    /**
     * Inbox rules are persisted in the settings `inbox` preferences blob: read from `GET /v3/settings`.
     * The v3 inbox-gating prefs (`allow_only_registered`/`allow_only_verified`/…) map onto the domain
     * [InboxRules]; v3 has no per-rule profanity/country in `inbox` (profanity lives under `safety`,
     * and there is no country filter), so those default to false/null.
     */
    override suspend fun fetchInboxRules(): AppResult<InboxRules, AppError> = try {
        val res = http.get { url(ApiV3.Settings) }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val prefs = json.decodeFromString<Envelope<SettingsInfoV3Dto>>(raw).data?.preferences
        val inbox = prefs?.inbox ?: InboxPrefsV3Dto()
        val safety = prefs?.safety ?: SafetyPrefsV3Dto()
        AppResult.success(
            InboxRules(
                onlyRegistered = inbox.allowOnlyRegistered,
                onlyVerified = inbox.allowOnlyVerified,
                filterProfanity = safety.profanityFilter,
                countryFilter = null,
            ),
        )
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    /**
     * Persist inbox rules into the `inbox` preferences blob: `POST /v3/settings/preferences`
     * `{ section:"inbox", value:{...} }`. `POST /settings/preferences` REPLACES the whole section, so
     * we read-modify-write: fetch the current `inbox` blob and override ONLY the two keys we own,
     * preserving every other inbox pref the user may have set (`stop_all`, `allow_only_following`,
     * `allow_only_from_country`, `stop_music/movie/drawing`, …) — including keys our DTO doesn't model
     * (merge is at the JSON level). The profanity flag lives under `safety` (a separate section), and
     * `countryFilter` has no v3 inbox field, so neither is written here.
     */
    override suspend fun updateInboxRules(rules: InboxRules): EmptyResult<AppError> = try {
        val current = currentPreferenceSection("inbox")
        val merged =
            buildJsonObject {
                current.forEach { (k, v) -> put(k, v) }
                put("allow_only_registered", rules.onlyRegistered)
                put("allow_only_verified", rules.onlyVerified)
            }
        val res =
            http.post {
                url(ApiV3.SettingsPreferences)
                setBody(
                    buildJsonObject {
                        put("section", "inbox")
                        put("value", merged)
                    },
                )
            }
        res.failureOrNull()?.let { return AppResult.failure(it) }
        AppResult.success(Unit)
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    /**
     * Read a single `preferences` section (`inbox`/`safety`/`notifications`/…) as a raw [JsonObject]
     * from `GET /v3/settings`, preserving every key (including ones our typed DTOs don't model) so a
     * subsequent whole-section `POST /settings/preferences` can merge rather than clobber. Returns an
     * empty object if the section is absent or the response can't be parsed.
     */
    private suspend fun currentPreferenceSection(section: String): JsonObject = try {
        val res = http.get { url(ApiV3.Settings) }
        val raw = res.bodyAsText()
        if (res.toAppErrorOrNull(raw) != null) {
            JsonObject(emptyMap())
        } else {
            json
                .parseToJsonElement(raw)
                .jsonObject["data"]
                ?.jsonObject
                ?.get("preferences")
                ?.jsonObject
                ?.get(section)
                ?.jsonObject
                ?: JsonObject(emptyMap())
        }
    } catch (t: Throwable) {
        if (t is kotlin.coroutines.cancellation.CancellationException) throw t
        JsonObject(emptyMap())
    }

    @Serializable private data class Affected(val affected: Int)

    private suspend fun idsAction(
        path: String,
        id: String,
        method: io.ktor.http.HttpMethod = io.ktor.http.HttpMethod.Post,
    ): EmptyResult<AppError> {
        if ((id.toLongOrNull() ?: 0L) <= 0L) return AppResult.failure(AppError.Network.ClientError(422, "Invalid message"))
        val result = http.v3<Affected>(path, method, buildJsonObject { putIdsArray(id) })
        return when (result) {
            is AppResult.Failure -> result
            is AppResult.Success -> if (result.value.affected > 0) AppResult.success(Unit)
                else AppResult.failure(AppError.Network.ClientError(404, "Message unavailable"))
        }
    }

    /** v3 cursor pagination: the opaque cursor string is stashed in [PageCursor.IdRange.lastId]. */
    private fun io.ktor.client.request.HttpRequestBuilder.applyOpaqueCursor(cursor: PageCursor) {
        when (cursor) {
            is PageCursor.IdRange -> cursor.lastId?.let { parameter("cursor", it) }
            is PageCursor.Offset -> Unit // v3 listings are cursor-only; ignore any stray offset cursor.
            PageCursor.FirstPage -> Unit
        }
    }
}

// ─── Messaging v3 DTOs + mappers ────────────────────────────────────────────────────────────────

/** `GET /v3/posts/inbox` / `/posts/sent` page (posts.schema.ts `Page` of `MessageDto`). */
@Serializable
internal data class InboxPageV3Dto(
    val items: List<InboxMessageV3Dto> = emptyList(),
    @SerialName("next_cursor") val nextCursor: String? = null,
    @SerialName("has_more") val hasMore: Boolean? = null,
)

/** One inbound message card (posts.service.ts `MessageDto`). All ids STRING; `created_at` ISO-8601. */
@Serializable
internal data class InboxMessageV3Dto(
    val id: String = "",
    @SerialName("post_id") val postId: String? = null,
    @SerialName("parent_message_id") val parentMessageId: String? = null,
    val body: String? = null,
    @SerialName("media_type") val mediaType: String? = null,
    @SerialName("media_url") val mediaUrl: String? = null,
    val media: JsonElement? = null,
    @SerialName("is_anonymous") val isAnonymous: Boolean = false,
    @SerialName("is_seen") val isSeen: Boolean = false,
    @SerialName("is_archived") val isArchived: Boolean = false,
    @SerialName("sender_vuse") val senderVuse: String? = null,
    @SerialName("sent_status") val sentStatus: SentStatus? = null,
    @SerialName("sender_muted") val senderMuted: Boolean = false,
    @SerialName("sender_hint") val senderHint: InboxSenderHintV3Dto? = null,
    val flagged: Boolean = false,
    @SerialName("flagged_reason") val flaggedReason: String? = null,
    val author: MessagingAuthorV3Dto? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
internal data class SentStatus(val answered: Boolean, val receipt: SentReceipt? = null)

@Serializable
internal data class SentReceipt(val state: String, val status: String? = null)

@Serializable
internal data class InboxSenderHintV3Dto(
    val state: String = "",
    val id: String? = null,
    val country: String? = null,
    val device: String? = null,
)

@Serializable
internal data class InboxSeenV3Dto(val affected: Int? = null)

@Serializable
internal data class MessagingAuthorV3Dto(
    val id: String? = null,
    val username: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("is_verified") val isVerified: Boolean = false,
)

@Serializable private data class SentDmDto(val id: String)

@Serializable private data class DmUnreadCountV3Dto(val unread: Int = 0)

@Serializable private data class ConversationDto(
    val peer: AuthorV3Dto,
    @SerialName("last_message") val last: DmMessageV3Dto,
    val unread: Int? = null,
)

@Serializable private data class ConversationsDto(
    val items: List<ConversationDto>,
    @SerialName("next_cursor") val nextCursor: String? = null,
    @SerialName("has_more") val hasMore: Boolean = false,
)

/** `GET /v3/dms/:user_id` page (dms.service.ts conversation items). */
@Serializable
internal data class DmPageV3Dto(
    val items: List<DmMessageV3Dto> = emptyList(),
    @SerialName("next_cursor") val nextCursor: String? = null,
    @SerialName("has_more") val hasMore: Boolean? = null,
)

@Serializable
internal data class DmMessageV3Dto(
    @SerialName("read_at") val readAt: String? = null,
    val id: String = "",
    @SerialName("sender_id") val senderId: String? = null,
    @SerialName("recipient_id") val recipientId: String? = null,
    val body: String? = null,
    @SerialName("media_type") val mediaType: String? = null,
    @SerialName("media_url") val mediaUrl: String? = null,
    val media: JsonElement? = null,
    @SerialName("is_seen") val isSeen: Boolean = false,
    @SerialName("created_at") val createdAt: String? = null,
)

@OptIn(kotlin.time.ExperimentalTime::class)
internal fun InboxMessageV3Dto.toConversation(tab: InboxTab): Conversation {
    val createdAt = createdAt.toInstantOrEpoch()
    // Anonymous identity stays private. Only the separate recipient-authorized sender_hint may
    // distinguish guest senders; sender_vuse is a moderation identifier, never display text.
    // Only the sent endpoint supplies sent_status and names the recipient as the author.
    val outbound = tab == InboxTab.Sent && sentStatus != null
    val visibleAuthor = author.takeUnless { isAnonymous && !outbound }
    val username = visibleAuthor?.username?.removePrefix("@").orEmpty()
    val displayName =
        visibleAuthor?.displayName?.takeIf { it.isNotBlank() }
            ?: username.takeIf { it.isNotBlank() }
            ?: if (isAnonymous) "ONVO Guest" else ""
    return Conversation(
        id = id,
        otherUserId = visibleAuthor?.id.orEmpty(),
        otherUsername = username,
        otherFullName = displayName,
        otherAvatarUrl = visibleAuthor?.avatarUrl,
        // Exact notification lookups include Archive; older APIs imply it through the selected tab.
        isArchived = isArchived || tab == InboxTab.Archive,
        isMuted = senderMuted && tab != InboxTab.Sent,
        unreadCount = if (isSeen || tab == InboxTab.Sent) 0 else 1,
        lastMessage =
            MessageSnippet(
                id = id,
                text = body,
                // The Sent tab lists questions the caller sent; everything else is inbound.
                isFromMe = tab == InboxTab.Sent,
                createdAt = createdAt,
                mediaUrl = mediaUrl,
                quote = null,
                // Reuse the feed media mapper (image/music/movie/draw) so inbox cards render like feed
                // cards. Plain text → null content (the card just shows [text]).
                content = buildPostContent(body, mediaType, media, mediaUrl).takeIf { it !is PostContent.Text },
            ),
        updatedAt = createdAt,
        isAnonymous = isAnonymous && !outbound,
        sentAnonymously = outbound && isAnonymous,
        sentPostId = postId.takeIf { outbound && sentStatus?.answered == true },
        canUnsend = outbound && sentStatus?.answered == false && postId == null,
        receipt = sentStatus?.receipt?.takeIf { outbound && it.state == "revealed" }?.status,
        moderationTarget = senderVuse?.takeIf { it.isNotBlank() && isAnonymous && tab != InboxTab.Sent },
        flagged = flagged,
        flaggedReason = flaggedReason,
        otherIsVerified = visibleAuthor?.isVerified == true,
        senderHint = senderHint?.takeIf { isAnonymous && tab != InboxTab.Sent }?.let { hint ->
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

@OptIn(kotlin.time.ExperimentalTime::class)
internal fun DmMessageV3Dto.toMessage(peerId: String): Message = Message(
    id = id,
    conversationId = peerId,
    senderId = senderId.orEmpty(),
    senderUsername = "",
    createdAt = createdAt.toInstantOrEpoch(),
    content = buildPostContent(body, mediaType, media, mediaUrl),
    isAnonymous = false,
    // "From me" = the message wasn't sent TO me (i.e. I'm not the recipient of this peer-thread row).
    isFromMe = recipientId == peerId,
    replyToMessageId = null,
)

// ─── Settings ─────────────────────────────────────────────────────────────────

/**
 * onvo-new-api (`/v3`) [SettingsRepository].
 *
 * Wire ↔ domain (see `onvo-new-api/src/modules/settings`):
 *  - get:    `GET /v3/settings` → `{ user, preferences:{theme,safety,inbox,notifications,…}, links }`.
 *    The legacy split DTOs (safety/inbox/notifications) map onto the v3 `preferences` sub-objects.
 *  - per-key [update]: there is NO per-key endpoint. ADAPTATION: read the current section, set the
 *    one key, and write the WHOLE section back via `POST /v3/settings/preferences` (whole-section blob
 *    replace) — see [update].
 *  - password: `POST /v3/settings/password` `{ current_password, new_password }` (RAW passwords — the
 *    v3 API hashes server-side with argon2id; [passwordHasher] is NO LONGER used, retained only to
 *    keep the DI binding stable).
 *  - delete:  `POST /v3/settings/account/delete` `{ action:"deactivate"|"delete" }`. NOTE the legacy
 *    wire string `"deactive"` is INVALID on v3 — we send `"deactivate"` (see [deleteAccount]).
 */
class SettingsRepositoryImpl(
    private val http: HttpClient,
    @Suppress("unused") private val passwordHasher: me.onvo.domain.auth.PasswordHasher,
) : SettingsRepository {
    private val json = lenientJson

    override suspend fun fetch(): AppResult<UserSettings, AppError> = try {
        val prefs = fetchPreferences() ?: return AppResult.success(EMPTY_USER_SETTINGS)
        val inbox = prefs.inbox ?: InboxPrefsV3Dto()
        val safety = prefs.safety ?: SafetyPrefsV3Dto()
        val notifs = prefs.notifications ?: NotificationPrefsV3Dto()
        AppResult.success(
            UserSettings(
                onlyRegisteredCanMessage = inbox.allowOnlyRegistered,
                onlyVerifiedCanMessage = inbox.allowOnlyVerified,
                filterProfanity = safety.profanityFilter,
                countryFilter = null,
                hideStoryViews = safety.hideStoriesView,
                notifyOnNewQuestion = notifs.notifyNewQuestion,
                notifyOnFollower = notifs.notifyNewFollower,
                notifyOnReply = notifs.notifyNewReply,
                notifyOnRecommendation = notifs.notifyRecommendation,
                notifyOnStoryLike = notifs.notifyStoryLike,
                notifyOnStoryView = notifs.notifyStoryViews,
            ),
        )
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    /** The API merges safety and inbox changes into the stored section under a row lock. */
    override suspend fun update(
        section: String,
        key: String,
        value: Boolean,
    ): EmptyResult<AppError> = try {
        // The valid v3 sections are theme|safety|inbox|notifications|privacy_status|language. The
        // domain passes safety|inbox|notifications. The Safety SCREEN logically owns the inbox-gating
        // toggles, but the backend stores AND ENFORCES them in the `inbox` section (and fetchSafety
        // reads them from `inbox`), so we route those keys to `inbox` regardless of the section the UI
        // names — otherwise the toggle reverts on reload and the message-gate is never applied.
        val effectiveSection = if (key in INBOX_GATING_KEYS) "inbox" else section
        val merged = if (effectiveSection == "notifications") {
            (fetchPreferences()?.notifications ?: NotificationPrefsV3Dto()).toMap() + (key to value)
        } else {
            mapOf(key to value)
        }
        val res =
            http.post {
                url(ApiV3.SettingsPreferences)
                setBody(
                    buildJsonObject {
                        if (key == "privacy_status") {
                            put("section", key)
                            put("value", if (value) "private" else "public")
                        } else {
                            put("section", effectiveSection)
                            put("value", buildJsonObject { merged.forEach { (k, v) -> put(k, v) } })
                        }
                    },
                )
            }
        res.failureOrNull()?.let { return AppResult.failure(it) }
        AppResult.success(Unit)
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    private companion object {
        /** Inbox-gating toggles the backend stores+enforces under the `inbox` section (the Safety
         *  screen surfaces them, but they are NOT `safety` keys). */
        val INBOX_GATING_KEYS = setOf("allow_only_registered", "allow_only_verified", "allow_only_from_country")
    }

    /**
     * `POST /v3/settings/password` `{ current_password, new_password }`. Both are RAW — the v3 API
     * hashes server-side (argon2id). A wrong current password surfaces as a 401 (`unauthorized` →
     * [AppError.Auth.SessionExpired]); we leave it as the mapped error so the UI can show "incorrect".
     */
    override suspend fun changePassword(
        current: String,
        new: String,
    ): EmptyResult<AppError> = try {
        val res =
            http.post {
                url(ApiV3.SettingsPassword)
                setBody(
                    buildJsonObject {
                        put("current_password", current)
                        put("new_password", new)
                    },
                )
            }
        res.failureOrNull()?.let { return AppResult.failure(it) }
        AppResult.success(Unit)
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    /**
     * `POST /v3/settings/account/delete` `{ action }`. The v3 enum is `"deactivate"|"delete"`; the
     * domain [AccountDeletionType.wire] still carries the LEGACY `"deactive"` string (invalid on v3),
     * so we re-map it here rather than send the bad value (documented adaptation).
     */
    override suspend fun deleteAccount(type: AccountDeletionType): EmptyResult<AppError> = try {
        val action = if (type == AccountDeletionType.Delete) "delete" else "deactivate"
        val res =
            http.post {
                url(ApiV3.SettingsAccountDelete)
                setBody(buildJsonObject { put("action", action) })
            }
        res.failureOrNull()?.let { return AppResult.failure(it) }
        AppResult.success(Unit)
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    override suspend fun fetchSafety(): AppResult<SafetySettings, AppError> = try {
        val prefs = fetchPreferences()
        val safety = prefs?.safety ?: SafetyPrefsV3Dto()
        val inbox = prefs?.inbox ?: InboxPrefsV3Dto()
        AppResult.success(
            SafetySettings(
                allowOnlyRegistered = inbox.allowOnlyRegistered,
                profanityFilter = safety.profanityFilter,
                allowOnlyVerified = inbox.allowOnlyVerified,
                allowOnlyFromCountry = inbox.allowOnlyFromCountry,
                hideStoriesView = safety.hideStoriesView,
                hideLikes = safety.hideLikes,
                allowAnonStories = safety.allowAnonStories,
                privateAccount = prefs?.privacyStatus == "private",
            ),
        )
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    override suspend fun fetchInboxPrefs(): AppResult<InboxPrefs, AppError> = try {
        val inbox = fetchPreferences()?.inbox ?: InboxPrefsV3Dto()
        AppResult.success(
            InboxPrefs(
                allowOnlyFollowing = inbox.allowOnlyFollowing,
                stopDrawing = inbox.stopDrawing,
                stopMusic = inbox.stopMusic,
                stopMovie = inbox.stopMovie,
                stopAll = inbox.stopAll,
            ),
        )
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    override suspend fun fetchNotificationPrefs(): AppResult<NotificationPrefs, AppError> = try {
        val notifs = fetchPreferences()?.notifications ?: NotificationPrefsV3Dto()
        AppResult.success(
            NotificationPrefs(
                notifyNewQuestion = notifs.notifyNewQuestion,
                notifyNewFollower = notifs.notifyNewFollower,
                notifyNewReply = notifs.notifyNewReply,
                notifyRecommendation = notifs.notifyRecommendation,
                notifyStoryLike = notifs.notifyStoryLike,
                notifyStoryViews = notifs.notifyStoryViews,
                notifyNewLike = notifs.notifyNewLike,
            ),
        )
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    override suspend fun fetchSettingsInfo(): AppResult<SettingsInfo, AppError> = try {
        val res = http.get { url(ApiV3.Settings) }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val dto =
            json.decodeFromString<Envelope<SettingsInfoV3Dto>>(raw).data
                ?: return AppResult.failure(AppError.Network.Serialization())
        val prefs = dto.preferences
        val safetyDto = prefs?.safety ?: SafetyPrefsV3Dto()
        val inboxDto = prefs?.inbox ?: InboxPrefsV3Dto()
        val notifDto = prefs?.notifications ?: NotificationPrefsV3Dto()
        val u = dto.user
        AppResult.success(
            SettingsInfo(
                user =
                    SettingsAccountInfo(
                        id = u?.id.orEmpty(),
                        username = u?.username?.removePrefix("@"),
                        email = u?.email,
                        phone = u?.phone,
                        displayName = u?.displayName,
                        givenName = u?.givenName,
                        gender = u?.gender,
                        avatarUrl = u?.avatarUrl,
                        bio = u?.bio,
                        country = u?.country,
                    ),
                plusActive = u?.plusActive == true,
                privacyStatus = prefs?.privacyStatus,
                safety =
                    SafetySettings(
                        allowOnlyRegistered = inboxDto.allowOnlyRegistered,
                        profanityFilter = safetyDto.profanityFilter,
                        allowOnlyVerified = inboxDto.allowOnlyVerified,
                        allowOnlyFromCountry = inboxDto.allowOnlyFromCountry,
                        hideStoriesView = safetyDto.hideStoriesView,
                        hideLikes = safetyDto.hideLikes,
                        allowAnonStories = safetyDto.allowAnonStories,
                        privateAccount = prefs?.privacyStatus == "private",
                    ),
                inbox =
                    InboxPrefs(
                        allowOnlyFollowing = inboxDto.allowOnlyFollowing,
                        stopDrawing = inboxDto.stopDrawing,
                        stopMusic = inboxDto.stopMusic,
                        stopMovie = inboxDto.stopMovie,
                        stopAll = inboxDto.stopAll,
                    ),
                notifications =
                    NotificationPrefs(
                        notifyNewQuestion = notifDto.notifyNewQuestion,
                        notifyNewFollower = notifDto.notifyNewFollower,
                        notifyNewReply = notifDto.notifyNewReply,
                        notifyRecommendation = notifDto.notifyRecommendation,
                        notifyStoryLike = notifDto.notifyStoryLike,
                        notifyStoryViews = notifDto.notifyStoryViews,
                        notifyNewLike = notifDto.notifyNewLike,
                    ),
                links =
                    dto.links.map { link ->
                        ProfileLinkItem(
                            id = link.id,
                            type = link.type,
                            url = link.url,
                            title = link.title,
                        )
                    },
                og = prefs?.og?.let { LinkCard(accent = it.accent.orEmpty(), tagline = it.tagline.orEmpty()) },
            ),
        )
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    override suspend fun setTheme(theme: String): EmptyResult<AppError> =
        postPreferenceScalar("theme", theme)

    override suspend fun setLanguage(language: String): EmptyResult<AppError> =
        postPreferenceScalar("language", language)

    override suspend fun setSafety(safety: SafetySettings): EmptyResult<AppError> = try {
        val safetyRes =
            postPreferenceMap(
                "safety",
                mapOf(
                    "profanity_filter" to safety.profanityFilter,
                    "hide_stories_view" to safety.hideStoriesView,
                    "hide_likes" to safety.hideLikes,
                    "allow_anon_stories" to safety.allowAnonStories,
                ),
            )
        if (safetyRes is AppResult.Failure) return safetyRes
        val inboxRes =
            postPreferenceMap(
                "inbox",
                mapOf(
                    "allow_only_registered" to safety.allowOnlyRegistered,
                    "allow_only_verified" to safety.allowOnlyVerified,
                    "allow_only_from_country" to safety.allowOnlyFromCountry,
                ),
            )
        if (inboxRes is AppResult.Failure) return inboxRes
        postPreferenceScalar("privacy_status", if (safety.privateAccount) "private" else "public")
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    override suspend fun setInbox(inbox: InboxPrefs): EmptyResult<AppError> =
        postPreferenceMap(
            "inbox",
            mapOf(
                "allow_only_following" to inbox.allowOnlyFollowing,
                "stop_drawing" to inbox.stopDrawing,
                "stop_music" to inbox.stopMusic,
                "stop_movie" to inbox.stopMovie,
                "stop_all" to inbox.stopAll,
            ),
        )

    override suspend fun setNotifications(notifications: NotificationPrefs): EmptyResult<AppError> =
        postPreferenceMap(
            "notifications",
            mapOf(
                "notify_new_question" to notifications.notifyNewQuestion,
                "notify_new_follower" to notifications.notifyNewFollower,
                "notify_new_reply" to notifications.notifyNewReply,
                "notify_recommendation" to notifications.notifyRecommendation,
                "notify_story_like" to notifications.notifyStoryLike,
                "notify_story_views" to notifications.notifyStoryViews,
                "notify_new_like" to notifications.notifyNewLike,
            ),
        )

    private suspend fun postPreferenceScalar(section: String, value: String): EmptyResult<AppError> = try {
        val res =
            http.post {
                url(ApiV3.SettingsPreferences)
                setBody(
                    buildJsonObject {
                        put("section", section)
                        put("value", value)
                    },
                )
            }
        res.failureOrNull()?.let { return AppResult.failure(it) }
        AppResult.success(Unit)
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    private suspend fun postPreferenceMap(section: String, values: Map<String, Boolean>): EmptyResult<AppError> = try {
        val res =
            http.post {
                url(ApiV3.SettingsPreferences)
                setBody(
                    buildJsonObject {
                        put("section", section)
                        put("value", buildJsonObject { values.forEach { (k, v) -> put(k, v) } })
                    },
                )
            }
        res.failureOrNull()?.let { return AppResult.failure(it) }
        AppResult.success(Unit)
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    /** Only an absent preferences object should load the defaults. */
    private suspend fun fetchPreferences(): SettingsPreferencesV3Dto? {
        val res = http.get { url(ApiV3.Settings) }
        val raw = res.bodyAsText()
        check(res.toAppErrorOrNull(raw) == null) { "Could not load preferences" }
        return checkNotNull(json.decodeFromString<Envelope<SettingsInfoV3Dto>>(raw).data).preferences
    }
}

// ─── Settings v3 DTOs ───────────────────────────────────────────────────────────────────────────
//
// `GET /v3/settings` → `{ data: { user, preferences, links } }`. The `preferences` object nests the
// section blobs (settings.service.ts `getInfo`): theme/safety/inbox/notifications/privacy_status/lang.

@Serializable
internal data class SettingsInfoV3Dto(
    val user: SettingsUserV3Dto? = null,
    val preferences: SettingsPreferencesV3Dto? = null,
    val links: List<SettingsLinkV3Dto> = emptyList(),
)

@Serializable
internal data class SettingsUserV3Dto(
    val id: String = "",
    val username: String? = null,
    val email: String? = null,
    val phone: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("given_name") val givenName: String? = null,
    val gender: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val bio: String? = null,
    val country: String? = null,
    @SerialName("plus_active") val plusActive: Boolean = false,
)

@Serializable
internal data class SettingsLinkV3Dto(
    val id: String = "",
    val type: String = "",
    val url: String = "",
    val title: String? = null,
)

@Serializable
internal data class SettingsOgV3Dto(
    val accent: String? = null,
    val tagline: String? = null,
)

@Serializable
internal data class SettingsPreferencesV3Dto(
    @SerialName("privacy_status") val privacyStatus: String? = null,
    val safety: SafetyPrefsV3Dto? = null,
    val inbox: InboxPrefsV3Dto? = null,
    val notifications: NotificationPrefsV3Dto? = null,
    val og: SettingsOgV3Dto? = null,
    val language: String? = null,
)

/** `preferences.safety` blob (safety.service.ts `SafetyPrefs` + RN-canonical safety toggles). */
@Serializable
internal data class SafetyPrefsV3Dto(
    @SerialName("profanity_filter") val profanityFilter: Boolean = true,
    @SerialName("hide_stories_view") val hideStoriesView: Boolean = false,
    @SerialName("hide_likes") val hideLikes: Boolean = false,
    @SerialName("allow_anon_stories") val allowAnonStories: Boolean = true,
) {
    fun toMap(): Map<String, Boolean> = mapOf(
        "profanity_filter" to profanityFilter,
        "hide_stories_view" to hideStoriesView,
        "hide_likes" to hideLikes,
        "allow_anon_stories" to allowAnonStories,
    )
}

/** `preferences.inbox` blob (safety.service.ts `InboxPrefs`). */
@Serializable
internal data class InboxPrefsV3Dto(
    @SerialName("stop_all") val stopAll: Boolean = false,
    @SerialName("allow_only_following") val allowOnlyFollowing: Boolean = false,
    @SerialName("allow_only_registered") val allowOnlyRegistered: Boolean = false,
    @SerialName("allow_only_verified") val allowOnlyVerified: Boolean = false,
    @SerialName("allow_only_from_country") val allowOnlyFromCountry: Boolean = false,
    @SerialName("stop_music") val stopMusic: Boolean = false,
    @SerialName("stop_movie") val stopMovie: Boolean = false,
    @SerialName("stop_drawing") val stopDrawing: Boolean = false,
) {
    fun toMap(): Map<String, Boolean> = mapOf(
        "stop_all" to stopAll,
        "allow_only_following" to allowOnlyFollowing,
        "allow_only_registered" to allowOnlyRegistered,
        "allow_only_verified" to allowOnlyVerified,
        "allow_only_from_country" to allowOnlyFromCountry,
        "stop_music" to stopMusic,
        "stop_movie" to stopMovie,
        "stop_drawing" to stopDrawing,
    )
}

/**
 * `preferences.notifications` blob. v3 stores this as a free JSON object; we model the RN-canonical
 * six toggles (default ON), tolerant of missing keys.
 */
@Serializable
internal data class NotificationPrefsV3Dto(
    @SerialName("notify_new_question") val notifyNewQuestion: Boolean = true,
    @SerialName("notify_new_follower") val notifyNewFollower: Boolean = true,
    @SerialName("notify_new_reply") val notifyNewReply: Boolean = true,
    @SerialName("notify_recommendation") val notifyRecommendation: Boolean = true,
    @SerialName("notify_story_like") val notifyStoryLike: Boolean = true,
    @SerialName("notify_story_views") val notifyStoryViews: Boolean = true,
    @SerialName("notify_new_like") val notifyNewLike: Boolean = true,
) {
    fun toMap(): Map<String, Boolean> = mapOf(
        "notify_new_question" to notifyNewQuestion,
        "notify_new_follower" to notifyNewFollower,
        "notify_new_reply" to notifyNewReply,
        "notify_recommendation" to notifyRecommendation,
        "notify_story_like" to notifyStoryLike,
        "notify_story_views" to notifyStoryViews,
        "notify_new_like" to notifyNewLike,
    )
}

private val EMPTY_USER_SETTINGS =
    UserSettings(
        onlyRegisteredCanMessage = false,
        onlyVerifiedCanMessage = false,
        filterProfanity = false,
        countryFilter = null,
        hideStoryViews = false,
        notifyOnNewQuestion = true,
        notifyOnFollower = true,
        notifyOnReply = true,
        notifyOnRecommendation = true,
        notifyOnStoryLike = true,
        notifyOnStoryView = true,
    )

// ─── Reporting + Blocking ─────────────────────────────────────────────────────

/** `/v3` [ReportingRepository]: `POST /v3/reports { target_type, target_id, reason?, note? }`. */
class ReportingRepositoryImpl(
    private val http: HttpClient,
) : ReportingRepository {
    override suspend fun report(
        target: ReportTarget,
        targetId: String,
        reason: String,
    ): EmptyResult<AppError> = report(target = target, targetId = targetId, reason = reason, note = null)

    override suspend fun report(
        target: ReportTarget,
        targetId: String,
        reason: String,
        note: String?,
    ): EmptyResult<AppError> = try {
        val res =
            http.post {
                url(ApiV3.Reports)
                setBody(
                    buildJsonObject {
                        // target_type must match the kind of target_id (message|user|story|post).
                        put("target_type", target.wire)
                        put("target_id", targetId.toLongOrZero())
                        if (reason.isNotBlank()) put("reason", reason.take(50))
                        note?.trim()?.takeIf { it.isNotEmpty() }?.let { put("note", it.take(1000)) }
                    },
                )
            }
        res.failureOrNull()?.let { return AppResult.failure(it) }
        AppResult.success(Unit)
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }
}

/**
 * onvo-new-api (`/v3`) [BlockingRepository] — a "block" is a USER-LEVEL MUTE on v3.
 *
 * Wire ↔ domain (see `onvo-new-api/src/modules/{settings,user_actions}`):
 *  - list:   `GET /v3/settings/blocked` → mute rows `{ id, target_user_id, target_username, … }`.
 *  - block:  `POST /v3/mutes { target_user_id, action:"mute" }` → `{ data:{ muted } }`.
 *  - unblock:`POST /v3/mutes { target_user_id, action:"unmute" }`. The alternative
 *    `DELETE /v3/settings/blocked/:id` keys by the MUTE ROW id, not the user id; since the domain
 *    [unblock] is keyed by USER id, the `mutes` unmute action is the correct fit (no row-id lookup
 *    needed). Documented adaptation.
 */
class BlockingRepositoryImpl(
    private val http: HttpClient,
) : BlockingRepository {
    private val json = lenientJson

    override suspend fun fetchBlocked(): AppResult<ImmutableList<User>, AppError> = try {
        val res = http.get { url(ApiV3.SettingsBlocked) }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val users =
            json
                .decodeFromString<Envelope<List<BlockedRowV3Dto>>>(raw)
                .data
                .orEmpty()
                // Only real-user mutes map to a profile; anonymous-sender (`target_vuse`) mutes have no
                // user, so they're dropped from the blocked-USERS list.
                .filter { !it.targetUserId.isNullOrBlank() }
                .map { it.toUser() }
        AppResult.success(users.toPersistentList())
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    override suspend fun fetchBlockedRows(): AppResult<List<BlockedRow>, AppError> = try {
        val res = http.get { url(ApiV3.SettingsBlocked) }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val rows =
            json
                .decodeFromString<Envelope<List<BlockedRowV3Dto>>>(raw)
                .data
                .orEmpty()
                .map { row ->
                    val isGuest = row.targetUserId.isNullOrBlank()
                    val handle = row.targetUsername?.removePrefix("@")?.takeIf { it.isNotBlank() }
                    val label =
                        when {
                            !row.targetDisplayName.isNullOrBlank() -> row.targetDisplayName
                            handle != null -> handle
                            !row.targetVuse.isNullOrBlank() -> "Guest"
                            else -> row.id
                        }
                    BlockedRow(
                        id = row.id,
                        targetUserId = row.targetUserId?.takeIf { it.isNotBlank() },
                        isGuest = isGuest,
                        targetLabel = label,
                        targetHandle = handle,
                        targetAvatarUrl = row.targetAvatarUrl?.takeIf { it.isNotBlank() },
                    )
                }
        AppResult.success(rows)
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    override suspend fun unblockRow(rowId: String): EmptyResult<AppError> = try {
        val res = http.delete { url(ApiV3.settingsBlockedById(rowId)) }
        res.failureOrNull()?.let { return AppResult.failure(it) }
        AppResult.success(Unit)
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    override suspend fun block(userId: String): EmptyResult<AppError> = muteAction(userId, action = "mute")

    override suspend fun unblock(userId: String): EmptyResult<AppError> = muteAction(userId, action = "unmute")

    private suspend fun muteAction(
        userId: String,
        action: String,
    ): EmptyResult<AppError> = try {
        val res =
            http.post {
                url(ApiV3.Mutes)
                setBody(
                    buildJsonObject {
                        put("target_user_id", userId.toLongOrZero())
                        put("action", action)
                    },
                )
            }
        res.failureOrNull()?.let { return AppResult.failure(it) }
        AppResult.success(Unit)
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }
}

/** `GET /v3/settings/blocked` array element (settings.service.ts `listBlocked`). */
@Serializable
internal data class BlockedRowV3Dto(
    val id: String = "",
    @SerialName("target_user_id") val targetUserId: String? = null,
    @SerialName("target_vuse") val targetVuse: String? = null,
    @SerialName("target_username") val targetUsername: String? = null,
    @SerialName("target_display_name") val targetDisplayName: String? = null,
    @SerialName("target_avatar_url") val targetAvatarUrl: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

/** A blocked-list row → a thin domain [User] (mute rows carry only id/name/avatar of the target). */
internal fun BlockedRowV3Dto.toUser(): User = User(
    id = targetUserId.orEmpty(),
    username = targetUsername?.removePrefix("@").orEmpty(),
    fullName = targetDisplayName.orEmpty(),
    firstName = "",
    bio = "",
    avatarUrl = targetAvatarUrl,
    coverUrl = null,
    isVerified = false,
    hasPlus = false,
    postsCount = 0,
    followersCount = "0",
    followingCount = "0",
    socialLinks = persistentListOf(),
    isBlocked = true,
    isMuted = true,
    isFollowing = false,
    isFollowedBy = false,
)

// ─── Shared helpers ─────────────────────────────────────────────────────────────────────────────

/** The caption/body text carried by any [PostContent] variant (empty when none). */
private fun PostContent.asText(): String = when (this) {
    is PostContent.Text -> text
    is PostContent.Media -> text.orEmpty()
    is PostContent.Music -> text.orEmpty()
    is PostContent.Drawing -> text.orEmpty()
    is PostContent.Code -> text.orEmpty()
    is PostContent.Repost -> text.orEmpty()
    is PostContent.Movie -> text.orEmpty()
}

/** Parse a string id to Long for v3 numeric `id`/`message_id`/`ids` bodies; 0 when blank/non-numeric. */
private fun String.toLongOrZero(): Long = trim().toLongOrNull() ?: 0L

/** Put `{ ids: [<numeric>] }` for the v3 message-batch endpoints (archive/unarchive/delete). */
private fun kotlinx.serialization.json.JsonObjectBuilder.putIdsArray(id: String) {
    put(
        "ids",
        kotlinx.serialization.json.buildJsonArray {
            add(kotlinx.serialization.json.JsonPrimitive(id.toLongOrZero()))
        },
    )
}

/** Parse an ISO-8601 instant; epoch-0 placeholder on null/unparseable (so the wire shape can't crash). */
@OptIn(kotlin.time.ExperimentalTime::class)
private fun String?.toInstantOrEpoch(): Instant =
    this?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: Instant.fromEpochMilliseconds(0)

@Serializable private data class AnswerCreatedV3Dto(@SerialName("post_id") val postId: String, @SerialName("reply_id") val replyId: String)
