package me.onvo.data.config

/**
 * Backend configuration. Per DECISIONS.md A.7, the backend may change later; this
 * is the only place URLs are stored. Swap by changing the [BaseUrlProvider]
 * implementation in the Koin module.
 */
data class BackendConfig(
    val apiBaseUrl: String,
    val uploadBaseUrl: String,
    val cdnBaseUrl: String,
)

interface BaseUrlProvider {
    fun get(): BackendConfig
}

class StaticBaseUrlProvider(
    private val config: BackendConfig,
) : BaseUrlProvider {
    override fun get(): BackendConfig = config
}

/**
 * Production defaults. `apiBaseUrl` is the host ROOT (no version): the Ktor client appends the
 * `v3/` prefix and [ApiV3] entries are version-less. Override per platform to target a local
 * onvo-new-api during development (see [resolveBackendConfig]).
 */
object ProductionBackend {
    val DEFAULT =
        BackendConfig(
            apiBaseUrl = "https://api.onvo.me/",
            uploadBaseUrl = "https://st.onvo.me/api/",
            cdnBaseUrl = "https://cdn.onvo.me/api/",
        )
}

/**
 * Local-dev backend: point the whole client at a single onvo-api host on :1010.
 *
 * `uploadBaseUrl`/`cdnBaseUrl` intentionally point at the SAME onvo-api host for
 * local work — onvo-api has no multipart/CDN endpoint yet (handled in the
 * media-attach step), so direct uploads 404 locally rather than ever reaching
 * production `cdn.onvo.me`/`st.onvo.me`. This guarantees no accidental prod hit.
 */
object LocalBackend {
    fun forHost(
        host: String,
        port: Int = 1010,
    ): BackendConfig {
        val root = "http://$host:$port/"
        // Upload + CDN both resolve to the onvo-api multipart endpoint (MediaUploadController),
        // which stores files locally and serves them at /media/uploads/{name}. The client POSTs
        // directly to these URLs (no extra path appended), so they are the full /upload URL.
        val upload = "${root}upload"
        return BackendConfig(apiBaseUrl = root, uploadBaseUrl = upload, cdnBaseUrl = upload)
    }
}

private fun String.ensureTrailingSlash(): String = if (endsWith("/")) this else "$this/"

/**
 * Resolve the active [BackendConfig] from per-platform override inputs.
 *
 * Default (no override) = PRODUCTION ([ProductionBackend.DEFAULT], `api.onvo.me`) on every
 * platform — owner decision, 2026-06-08. An explicit override still wins: a Gradle property
 * -> `BuildConfig` field (Android), `-Donvo.apiBaseUrl` / `ONVO_API_BASE_URL` (Desktop), or
 * `NSProcessInfo` env (iOS). To point a build at a local backend, override e.g.
 * `-Ponvo.apiBaseUrl=http://10.0.2.2:1010/` (emulator) or `http://127.0.0.1:11010/` (real
 * device + `adb reverse`). `uploadOverride` / `cdnOverride` fall back to the api root's
 * `/upload` when blank. This is the single source of base URLs (DECISIONS.md A.7).
 */
internal fun resolveBackendConfig(
    apiOverride: String?,
    uploadOverride: String?,
    cdnOverride: String?,
): BackendConfig {
    val api =
        apiOverride?.takeIf { it.isNotBlank() }?.ensureTrailingSlash()
            ?: return ProductionBackend.DEFAULT
    val defaultUpload = "${api}upload"
    return BackendConfig(
        apiBaseUrl = api,
        uploadBaseUrl = uploadOverride?.takeIf { it.isNotBlank() }?.ensureTrailingSlash() ?: defaultUpload,
        cdnBaseUrl = cdnOverride?.takeIf { it.isNotBlank() }?.ensureTrailingSlash() ?: defaultUpload,
    )
}

/**
 * Platform-aware [BaseUrlProvider]. Defaults to production (`api.onvo.me`) on every platform;
 * override per platform (Gradle `-Ponvo.apiBaseUrl` / `ONVO_API_BASE_URL` / iOS env) to target
 * a local backend.
 */
expect fun platformBaseUrlProvider(): BaseUrlProvider

/**
 * onvo-new-api (`/v3`) endpoint paths — VERSIONLESS (the [ApiClientFactory] appends the `v3/`
 * prefix to the host root, so these are relative to `<host>/v3/`). This is the single endpoint
 * catalog; every repository in `:data` resolves its routes from here.
 */
object ApiV3 {
    const val AuthLogin = "auth/login"
    const val AuthRegister = "auth/register"
    const val AuthRegisterStart = "auth/register/start"
    const val AuthRegisterVerify = "auth/register/verify"
    const val AuthRegisterResend = "auth/register/resend"
    const val AuthToken = "auth/token"
    const val AuthRefresh = "auth/refresh"
    const val AuthLogout = "auth/logout"
    const val AuthStatus = "auth/status"
    const val AuthExists = "auth/exists"
    const val AuthResetRequest = "auth/reset/request"
    const val AuthResetSubmit = "auth/reset/submit"
    const val AuthPasswordChange = "auth/password/change"
    const val AuthVerifyRequest = "auth/verify/request"
    const val AuthApple = "auth/apple"
    const val AuthGoogleUrl = "auth/google/url"
    const val AuthOttExchange = "auth/ott/exchange"
    const val AuthTwitterUrl = "auth/twitter/url"

    fun webviewSeen(id: String) = "webviews/$id/seen"

    fun dialogSeen(id: String) = "dialogs/$id/seen"

    // ── Feed (personalized home timeline + impression/event reporting) ──────────────────────────

    /** `GET /v3/feed/home?cursor=&limit=` → `{ data: { items: MessageDto[], next_cursor, has_more } }`. */
    const val FeedHome = "feed/home"

    /** `POST /v3/feed/seen` body `{ ids: number[] }` — scroll impressions used to dedup the feed. */
    const val FeedSeen = "feed/seen"

    /** `POST /v3/feed/events` body `{ events: [{ id, type, dwell_ms? }] }` — behavioral engagement sink. */
    const val FeedEvents = "feed/events"

    // ── Posts (public feed, thread, listings, create, replies) ──────────────────────────────────

    /** `GET /v3/posts` — public reverse-chron feed of all published posts (anon-readable). */
    const val Posts = "posts"

    /** `GET /v3/posts/inbox` — inbound unanswered messages addressed to the caller. */
    const val PostsInbox = "posts/inbox"

    /** `GET /v3/posts/sent` — anonymous questions the caller sent that are still unanswered. */
    const val PostsSent = "posts/sent"

    /** `GET /v3/posts/bookmarks` — posts the caller has bookmarked (private; cursor-paginated). */
    const val PostsBookmarks = "posts/bookmarks"

    /** `GET /v3/posts/category/:category` — public feed filtered by `media_type` (e.g. music|movie|draw). */
    fun postsCategory(category: String) = "posts/category/$category"

    /** `GET /v3/posts/:id` — full thread (array of [MessageDto]) for the post id. [id] is the POST id. */
    fun postById(id: String) = "posts/$id"

    /** `GET /v3/posts/:id/likers` — users who liked the MESSAGE [id], most recent first. */
    fun postLikers(id: String) = "posts/$id/likers"

    /** `GET /v3/posts/:id/reposters` — users who reposted the MESSAGE [id], most recent first. */
    fun postReposters(id: String) = "posts/$id/reposters"

    /** `POST /v3/posts/:id/replies` body `{ body, parent_message_id? }` — reply within a post thread. */
    fun postReplies(id: String) = "posts/$id/replies"

    /** `GET /v3/users/:id/posts` — a user's published posts (visibility-filtered). */
    fun userPosts(id: String) = "users/$id/posts"

    // ── Post actions (like / bookmark toggles) ──────────────────────────────────────────────────

    /** `POST` (like) / `DELETE` (unlike) `/v3/likes` body `{ message_id }` → `{ data: { liked } }`. */
    const val Likes = "likes"

    /** `POST` (bookmark) / `DELETE` (unbookmark) `/v3/bookmarks` body `{ message_id }` → `{ data: { bookmarked } }`. */
    const val Bookmarks = "bookmarks"

    // ── Messages (reply / repost / quote / unrepost / edit / delete) ────────────────────────────

    /**
     * `POST /v3/messages/reply` body `{ message_id, body, media_type?, media_url? }` — ANSWER an
     * inbound inbox question: publishes a public post (root = the question + your reply), fans it out,
     * and marks the question answered. This is the inbox-answer flow — distinct from `postReplies`,
     * which replies WITHIN an already-published thread.
     */
    const val MessagesReply = "messages/reply"

    /** `POST /v3/messages/repost` body `{ message_id, body? }` — pure repost (no body) or quote (body). */
    const val MessagesRepost = "messages/repost"

    /** `DELETE /v3/messages/:id/reposts` — undo the caller's pure repost of message [id]. */
    fun messageReposts(id: String) = "messages/$id/reposts"

    /** `PATCH /v3/messages/:id` body `{ body?, media_type?, media_url? }` — edit own reply/post. */
    fun messageById(id: String) = "messages/$id"

    /** `DELETE /v3/messages` body `{ ids: number[] }` — hard-delete owned messages. */
    const val Messages = "messages"

    // ── Users (profile, search, suggested, follow lists) ─────────────────────────────────────────

    /** `GET /v3/users/:id` — full profile by numeric id OR `@username`. → UserProfile. */
    fun userById(idOrUsername: String) = "users/$idOrUsername"

    /** `GET /v3/users/search?q=&limit=` — prefix user search → UserSummary[]. */
    const val UsersSearch = "users/search"

    /** `GET /v3/users/suggested?limit=` — "who to follow" rail → UserSummary[]. */
    const val UsersSuggested = "users/suggested"

    /** `GET /v3/users/follows/:type?user_id=&cursor=&limit=` (`:type` ∈ followers|following). */
    fun userFollows(type: String) = "users/follows/$type"

    // ── Follow graph (follow / unfollow) ─────────────────────────────────────────────────────────

    /** `POST` (follow) / `DELETE` (unfollow) `/v3/follows` body `{ target }` → `{ data:{ following } }`. */
    const val Follows = "follows"
    const val FollowRequests = "follow-requests"
    const val RemoveFollower = "followers/remove"

    // ── Settings (profile edit) ──────────────────────────────────────────────────────────────────

    /** `POST /v3/settings/profile` `{ display_name?, given_name?, bio?, avatar_url?, country? }` (patch). */
    const val SettingsProfile = "settings/profile"

    /** `POST /v3/settings/links` `{ links:[{type,url,title?}] }` — REPLACES the whole ordered list (max 20). */
    const val SettingsLinks = "settings/links"

    /** `POST /v3/settings/username` `{ username }` — 30-day cooldown, `^[a-z0-9_]{3,20}$`. */
    const val SettingsUsername = "settings/username"

    /** `GET /v3/settings/username/check?username=` → `{ data:{ available, reason? } }`. */
    const val SettingsUsernameCheck = "settings/username/check"

    /** `POST /v3/settings/email` `{ email }` updates the address and clears its verification. */
    const val SettingsEmail = "settings/email"

    /** `POST /v3/settings/phone` `{ phone }` changes the phone number. */
    const val SettingsPhone = "settings/phone"

    // ── Notifications ────────────────────────────────────────────────────────────────────────────

    /** `GET /v3/notifications?cursor=&limit=` → `{ data:{ items, next_cursor, has_more } }` (marks unread→seen). */
    const val Notifications = "notifications"

    /** `POST /v3/notifications/:id/read` — transition one notification seen→read → `{ data:{ read } }`. */
    fun notificationRead(id: String) = "notifications/$id/read"

    /** `DELETE /v3/notifications/:id` — remove one notification group → `{ data:{ removed } }`. */
    fun notificationById(id: String) = "notifications/$id"

    // ── Stories (tray, create, view, delete, like) ──────────────────────────────────────────────

    /**
     * `GET /v3/stories` — flat array of ALL active (non-expired) stories across the platform, each
     * joined with its author. NO pagination/cursor. `POST /v3/stories` body `{ image_url?, image_id?,
     * caption? }` → `{ data:{ id } }` (takes a hosted URL/id, NOT bytes). `DELETE /v3/stories` body
     * `{ id }` removes the caller's own story.
     */
    const val Stories = "stories"

    /** `POST /v3/stories/views` body `{ id }` — log a (idempotent) story view. */
    const val StoriesViews = "stories/views"

    /** `GET /v3/stories/viewers?story_id=` — author-only list of viewers; `[]` for non-authors. */
    const val StoriesViewers = "stories/viewers"

    /** `POST` (like) / `DELETE` (unlike) `/v3/stories/:id/likes` → `{ data:{ liked } }`. */
    fun storyLikes(id: String) = "stories/$id/likes"

    // ── DMs (1:1 messaging) ──────────────────────────────────────────────────────────────────────

    /** `GET` (list conversations) / `POST` (send `{recipient_id, body, media?}`) `/v3/dms`. */
    const val Dms = "dms"

    /** `GET /v3/dms/:user_id` — message history with one peer (cursor-paginated). */
    fun dmThread(userId: String) = "dms/$userId"

    /** `POST /v3/dms/:user_id/read` — mark a DM conversation read → `{ data:{ read } }`. */
    fun dmRead(userId: String) = "dms/$userId/read"

    /** `GET /v3/dms/unread/count` → `{ data:{ unread } }`. */
    const val DmsUnreadCount = "dms/unread/count"

    // ── Messages (anon question send) ────────────────────────────────────────────────────────────
    // NOTE: `Messages` (= "messages", used for `POST /v3/messages` send AND `DELETE /v3/messages
    // { ids }`) and `postReplies(id)` are already declared above in the Posts/Messages sections —
    // reused here by the Messaging repo. Don't redeclare them.

    // ── Settings (account + preferences + mutes/reports) ────────────────────────────────────────

    /** `GET /v3/settings` → `{ data:{ user, preferences:{theme,safety,inbox,notifications,...}, links } }`. */
    const val Settings = "settings"

    /** `POST /v3/settings/preferences` body `{ section, value }` — whole-section blob replace. */
    const val SettingsPreferences = "settings/preferences"

    /** `POST /v3/settings/password` body `{ current_password, new_password }`. */
    const val SettingsPassword = "settings/password"

    /** `POST /v3/settings/account/delete` body `{ action:"deactivate"|"delete" }`. */
    const val SettingsAccountDelete = "settings/account/delete"

    /** `GET /v3/settings/blocked` — mute rows `{ id, target_user_id, target_username, … }`. */
    const val SettingsBlocked = "settings/blocked"

    /** `DELETE /v3/settings/blocked/:id` — lift a mute by ROW id (not user id). */
    fun settingsBlockedById(id: String) = "settings/blocked/$id"

    /** `POST /v3/mutes` body `{ target_user_id?|target_vuse?, action:"mute"|"unmute" }` → `{data:{muted}}`. */
    const val Mutes = "mutes"

    /** `POST /v3/reports` body `{ target_type, target_id, reason?, note? }` → `{data:{reported}}`. */
    const val Reports = "reports"

    // ── Devices (push-token registration + session/device management) ─────────────────────────────

    /**
     * `GET /v3/devices` — list the caller's device/session rows (most-recent first). `POST /v3/devices`
     * body `{ push_token?, platform?, os_version?, device_model?, device_manufacturer?, app_version? }`
     * — UPSERTS the device tied to the caller's current session (`sid`), bumping `last_seen_at`; this is
     * the push-token registration path. → `{ data:{ ok:true } }`.
     */
    const val Devices = "devices"

    /** `DELETE /v3/devices/:id` — revoke one device row (and its refresh-token session). */
    fun deviceById(id: String) = "devices/$id"

    // ── Subscriptions (onvo Plus) ────────────────────────────────────────────────────────────────

    const val SubscriptionsMe = "subscriptions/me"
    const val SubscriptionsPortal = "subscriptions/portal"
    const val SubscriptionsApple = "subscriptions/apple"

    // ── Notifications mute ───────────────────────────────────────────────────────────────────────

    const val NotificationsMute = "notifications/mute"

    // ── Uploads ──────────────────────────────────────────────────────────────────────────────────

    const val UploadsPermit = "uploads/permit"

    fun uploadStatus(id: String) = "uploads/status/$id"
}
