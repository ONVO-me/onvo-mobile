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
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.data.config.ApiV3
import me.onvo.data.http.Envelope
import me.onvo.data.http.toAppError
import me.onvo.data.http.toAppErrorOrNull
import me.onvo.domain.common.PageCursor
import me.onvo.domain.common.PagedResult
import me.onvo.domain.feature.feed.Post
import me.onvo.domain.feature.media.UploadedMedia
import me.onvo.domain.feature.feed.PostContent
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
import me.onvo.domain.repository.BlockingRepository
import me.onvo.domain.repository.CountryChannel
import me.onvo.domain.repository.CountryRule
import me.onvo.domain.repository.InboxPrefs
import me.onvo.domain.repository.MessagingRepository
import me.onvo.domain.repository.DirectConversation
import me.onvo.domain.repository.DirectMessagesRepository
import me.onvo.domain.repository.NotificationPrefs
import me.onvo.domain.repository.ReportTarget
import me.onvo.domain.repository.ReportingRepository
import me.onvo.domain.repository.SafetySettings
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
 * onvo-new-api (`/v3`) [StoriesRepository].
 *
 * Wire ↔ domain (see `onvo-new-api/src/modules/stories`):
 *  - tray:   `GET /v3/stories` → a FLAT array of ALL active stories (no pagination/cursor). The legacy
 *    `{ self, content[] }` grouping is now a CLIENT concern: we group by `user_id` into [StoryGroup]
 *    rings and split the caller's OWN story (resolved from `GET /v3/auth/status`) into `ownStories`.
 *    The interface paginates, so we always return a single full page with `hasMore=false`.
 *  - create: `POST /v3/stories` body `{ image_url?, image_id?, caption? }` → `{ data:{ id } }`. The
 *    API takes a hosted URL/id, NOT bytes (BACKEND GAP: no media-upload endpoint). [createStory]
 *    receives a LOCAL path, so it returns a clean 501 (see KDoc there).
 *  - view:   `POST /v3/stories/views` body `{ id }` (numeric).
 *  - delete: `DELETE /v3/stories` body `{ id }` (numeric).
 *  - like:   `POST` / `DELETE /v3/stories/:id/likes`.
 *  - viewers:`GET /v3/stories/viewers?story_id=` (author-only; `[]` for non-authors). No total/cursor,
 *    so [StoryViewersPage.totalCount] = the page size and there is no further page.
 *
 * [baseUrlProvider]/[fileReader] are retained only to keep the DI binding stable (the v3 create path
 * can't use local bytes — there is no upload endpoint).
 */
class StoriesRepositoryImpl(
    private val http: HttpClient,
    @Suppress("unused") private val baseUrlProvider: me.onvo.data.config.BaseUrlProvider,
    @Suppress("unused") private val fileReader: me.onvo.platform.storage.LocalFileReader,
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
        // The viewer's own user id (to split `ownStories`); null if status can't be read (we then put
        // every story under `followedStories`, which still renders — it just won't show a self ring).
        val viewerId = currentUserIdOrNull()
        val res = http.get { url(ApiV3.Stories) }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val stories =
            json
                .decodeFromString<Envelope<List<StoryV3Dto>>>(raw)
                .data
                .orEmpty()
                .map { it.toDomain() }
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
        // `/v3/stories` returns ALL active stories in one flat array — no cursor — so this is the only
        // page. Return it whole with hasMore=false regardless of the requested [cursor].
        AppResult.success(
            StoryFeed(
                ownStories = own.toPersistentList(),
                followedStories = followed.toPersistentList(),
                hasMore = false,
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
     * TODO(backend gap): no media upload endpoint in onvo-new-api. `POST /v3/stories` takes an already
     * hosted `image_url`/`image_id` (CDN out-of-band — `MAX_BODY_BYTES` caps API JSON at 256 KiB), NOT
     * raw bytes. The domain contract hands us a LOCAL file path, which we cannot upload anywhere, so
     * we return a clean 501-style failure rather than reading bytes that have no destination.
     *
     * (If the caller ever passes an already-hosted `http(s)` URL here instead of a local path, we
     * forward it as `image_url` and build a minimal [Story] from the returned id + inputs — no counts
     * are fabricated.)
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
    // v3 viewers don't carry a per-viewer like flag; the heart is sourced elsewhere (likers list).
    isLiked = false,
    // The viewers list never includes ghost (hide_stories_view) viewers — every listed viewer is real.
    isAnonymous = false,
    time = viewedAt,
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
    ): AppResult<InboxBucket, AppError> = try {
        // v3 inbound listings: `GET /v3/posts/sent` (questions the caller SENT), and
        // `GET /v3/posts/inbox` for received questions — with `?archived=1` selecting the ARCHIVE tab
        // (the controller reads the `archived` query param; without it the live, unarchived inbox is
        // returned). So Inbox and Archive share the path and differ only by that flag.
        val path = if (tab == InboxTab.Sent) ApiV3.PostsSent else ApiV3.PostsInbox
        val res =
            http.get {
                url(path)
                if (tab == InboxTab.Archive) parameter("archived", "1")
                applyOpaqueCursor(cursor)
            }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val page =
            json.decodeFromString<Envelope<InboxPageV3Dto>>(raw).data
                ?: return AppResult.success(InboxBucket(tab = tab, conversations = persistentListOf(), hasMore = false))
        val items = page.items.map { it.toConversation(tab) }
        val nextCursor = page.nextCursor
        AppResult.success(
            InboxBucket(
                tab = tab,
                conversations = items.toPersistentList(),
                hasMore = page.hasMore ?: (nextCursor != null),
                nextCursor = nextCursor?.let { PageCursor.IdRange(lastId = it) },
            ),
        )
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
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
            DirectConversation(id, username, item.peer.displayName?.takeIf { it.isNotBlank() } ?: username,
                item.peer.avatarUrl, last, item.unread?.let { it > 0 } ?: (!last.isFromMe && !item.last.isSeen && item.last.readAt == null),
                item.unread?.coerceAtLeast(0) ?: if (!last.isFromMe && !item.last.isSeen && item.last.readAt == null) 1 else 0)
        }
        val next = page.nextCursor?.let { PageCursor.IdRange(lastId = it) }
        AppResult.success(PagedResult(rows.toPersistentList(), next, page.hasMore && next != null))
    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
    catch (t: Throwable) { AppResult.failure(t.toAppError()) }

    override suspend fun sendPrivateMessage(peerId: String, text: String): AppResult<String, AppError> = try {
        val recipient = peerId.toLongOrNull()?.takeIf { it > 0 }
            ?: return AppResult.failure(AppError.Network.ClientError(422, "Invalid recipient"))
        if (text.isBlank() || text.length > 5000) return AppResult.failure(AppError.Network.ClientError(422, "Invalid message"))
        val res = http.post {
            url(ApiV3.Dms)
            setBody(buildJsonObject { put("recipient_id", recipient); put("body", text) })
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

    override suspend fun sendQuestion(recipient: String, content: PostContent, anonymous: Boolean, attachment: UploadedMedia?): EmptyResult<AppError> = try {
        val res = http.post {
            url(ApiV3.Messages)
            setBody(buildJsonObject {
                put("recipient", recipient)
                put("is_anonymous", anonymous)
                putContent(content, attachment)
            })
        }
        res.failureOrNull()?.let { return AppResult.failure(it) }
        AppResult.success(Unit)
    } catch (t: Throwable) { AppResult.failure(t.toAppError()) }

    override suspend fun replyToPost(messageId: String, threadId: String?, content: PostContent, anonymous: Boolean): EmptyResult<AppError> =
        when (val result = if (threadId.isNullOrBlank()) answerQuestion(messageId, content, null)
            else createComment(threadId, messageId, content, anonymous, null)) {
            is AppResult.Success -> AppResult.success(Unit)
            is AppResult.Failure -> AppResult.failure(result.error)
        }

    override suspend fun answerQuestion(messageId: String, content: PostContent, attachment: UploadedMedia?): AppResult<Post, AppError> = try {
        val res = http.post {
            url(ApiV3.MessagesReply)
            setBody(buildJsonObject { put("message_id", messageId.toLongOrZero()); putContent(content, attachment) })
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

    override suspend fun createComment(postId: String, parentMessageId: String?, content: PostContent, anonymous: Boolean, attachment: UploadedMedia?): AppResult<Post, AppError> = try {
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
     * SEMANTIC SHIFT (documented adaptation): onvo-new-api has NO per-conversation mute — the only
     * mute is a USER-LEVEL block (`POST /v3/mutes { target_user_id }`). The domain [mute] is keyed by
     * the conversation card id ([conversationId]), which on v3 equals the inbound MESSAGE id, NOT the
     * other user's id, so we cannot derive the user to mute from it without another round-trip.
     * Rather than mute the WRONG account, this returns a clean 501. Callers that want to mute a person
     * should block them via [BlockingRepository.block] (keyed by user id).
     *
     * TODO(backend gap): a `POST /v3/mutes` accepting a message/conversation id, or surfacing the
     * sender's user id on the inbox card, would let this be keyed correctly.
     */
    override suspend fun mute(conversationId: String): EmptyResult<AppError> = AppResult.failure(
        AppError.Network.ClientError(
            501,
            "Per-conversation mute is not available in onvo-new-api (only user-level blocks exist; " +
                "block the sender via BlockingRepository instead).",
        ),
    )

    override suspend fun unmute(conversationId: String): EmptyResult<AppError> = AppResult.failure(
        AppError.Network.ClientError(
            501,
            "Per-conversation unmute is not available in onvo-new-api (only user-level blocks exist).",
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

    override suspend fun setCountry(code: String) = countryPatch(
        ApiV3.SettingsProfile, buildJsonObject { put("country", code) },
    )

    override suspend fun setCountryRule(channel: CountryChannel, rule: CountryRule) = countryPatch(
        ApiV3.SettingsPreferences,
        buildJsonObject {
            put("section", "inbox")
            put("value", buildJsonObject {
                put(channel.wire, buildJsonObject {
                    put("mode", rule.mode)
                    put("countries", JsonArray(rule.countries.map { JsonPrimitive(it) }))
                })
            })
        },
    )

    private suspend fun countryPatch(path: String, fields: JsonObject): EmptyResult<AppError> = try {
        val result = http.post {
            url(path)
            setBody(fields)
        }
        result.failureOrNull()?.let { return AppResult.failure(it) }
        AppResult.success(Unit)
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    override suspend fun fetchSafety(): AppResult<SafetySettings, AppError> = try {
        val info = fetchInfo()
        val prefs = info.preferences
        val safety = prefs?.safety ?: SafetyPrefsV3Dto()
        val inbox = prefs?.inbox ?: InboxPrefsV3Dto()
        AppResult.success(
            SafetySettings(
                allowOnlyRegistered = inbox.allowOnlyRegistered,
                profanityFilter = safety.profanityFilter,
                allowOnlyVerified = inbox.allowOnlyVerified,
                allowOnlyFromCountry = inbox.allowOnlyFromCountry,
                country = info.user?.country,
                dmCountries = inbox.rule(inbox.dmCountries),
                questionCountries = inbox.rule(inbox.questionCountries),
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
            ),
        )
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    /** Only an absent preferences object should load the defaults. */
    private suspend fun fetchPreferences() = fetchInfo().preferences

    private suspend fun fetchInfo(): SettingsInfoV3Dto {
        val res = http.get { url(ApiV3.Settings) }
        val raw = res.bodyAsText()
        check(res.toAppErrorOrNull(raw) == null) { "Could not load preferences" }
        return checkNotNull(json.decodeFromString<Envelope<SettingsInfoV3Dto>>(raw).data)
    }
}

// ─── Settings v3 DTOs ───────────────────────────────────────────────────────────────────────────
//
// `GET /v3/settings` → `{ data: { user, preferences, links } }`. The `preferences` object nests the
// section blobs (settings.service.ts `getInfo`): theme/safety/inbox/notifications/privacy_status/lang.

@Serializable
internal data class SettingsCountryDto(val country: String? = null)

@Serializable
internal data class CountryRuleDto(val mode: String, val countries: List<String> = emptyList())

@Serializable
internal data class SettingsInfoV3Dto(
    val preferences: SettingsPreferencesV3Dto? = null,
    val user: SettingsCountryDto? = null,
)

@Serializable
internal data class SettingsPreferencesV3Dto(
    @SerialName("privacy_status") val privacyStatus: String? = null,
    val safety: SafetyPrefsV3Dto? = null,
    val inbox: InboxPrefsV3Dto? = null,
    val notifications: NotificationPrefsV3Dto? = null,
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
    @SerialName("dm_countries") val dmCountries: CountryRuleDto? = null,
    @SerialName("question_countries") val questionCountries: CountryRuleDto? = null,
    @SerialName("stop_all") val stopAll: Boolean = false,
    @SerialName("allow_only_following") val allowOnlyFollowing: Boolean = false,
    @SerialName("allow_only_registered") val allowOnlyRegistered: Boolean = false,
    @SerialName("allow_only_verified") val allowOnlyVerified: Boolean = false,
    @SerialName("allow_only_from_country") val allowOnlyFromCountry: Boolean = false,
    @SerialName("stop_music") val stopMusic: Boolean = false,
    @SerialName("stop_movie") val stopMovie: Boolean = false,
    @SerialName("stop_drawing") val stopDrawing: Boolean = false,
) {
    fun rule(value: CountryRuleDto?) = value?.let { CountryRule(it.mode, it.countries) }
        ?: CountryRule(if (allowOnlyFromCountry) "same" else "all")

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
) {
    fun toMap(): Map<String, Boolean> = mapOf(
        "notify_new_question" to notifyNewQuestion,
        "notify_new_follower" to notifyNewFollower,
        "notify_new_reply" to notifyNewReply,
        "notify_recommendation" to notifyRecommendation,
        "notify_story_like" to notifyStoryLike,
        "notify_story_views" to notifyStoryViews,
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

/**
 * onvo-new-api (`/v3`) [ReportingRepository]: `POST /v3/reports { target_type, target_id, reason? }`.
 *
 * ADAPTATION (documented): the domain [report] takes only `(targetId, reason)` — no `target_type`.
 * v3 REQUIRES a `target_type` (`message|user|story|post`). We default to `"message"` (the most common
 * report target in this app's anon-question model). A cleaner contract would add a `target_type` (or
 * an enum) to [ReportingRepository.report] so the caller can report users/stories/posts too.
 */
class ReportingRepositoryImpl(
    private val http: HttpClient,
) : ReportingRepository {
    override suspend fun report(
        target: ReportTarget,
        targetId: String,
        reason: String,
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
