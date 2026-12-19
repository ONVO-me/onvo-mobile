package me.onvo.data.auth

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// ---------------------------------------------------------------------------------------------
// onvo-new-api (`/v3`) auth DTOs — the request/response shapes the migrated [AuthRepositoryImpl]
// uses. (The legacy v2 auth DTOs were removed once every repository migrated off `api.onvo.me`.)
// ---------------------------------------------------------------------------------------------

/** `POST /v3/auth/login` body: `{ identifier, password }`. */
@Serializable
internal data class LoginBody(
    val identifier: String,
    val password: String,
)

/**
 * `POST /v3/auth/register` body. `username` must match `^[a-zA-Z0-9_]{2,30}$`, `password` 8..256.
 * `display_name` optional.
 */
@Serializable
internal data class RegisterBody(
    val username: String,
    val email: String,
    val password: String,
    @SerialName("display_name") val displayName: String? = null,
)

/** `POST /v3/auth/refresh` body: `{ refresh_token }`. */
@Serializable
internal data class RefreshBody(
    @SerialName("refresh_token") val refreshToken: String,
)

/** `POST /v3/auth/logout` body: `{ all_devices? }`. */
@Serializable
internal data class LogoutBody(
    @SerialName("all_devices") val allDevices: Boolean? = null,
)

/** `POST /v3/auth/exists` and `/reset/request` body: `{ identifier }`. */
@Serializable
internal data class IdentifierBody(
    val identifier: String,
)

/** `POST /v3/auth/reset/submit` body: `{ identifier, code, new_password }`. */
@Serializable
internal data class ResetSubmitBody(
    val identifier: String,
    val code: String,
    @SerialName("new_password") val newPassword: String,
)

/** `POST /v3/auth/password/change` body: `{ current_password, new_password }`. */
@Serializable
internal data class ChangePasswordBody(
    @SerialName("current_password") val currentPassword: String,
    @SerialName("new_password") val newPassword: String,
)

/**
 * onvo-new-api `TokenPair` — the `data` payload of login/register/refresh. NOTE: carries NO user
 * object; build a [me.onvo.domain.feature.profile.CurrentUser] by calling `GET /v3/auth/status`
 * after storing the tokens.
 */
@Serializable
internal data class TokenPairDto(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("token_type") val tokenType: String = "Bearer",
    @SerialName("expires_in") val expiresIn: Int = 0,
    val vuse: String = "",
)

/** `POST /v3/auth/token` anonymous guest token response. */
@Serializable
internal data class AnonTokenDto(
    val token: String = "",
    val vuse: String = "",
)

/** `GET /v3/auth/status` `data` payload. */
@Serializable
internal data class StatusV3Dto(
    val user: StatusUserV3Dto,
    val counts: StatusCountsV3Dto = StatusCountsV3Dto(),
    val vuse: String = "",
    @SerialName("guest_avatar_url") val guestAvatarUrl: String? = null,
    @SerialName("web_modal") val webModal: WebModalV3Dto? = null,
    val dialog: AppDialogV3Dto? = null,
)

@Serializable
internal data class WebModalV3Dto(
    val id: String = "",
    val url: String = "",
    val title: String? = null,
    @SerialName("show_header") val showHeader: Boolean? = null,
    @SerialName("manual_close") val manualClose: Boolean? = null,
    @SerialName("show_close_after") val showCloseAfter: Int? = null,
)

@Serializable
internal data class AppDialogV3Dto(
    val id: String = "",
    val title: String? = null,
    val body: String? = null,
    @SerialName("button_label") val buttonLabel: String? = null,
    @SerialName("button_url") val buttonUrl: String? = null,
    val dismissible: Boolean? = null,
)

@Serializable
internal data class StatusUserV3Dto(
    val id: String,
    val username: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("is_verified") val isVerified: Boolean = false,
    @SerialName("email_verified") val emailVerified: Boolean = false,
    @SerialName("plus_active") val plusActive: Boolean = false,
)

@Serializable
internal data class StatusCountsV3Dto(
    @SerialName("unread_notifications") val unreadNotifications: Int = 0,
    @SerialName("pending_follow_requests") val pendingFollowRequests: Int = 0,
    @SerialName("unread_messages") val unreadMessages: Int = 0,
    @SerialName("pending_inbox") val pendingInbox: Int? = null,
    val archived: Int? = null,
    val sent: Int? = null,
)

/** `POST /v3/auth/exists` `data` payload: `{ exists }`. */
@Serializable
internal data class ExistsDto(
    val exists: Boolean = false,
)

/** `GET /v3/auth/{provider}/url` `data` payload: `{ url }`. */
@Serializable
internal data class OAuthUrlDto(
    val url: String,
)

/** `POST /v3/auth/apple` body: `{ identity_token, user? }`. */
@Serializable
internal data class AppleSignInBody(
    @SerialName("identity_token") val identityToken: String,
    val user: AppleSignInUserBody? = null,
)

@Serializable
internal data class AppleSignInUserBody(
    val name: AppleSignInNameBody? = null,
)

@Serializable
internal data class AppleSignInNameBody(
    val firstName: String,
    val lastName: String,
)

/** Single-use token from the API callback, shared by Google and Twitter. */
@Serializable
internal data class OttExchangeBody(val ott: String)
