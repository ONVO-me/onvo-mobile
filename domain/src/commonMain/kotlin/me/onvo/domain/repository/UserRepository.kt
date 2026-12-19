package me.onvo.domain.repository

import kotlinx.coroutines.flow.Flow
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.common.PageCursor
import me.onvo.domain.common.PagedResult
import me.onvo.domain.feature.profile.CurrentUser
import me.onvo.domain.feature.profile.User

data class FollowState(val following: Boolean, val requested: Boolean = false)

enum class FollowerAction { Approve, Decline, Remove }

interface UserRepository {
    val currentUser: Flow<CurrentUser?>

    suspend fun fetchCurrentUser(): AppResult<CurrentUser, AppError>

    suspend fun fetchUser(
        id: String? = null,
        username: String? = null,
    ): AppResult<User, AppError>

    suspend fun follow(userId: String): AppResult<FollowState, AppError>

    suspend fun unfollow(userId: String): AppResult<FollowState, AppError>

    suspend fun fetchFollowRequests(cursor: PageCursor): AppResult<PagedResult<User>, AppError>

    suspend fun manageFollower(userId: String, action: FollowerAction): EmptyResult<AppError>

    suspend fun fetchFollowers(
        userId: String,
        cursor: PageCursor,
    ): AppResult<PagedResult<User>, AppError>

    suspend fun fetchFollowing(
        userId: String,
        cursor: PageCursor,
    ): AppResult<PagedResult<User>, AppError>

    /**
     * RN parity — `components/settings/ProfileModal.jsx#submitChange` POSTs
     * `/v2/settings/update_info` with `{ fullname?, firstname?, bio?, links?, image? }`.
     * `nickname` maps to RN `firstname`; `socialLinks` maps to `links: [{ type, url }]`;
     * `avatarUrl` maps to RN `image` (the CDN URL returned by the avatar upload) — RN sends it ONLY
     * when the avatar changed, so callers pass null when it didn't.
     */
    suspend fun updateProfile(
        fullName: String?,
        nickname: String?,
        bio: String?,
        socialLinks: List<SocialLinkInput>?,
        avatarUrl: String? = null,
    ): EmptyResult<AppError>

    suspend fun updateProfile(
        fullName: String?,
        nickname: String?,
        bio: String?,
        socialLinks: List<SocialLinkInput>?,
        avatarUrl: String? = null,
        country: String? = null,
        avatarUploadId: String?,
    ): EmptyResult<AppError> = updateProfile(fullName, nickname, bio, socialLinks, avatarUrl)

    suspend fun checkUsernameAvailable(username: String): AppResult<Boolean, AppError>

    suspend fun updateUsername(username: String): EmptyResult<AppError>

    /** RN parity — `components/settings/EditModal.jsx` POSTs `/v2/settings/update_email` `{ email }`. */
    suspend fun updateEmail(email: String): EmptyResult<AppError>

    /** RN parity — `components/settings/EditModal.jsx` POSTs `/v2/settings/update_phone` `{ phone }`. */
    suspend fun updatePhone(phone: String): EmptyResult<AppError>

    /**
     * Multipart-upload a new profile photo to `https://cdn.onvo.me/api/`
     * (RN parity: `utils/calls/users.js#uploadProfilePhoto`, posts `data=<bytes>` +
     * `upload=sub`). Returns the new public avatar URL.
     */
    suspend fun uploadProfilePhoto(localPath: String): AppResult<String, AppError>

    /**
     * RN parity — `screens/ID/Main.jsx:40` POSTs `https://api.onvo.me/v2/notify`
     * with body `{ user: <userId> }` to opt the current user into the "Account
     * Control feature ready" notification list. Fire-and-forget for the UI:
     * the row optimistically flips into "Notified" before the call returns.
     */
    suspend fun requestAccountControlNotify(): EmptyResult<AppError>
}

/**
 * Provider-typed social link row used by [UserRepository.updateProfile].
 *
 * `type` matches the RN `link.type` (e.g. "twitter", "instagram", "youtube", "website").
 * The UI exposes it as a free-form text field so users can register any new provider
 * the backend recognises; UI-side validation stays purely informational.
 */
data class SocialLinkInput(
    val type: String,
    val url: String,
    val title: String? = null,
)
