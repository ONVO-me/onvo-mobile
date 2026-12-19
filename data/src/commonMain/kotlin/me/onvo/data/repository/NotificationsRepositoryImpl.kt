package me.onvo.data.repository

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.bodyAsText
import kotlin.time.Instant
import kotlinx.collections.immutable.toPersistentList
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.coroutines.CancellationException
import me.onvo.domain.feature.notifications.NotificationDestination
import kotlinx.serialization.json.buildJsonObject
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
import me.onvo.domain.feature.notifications.AppNotification
import me.onvo.domain.feature.notifications.NotificationActor
import me.onvo.domain.feature.notifications.NotificationKind
import me.onvo.domain.repository.DeviceTokenRepository
import me.onvo.domain.repository.NotificationFilter
import me.onvo.domain.repository.NotificationsRepository

/** Cursor-paginated notification activity with explicit, server-validated destinations. */
class NotificationsRepositoryImpl(
    private val http: HttpClient,
) : NotificationsRepository {
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

    override suspend fun fetch(cursor: PageCursor, filter: NotificationFilter): AppResult<PagedResult<AppNotification>, AppError> = try {
        val limit = (cursor as? PageCursor.Offset)?.limit ?: DEFAULT_LIMIT
        val res =
            http.get {
                url(ApiV3.Notifications)
                applyCursor(cursor)
                parameter("limit", limit)
                if (filter != NotificationFilter.All) parameter("filter", filter.name.lowercase())
            }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val page =
            json.decodeFromString<Envelope<NotificationPageV3Dto>>(raw).data
                ?: return AppResult.failure(AppError.Network.ClientError(502, "Invalid notifications response"))
        AppResult.success(
            PagedResult(
                items = page.items.map { node ->
                    json.decodeFromJsonElement<NotificationV3Dto>(node).toDomain(node.containsKey("destination"))
                }.filter { it.id.isNotBlank() }.toPersistentList(),
                nextCursor = page.nextCursor?.let { PageCursor.IdRange(lastId = it) },
                hasMore = page.hasMore ?: (page.nextCursor != null),
            ),
        )
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    /** `POST /v3/notifications/:id/read` — transition one notification seen→read. → `{ data:{ read } }`. */
    override suspend fun markRead(id: String): EmptyResult<AppError> = markReadRequest(id, null)

    override suspend fun markRead(id: String, expectedUpdatedAt: String): EmptyResult<AppError> =
        markReadRequest(id, expectedUpdatedAt)

    private suspend fun markReadRequest(id: String, expectedUpdatedAt: String?): EmptyResult<AppError> = try {
        val res = http.post {
            url(ApiV3.notificationRead(id))
            expectedUpdatedAt?.let { setBody(buildJsonObject { put("expected_updated_at", it) }) }
        }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val read = json.decodeFromString<Envelope<NotificationReadV3Dto>>(raw).data?.read
        if (read != true) return AppResult.failure(AppError.Network.ClientError(502, "Read not acknowledged"))
        AppResult.success(Unit)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    override suspend fun remove(id: String): EmptyResult<AppError> =
        action(ApiV3.notificationById(id), io.ktor.http.HttpMethod.Delete, "removed")

    override suspend fun muteSource(postId: String): EmptyResult<AppError> = muteSource(postId, unmute = false)

    override suspend fun muteSource(postId: String, unmute: Boolean): EmptyResult<AppError> {
        val target = postId.toLongOrNull()?.takeIf { it > 0 }
            ?: return AppResult.failure(AppError.Network.ClientError(422, "Invalid post"))
        val actionName = if (unmute) "unmute" else "mute"
        return when (
            val result =
                http.v3<JsonObject>(
                    ApiV3.NotificationsMute,
                    io.ktor.http.HttpMethod.Post,
                    buildJsonObject {
                        put("target_id", target)
                        put("action", actionName)
                    },
                )
        ) {
            is AppResult.Failure -> result
            is AppResult.Success -> {
                val expected = !unmute
                if (result.value["muted"] == JsonPrimitive(expected)) {
                    AppResult.success(Unit)
                } else {
                    AppResult.failure(AppError.Network.Serialization())
                }
            }
        }
    }

    private suspend fun action(path: String, method: io.ktor.http.HttpMethod, field: String, body: JsonObject? = null): EmptyResult<AppError> =
        when (val result = http.v3<JsonObject>(path, method, body)) {
            is AppResult.Failure -> result
            is AppResult.Success -> if (result.value[field] == JsonPrimitive(true)) AppResult.success(Unit)
                else AppResult.failure(AppError.Network.Serialization())
        }

    private fun io.ktor.client.request.HttpRequestBuilder.applyCursor(cursor: PageCursor) {
        when (cursor) {
            is PageCursor.IdRange -> cursor.lastId?.let { parameter("cursor", it) }
            is PageCursor.Offset -> Unit // v3 notifications are cursor-only; ignore any stray offset.
            PageCursor.FirstPage -> Unit
        }
    }
}

/**
 * onvo-new-api (`/v3`) implementation of [DeviceTokenRepository].
 *
 * Push-token registration is the **devices** module: `POST /v3/devices` UPSERTS the device row tied to
 * the caller's current session (`sid` in the access token), carrying `{ push_token, platform }`. This
 * replaces the legacy `POST /v2/status/update`. The v3 `platform` is an enum (`ios|android|web|other`),
 * so [normalizePlatform] maps the caller's free-form string onto it (anything unknown → `other`).
 *
 * `unregister`/list are the sibling routes (`DELETE /v3/devices/:id`, `GET /v3/devices`) — not part of
 * the current domain contract, so only registration is wired here (the paths exist in [ApiV3] for when
 * a "sign out everywhere" / device-list feature lands).
 */
class DeviceTokenRepositoryImpl(
    private val http: HttpClient,
) : DeviceTokenRepository {
    override suspend fun registerPushToken(
        token: String?,
        platform: String,
    ): EmptyResult<AppError> = registerDevice(token = token, platform = platform)

    override suspend fun registerDevice(
        token: String?,
        platform: String,
        osVersion: String?,
        deviceModel: String?,
        deviceManufacturer: String?,
        deviceId: String?,
        appVersion: String?,
    ): EmptyResult<AppError> = try {
        val res =
            http.post {
                url(ApiV3.Devices)
                setBody(
                    buildJsonObject {
                        token?.takeIf { it.isNotBlank() }?.let { put("push_token", it) }
                        put("platform", normalizePlatform(platform))
                        osVersion?.takeIf { it.isNotBlank() }?.let { put("os_version", it) }
                        deviceModel?.takeIf { it.isNotBlank() }?.let { put("device_model", it) }
                        deviceManufacturer?.takeIf { it.isNotBlank() }?.let { put("device_manufacturer", it) }
                        deviceId?.takeIf { it.isNotBlank() }?.let { put("device_id", it) }
                        appVersion?.takeIf { it.isNotBlank() }?.let { put("app_version", it) }
                    },
                )
            }
        res.toAppErrorOrNull(res.bodyAsText())?.let { return AppResult.failure(it) }
        AppResult.success(Unit)
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    /** Map a free-form platform string onto the v3 `ios|android|web|other` enum (unknown → `other`). */
    private fun normalizePlatform(platform: String): String = when (platform.trim().lowercase()) {
        "ios" -> "ios"
        "android" -> "android"
        "web", "js", "browser" -> "web"
        else -> "other"
    }
}

// Notifications list default page size (server caps at 100; defaults to 30).
private const val DEFAULT_LIMIT = 30

// ─── v3 DTOs ──────────────────────────────────────────────────────────────────────────────────────

/** `GET /v3/notifications` `data` payload: `{ items, next_cursor, has_more }`. */
@Serializable
internal data class NotificationPageV3Dto(
    val items: List<JsonObject> = emptyList(),
    @SerialName("next_cursor") val nextCursor: String? = null,
    @SerialName("has_more") val hasMore: Boolean? = null,
)

/**
 * onvo-new-api aggregated notification. `state` ∈ unread|seen|read; `actors` is the up-to-3 most
 * recent actors; only server-resolved destinations may display a preview.
 */
@Serializable
internal data class NotificationV3Dto(
    val id: String = "",
    val type: String = "",
    val state: String = "unread",
    @SerialName("actor_id") val actorId: String? = null,
    @SerialName("target_id") val targetId: String? = null,
    val actors: List<NotificationActorV3Dto> = emptyList(),
    @SerialName("actor_count") val actorCount: Int = 1,
    val payload: JsonElement? = null,
    val destination: JsonElement? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
)

@Serializable
internal data class NotificationActorV3Dto(
    val id: String? = null,
    val name: String? = null,
    val username: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
)

@Serializable
private data class NotificationReadV3Dto(val read: Boolean = false)

internal fun NotificationV3Dto.toDomain(destinationPresent: Boolean = false): AppNotification {
    val kind = parseV3Kind(type)
    val mappedActors =
        actors.take(3).mapNotNull { actor ->
            val aid = actor.id.clean() ?: return@mapNotNull null
            val uname = actor.username.clean().orEmpty()
            val display = actor.name.clean() ?: uname
            NotificationActor(
                id = aid,
                name = display,
                username = uname,
                avatarUrl = actor.avatarUrl.clean(),
            )
        }
    val firstActor = actors.firstOrNull()
    val actorIdResolved = firstActor?.id.clean() ?: actorId.clean()
    val actualUsername = firstActor?.username.clean()
    val isGuest = mappedActors.isEmpty() && actorIdResolved == null
    val route = if (destinationPresent) parseDestination(destination) else when (kind) {
        NotificationKind.NewFollower -> when {
            actualUsername != null -> NotificationDestination.Profile(username = actualUsername)
            actorIdResolved != null -> NotificationDestination.Profile(userId = actorIdResolved)
            else -> null
        }
        // The legacy story namespace is unambiguous; the exact loader validates expiry.
        NotificationKind.StoryLike, NotificationKind.StoryView, NotificationKind.StoryReply -> targetId.clean()?.let(NotificationDestination::Story)
        // An old engagement target could mean either post or message: never guess.
        else -> null
    }
    val suppressPreview =
        kind == NotificationKind.StoryView ||
            kind == NotificationKind.StoryLike ||
            kind == NotificationKind.NewFollower
    val payloadObj = payload as? JsonObject
    val preview =
        if (suppressPreview || route == null) {
            null
        } else {
            payloadObj?.let { fields ->
                ((fields["target_preview"] ?: fields["preview"]) as? JsonPrimitive)?.contentOrNull?.trim()
            }
        }
    val targetMediaUrl =
        payloadObj?.get("target_media_url")?.let { (it as? JsonPrimitive)?.contentOrNull.clean() }
    return AppNotification(
        id = id,
        createdAt = parseInstant(createdAt),
        isRead = state.equals("read", ignoreCase = true),
        kind = kind,
        actorUserId = actorIdResolved,
        actorUsername = actualUsername,
        actorAvatarUrl = firstActor?.avatarUrl.clean(),
        actorName = firstActor?.name.clean(),
        actorCount = actorCount.coerceAtLeast(1),
        updatedAt = parseInstant(updatedAt ?: createdAt),
        postId = null,
        storyId = null,
        conversationId = null,
        title = "",
        body = preview.orEmpty(),
        destination = route,
        actors = mappedActors,
        isGuest = isGuest,
        targetMediaUrl = targetMediaUrl,
    )
}

private fun parseDestination(value: JsonElement?): NotificationDestination? {
    val obj = value as? JsonObject ?: return null
    fun field(key: String) = (obj[key] as? JsonPrimitive)?.contentOrNull.clean()
    return when (field("type")) {
        "post" -> field("post_id")?.let { NotificationDestination.Post(it, field("message_id")) }
        "profile" -> field("username")?.let { NotificationDestination.Profile(username = it) }
        "story" -> field("story_id")?.let(NotificationDestination::Story)
        "inbox" -> field("message_id")?.let(NotificationDestination::Inbox)
        else -> null
    }
}

private fun String?.clean(): String? = this?.trim()?.takeIf { it.isNotEmpty() }
private fun parseInstant(iso: String?): Instant =
    iso?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: Instant.fromEpochMilliseconds(0)

private fun parseV3Kind(type: String): NotificationKind = when (type.lowercase()) {
    "follow" -> NotificationKind.NewFollower
    "like" -> NotificationKind.PostLike
    "reply" -> NotificationKind.PostReply
    "repost" -> NotificationKind.Repost
    "bookmark" -> NotificationKind.Bookmark
    "story_like" -> NotificationKind.StoryLike
    "story_view" -> NotificationKind.StoryView
    "story_comment" -> NotificationKind.StoryReply
    "message", "question" -> NotificationKind.MessageReceived
    else -> NotificationKind.System
}
