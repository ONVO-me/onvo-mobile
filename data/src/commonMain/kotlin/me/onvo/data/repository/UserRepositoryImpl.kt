package me.onvo.data.repository

import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.bodyAsText
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.data.auth.StatusV3Dto
import me.onvo.data.auth.toCurrentUser
import me.onvo.data.auth.toSocialLinkKind
import me.onvo.data.config.ApiV3
import me.onvo.data.http.Envelope
import me.onvo.data.http.toAppError
import me.onvo.data.http.toAppErrorOrNull
import me.onvo.domain.common.PageCursor
import me.onvo.domain.common.PagedResult
import me.onvo.domain.feature.profile.CurrentUser
import me.onvo.domain.feature.profile.SocialLink
import me.onvo.domain.feature.profile.User
import me.onvo.domain.repository.FollowState
import me.onvo.domain.repository.FollowerAction
import me.onvo.domain.repository.SocialLinkInput
import me.onvo.domain.repository.UserRepository
import me.onvo.domain.session.SessionScopedCache

/**
 * onvo-new-api (`/v3`) implementation of [UserRepository].
 *
 * Every authenticated call goes through the shared Ktor client whose `defaultRequest` pins the
 * `<host>/v3/` base and attaches the Bearer access token (transparent refresh handled by the
 * `HttpSend` interceptor). Success bodies are the `{ data, meta? }` [Envelope]; failures arrive with
 * a real non-2xx status + `{ error:{code,message} }` and are mapped by [toAppErrorOrNull].
 *
 * Wire ↔ domain mapping (see `onvo-new-api/src/modules/users/users.service.ts` + `follow`/`settings`):
 *  - profile        = `GET /v3/users/:id` → [UserProfileV3Dto]. The new API ships RAW integer
 *    `counts.{followers,following,posts}`; the domain [User.followersCount]/[User.followingCount] are
 *    DISPLAY strings, so [abbreviateCount] formats them (1200 → "1.2K").
 *  - viewer flags = is_following, follow_requested and is_muted. The product Block action uses the mute flag.
 *  - POST /v3/follows returns following and requested. DELETE cancels a request or unfollows.
 *  - GET /v3/follow-requests lists the signed-in account's pending requests.
 *  - followers/following = `GET /v3/users/follows/:type?user_id=&cursor=` (opaque cursor in `meta`).
 *  - current user   = `GET /v3/auth/status` (reuses the auth-package [StatusV3Dto] + [toCurrentUser]).
 *  - profile edit   = `POST /v3/settings/{profile,links,username,email,phone}` + the username check.
 */
class UserRepositoryImpl(
    private val http: HttpClient,
    @Suppress("unused") private val baseUrlProvider: me.onvo.data.config.BaseUrlProvider,
    @Suppress("unused") private val fileReader: me.onvo.platform.storage.LocalFileReader,
) : UserRepository,
    SessionScopedCache {
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

    private val _currentUser = MutableStateFlow<CurrentUser?>(null)
    override val currentUser: Flow<CurrentUser?> = _currentUser.asStateFlow()

    /**
     * Drop the cached signed-in user on logout. Without this, the previous account's profile lingers
     * into the next login until a fresh status lands — this cache is an app `single`, so it outlives
     * the session.
     */
    override fun clearSession() {
        _currentUser.value = null
    }

    /** `GET /v3/auth/status` → [CurrentUser]. Reuses the auth-package status DTO + mapper (`{data}`). */
    override suspend fun fetchCurrentUser(): AppResult<CurrentUser, AppError> = try {
        val generation = me.onvo.domain.session.SessionGeneration.current
        val res = http.get { url(ApiV3.AuthStatus) }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val status =
            json.decodeFromString<Envelope<StatusV3Dto>>(raw).data
                ?: return AppResult.failure(AppError.Unknown(cause = RuntimeException("status envelope missing user")))
        val user = status.toCurrentUser()
        requireSession(generation)
        _currentUser.value = user
        AppResult.success(user)
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    /**
     * `GET /v3/users/:id` — `:id` accepts a numeric id OR a `@username` (with or without `@`). The
     * domain interface passes id and/or username; we prefer the id, falling back to the username.
     */
    override suspend fun fetchUser(
        id: String?,
        username: String?,
    ): AppResult<User, AppError> = try {
        val idOrUsername =
            (id?.takeIf { it.isNotBlank() } ?: username?.takeIf { it.isNotBlank() })
                ?: return AppResult.failure(AppError.Validation.Required(field = "id"))
        val res = http.get { url(ApiV3.userById(idOrUsername)) }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val profile =
            json.decodeFromString<Envelope<UserProfileV3Dto>>(raw).data
                ?: return AppResult.failure(AppError.Unknown(cause = RuntimeException("user_not_found")))
        AppResult.success(profile.toUser())
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    override suspend fun follow(userId: String) = followAction(userId, unfollow = false)
    override suspend fun unfollow(userId: String) = followAction(userId, unfollow = true)

    private suspend fun followAction(
        target: String,
        unfollow: Boolean,
    ): AppResult<FollowState, AppError> = try {
        val body = buildJsonObject { put("target", target) }
        val res =
            if (unfollow) {
                http.delete {
                    url(ApiV3.Follows)
                    setBody(body)
                }
            } else {
                http.post {
                    url(ApiV3.Follows)
                    setBody(body)
                }
            }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val state = checkNotNull(json.decodeFromString<Envelope<FollowResultDto>>(raw).data)
        AppResult.success(FollowState(state.following, state.requested))
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    override suspend fun fetchFollowRequests(cursor: PageCursor) = fetchFollowList("", "requests", cursor)

    override suspend fun manageFollower(userId: String, action: FollowerAction): EmptyResult<AppError> = try {
        val path = when (action) {
            FollowerAction.Approve -> ApiV3.FollowRequests + "/approve"
            FollowerAction.Decline -> ApiV3.FollowRequests + "/decline"
            FollowerAction.Remove -> ApiV3.RemoveFollower
        }
        val res = http.post {
            url(path)
            setBody(buildJsonObject { put("target", userId) })
        }
        res.toAppErrorOrNull(res.bodyAsText())?.let { return AppResult.failure(it) }
        AppResult.success(Unit)
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    override suspend fun fetchFollowers(
        userId: String,
        cursor: PageCursor,
    ): AppResult<PagedResult<User>, AppError> = fetchFollowList(userId, "followers", cursor)

    override suspend fun fetchFollowing(
        userId: String,
        cursor: PageCursor,
    ): AppResult<PagedResult<User>, AppError> = fetchFollowList(userId, "following", cursor)

    /**
     * `GET /v3/users/follows/:type?user_id=<id>&cursor=<c>` (`:type` ∈ followers|following) →
     * `{ data: FollowerListItem[], meta:{ cursor, has_more } }`. Pagination is the OPAQUE v3 cursor,
     * carried back in [PageCursor.IdRange.lastId] (same repurposing as the Feed repo's [applyCursor]).
     * `user_id` is the numeric profile id whose graph to list; the server falls back to the caller
     * when omitted, so we only send it when non-blank.
     */
    private suspend fun fetchFollowList(
        userId: String,
        type: String,
        cursor: PageCursor,
    ): AppResult<PagedResult<User>, AppError> = try {
        val res =
            http.get {
                url(if (type == "requests") ApiV3.FollowRequests else ApiV3.userFollows(type))
                parameter("limit", 30)
                userId.takeIf { it.isNotBlank() }?.let { parameter("user_id", it) }
                applyOpaqueCursor(cursor)
            }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val envelope = json.decodeFromString<Envelope<List<FollowerListItemV3Dto>>>(raw)
        val users =
            envelope.data
                .orEmpty()
                .map { it.toUser() }
                .filter { it.id.isNotBlank() }
        val nextCursor = envelope.meta?.cursor
        AppResult.success(
            PagedResult(
                items = users.toPersistentList(),
                nextCursor = nextCursor?.let { PageCursor.IdRange(lastId = it) },
                hasMore = envelope.meta?.hasMore ?: (nextCursor != null),
            ),
        )
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    /**
     * `POST /v3/settings/profile` (display_name/given_name/bio/avatar_url/country — patch-style) AND,
     * when [socialLinks] is non-null, `POST /v3/settings/links` which REPLACES the whole ordered link
     * list (max 20). [nickname] maps to the new `given_name`; [avatarUrl] to `avatar_url`. Both calls
     * are issued in sequence; the first failure short-circuits.
     */
    override suspend fun updateProfile(
        fullName: String?,
        nickname: String?,
        bio: String?,
        socialLinks: List<SocialLinkInput>?,
        avatarUrl: String?,
    ): EmptyResult<AppError> = updateProfile(
        fullName = fullName,
        nickname = nickname,
        bio = bio,
        socialLinks = socialLinks,
        avatarUrl = avatarUrl,
        country = null,
        avatarUploadId = null,
    )

    override suspend fun updateProfile(
        fullName: String?,
        nickname: String?,
        bio: String?,
        socialLinks: List<SocialLinkInput>?,
        avatarUrl: String?,
        country: String?,
        avatarUploadId: String?,
    ): EmptyResult<AppError> = try {
        val needsProfile =
            fullName != null || nickname != null || bio != null || avatarUrl != null || country != null || avatarUploadId != null
        if (needsProfile) {
            val payload =
                buildJsonObject {
                    fullName?.let { put("display_name", it) }
                    nickname?.let { put("given_name", it) }
                    bio?.let { put("bio", it) }
                    country?.let { put("country", it) }
                    if (!avatarUploadId.isNullOrBlank()) {
                        put("avatar_upload_id", avatarUploadId)
                    } else {
                        avatarUrl?.let { put("avatar_url", it) }
                    }
                }
            val res =
                http.post {
                    url(ApiV3.SettingsProfile)
                    setBody(payload)
                }
            res.toAppErrorOrNull(res.bodyAsText())?.let { return AppResult.failure(it) }
        }
        if (socialLinks != null) {
            // `/v3/settings/links` replaces the ENTIRE ordered list (max 20). Server trims past 20.
            val payload =
                buildJsonObject {
                    put(
                        "links",
                        buildJsonArray {
                            socialLinks.take(MAX_PROFILE_LINKS).forEach { link ->
                                add(
                                    buildJsonObject {
                                        put("type", link.type)
                                        put("url", link.url)
                                        link.title?.takeIf { it.isNotBlank() }?.let { put("title", it) }
                                    },
                                )
                            }
                        },
                    )
                }
            val res =
                http.post {
                    url(ApiV3.SettingsLinks)
                    setBody(payload)
                }
            res.toAppErrorOrNull(res.bodyAsText())?.let { return AppResult.failure(it) }
        }
        AppResult.success(Unit)
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    /**
     * `GET /v3/settings/username/check?username=` → `{ data:{ available } }`. Same regex + reserved
     * rules as the update; used for live validation on the rename screen.
     */
    override suspend fun checkUsernameAvailable(username: String): AppResult<Boolean, AppError> = try {
        val res =
            http.get {
                url(ApiV3.SettingsUsernameCheck)
                parameter("username", username)
            }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val available = json.decodeFromString<Envelope<AvailabilityV3Dto>>(raw).data?.available ?: false
        AppResult.success(available)
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    /**
     * `POST /v3/settings/username { username }`. Subject to a 30-day cooldown server-side (surfaced as
     * a 409 conflict) and `^[a-z0-9_]{3,20}$` validation (422). We just call it and surface the result.
     */
    override suspend fun updateUsername(username: String): EmptyResult<AppError> =
        settingsPost(ApiV3.SettingsUsername, buildJsonObject { put("username", username) })

    /** Changing the address clears its verification status. */
    override suspend fun updateEmail(email: String): EmptyResult<AppError> =
        settingsPost(ApiV3.SettingsEmail, buildJsonObject { put("email", email) })

    /** Changes the phone number. */
    override suspend fun updatePhone(phone: String): EmptyResult<AppError> =
        settingsPost(ApiV3.SettingsPhone, buildJsonObject { put("phone", phone) })

    /** Upload an avatar through a scoped CDN permit. */
    override suspend fun uploadProfilePhoto(localPath: String): AppResult<String, AppError> = try {
        val generation = me.onvo.domain.session.SessionGeneration.current
        val bytes = fileReader.readBytes(localPath) ?: return AppResult.failure(AppError.Local.NotFound(localPath))
        requireSession(generation)
        val type = if (bytes.size >= 8 && bytes[0] == (-119).toByte() && bytes[1] == 80.toByte()) "image/png" else "image/jpeg"
        when (val result = uploadPermitMedia(http, bytes, "avatar", type)) {
            is AppResult.Success -> AppResult.success(result.value.mediaUrl)
            is AppResult.Failure -> result
        }
    } catch (t: Throwable) { AppResult.failure(t.toAppError()) }

    /**
     * TODO(backend gap): the legacy `POST /v2/notify` "Account Control feature ready" mailing-list
     * opt-in has NO `/v3` equivalent — onvo-new-api exposes no such endpoint. Return a clean 404-style
     * failure so the UI can surface "not available" rather than silently believing it worked.
     */
    override suspend fun requestAccountControlNotify(): EmptyResult<AppError> = AppResult.failure(
        AppError.Network.ClientError(
            404,
            "Account-control notify opt-in is not available in onvo-new-api (no /v3 endpoint).",
        ),
    )

    // ─── Internal helpers ────────────────────────────────────────────────────────────────────────

    private suspend fun settingsPost(
        path: String,
        body: JsonObject,
    ): EmptyResult<AppError> = try {
        val res =
            http.post {
                url(path)
                setBody(body)
            }
        res.toAppErrorOrNull(res.bodyAsText())?.let { return AppResult.failure(it) }
        AppResult.success(Unit)
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    /** v3 cursor pagination: the opaque cursor string is stashed in [PageCursor.IdRange.lastId]. */
    private fun io.ktor.client.request.HttpRequestBuilder.applyOpaqueCursor(cursor: PageCursor) {
        when (cursor) {
            is PageCursor.IdRange -> cursor.lastId?.let { parameter("cursor", it) }
            is PageCursor.Offset -> Unit // v3 follow lists are cursor-only; ignore any stray offset.
            PageCursor.FirstPage -> Unit
        }
    }
}

// Profile links are capped at 20 by `POST /v3/settings/links` (server trims; we trim defensively too).
private const val MAX_PROFILE_LINKS = 20

// ─── v3 DTOs ──────────────────────────────────────────────────────────────────────────────────────
//
// onvo-new-api user shapes (confirmed live — users.service.ts / follow.schema.ts / settings.routes.ts).
// All ids are STRINGS; counts are RAW integers (abbreviated to display strings in the mapper).

@Serializable
private data class FollowResultDto(val following: Boolean, val requested: Boolean = false)

/** `GET /v3/users/:id` `data` payload (UserProfile = UserSummary + profile fields). */
@Serializable
internal data class UserProfileV3Dto(
    @SerialName("is_private") val isPrivate: Boolean = false,
    val id: String = "",
    val username: String = "",
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val bio: String? = null,
    @SerialName("is_verified") val isVerified: Boolean = false,
    @SerialName("given_name") val givenName: String? = null,
    val gender: String? = null,
    val country: String? = null,
    @SerialName("plus_active") val plusActive: Boolean = false,
    val counts: ProfileCountsV3Dto = ProfileCountsV3Dto(),
    val viewer: ProfileViewerV3Dto = ProfileViewerV3Dto(),
    val links: List<ProfileLinkV3Dto> = emptyList(),
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
internal data class ProfileCountsV3Dto(
    val followers: Int = 0,
    val following: Int = 0,
    val posts: Int = 0,
)

@Serializable
internal data class ProfileViewerV3Dto(
    @SerialName("is_following") val isFollowing: Boolean = false,
    @SerialName("follow_requested") val followRequested: Boolean = false,
    @SerialName("is_muted") val isMuted: Boolean = false,
)

@Serializable
internal data class ProfileLinkV3Dto(
    val id: String = "",
    val type: String = "",
    val url: String = "",
    val title: String? = null,
    val position: Int = 0,
)

/** `GET /v3/users/follows/:type` item (UserSummary + followed_at). */
@Serializable
internal data class FollowerListItemV3Dto(
    val id: String = "",
    val username: String = "",
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val bio: String? = null,
    @SerialName("is_following") val isFollowing: Boolean = false,
    @SerialName("follow_requested") val followRequested: Boolean = false,
    @SerialName("is_private") val isPrivate: Boolean = false,
    @SerialName("is_verified") val isVerified: Boolean = false,
    @SerialName("followed_at") val followedAt: String? = null,
)

/** `GET /v3/settings/username/check` `data` payload: `{ available, reason? }`. */
@Serializable
internal data class AvailabilityV3Dto(
    val available: Boolean = false,
    val reason: String? = null,
)

// ─── v3 mappers ─────────────────────────────────────────────────────────────────────────────────

/**
 * Abbreviate a raw count for display (RN parity — the legacy `/v2` API pre-abbreviated these
 * server-side as `user.cnt.followers` strings; the `/v3` API ships raw ints, so we format here).
 * 1200 → "1.2K", 1_500_000 → "1.5M", < 1000 → the plain number. Mirrors the JS NumberFormat the
 * legacy backend used.
 */
internal fun abbreviateCount(value: Int): String {
    if (value < 1_000) return value.toString()
    val (scaled, suffix) =
        when {
            value >= 1_000_000_000 -> value / 1_000_000_000.0 to "B"
            value >= 1_000_000 -> value / 1_000_000.0 to "M"
            else -> value / 1_000.0 to "K"
        }
    // One decimal place, trimming a trailing ".0" (1000 → "1K", not "1.0K").
    val rounded = (scaled * 10).toLong()
    val whole = rounded / 10
    val frac = rounded % 10
    return if (frac == 0L) "$whole$suffix" else "$whole.$frac$suffix"
}

private fun UserProfileV3Dto.toUser(): User = User(
    id = id,
    username = username.removePrefix("@"),
    fullName = displayName.orEmpty(),
    firstName = givenName.orEmpty(),
    bio = bio.orEmpty(),
    avatarUrl = avatarUrl,
    coverUrl = null,
    isVerified = isVerified,
    hasPlus = plusActive,
    postsCount = counts.posts,
    followersCount = abbreviateCount(counts.followers),
    followingCount = abbreviateCount(counts.following),
    socialLinks =
        links
            .sortedBy { it.position }
            .mapNotNull { link ->
                val url = link.url.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                SocialLink(kind = link.type.toSocialLinkKind(), handle = url)
            }.toPersistentList(),
    // The Block action uses the mute relationship.
    isBlocked = viewer.isMuted,
    isMuted = viewer.isMuted,
    isFollowing = viewer.isFollowing,
    followRequested = viewer.followRequested,
    isPrivate = isPrivate,
    isFollowedBy = false,
)

/** Follow-list row → thin domain [User] (no counts/links/flags ship on the summary). */
private fun FollowerListItemV3Dto.toUser(): User = User(
    id = id,
    username = username.removePrefix("@"),
    fullName = displayName.orEmpty(),
    firstName = "",
    bio = bio.orEmpty(),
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
