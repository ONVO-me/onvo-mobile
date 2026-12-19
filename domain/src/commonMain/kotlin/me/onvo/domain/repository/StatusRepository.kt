package me.onvo.domain.repository

import kotlinx.coroutines.flow.StateFlow
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult

/** Thin authenticated user payload returned by `GET /v3/auth/status`. */
data class StatusUser(
    val id: String,
    val username: String? = null,
    val displayName: String? = null,
    val avatarUrl: String? = null,
    val isVerified: Boolean = false,
    val emailVerified: Boolean = false,
    val plusActive: Boolean = false,
)

/** Unread and inbox counts returned by `GET /v3/auth/status`. */
data class StatusCounts(
    val unreadNotifications: Int = 0,
    val pendingFollowRequests: Int? = null,
    val unreadMessages: Int = 0,
    val pendingInbox: Int? = null,
    val archived: Int? = null,
    val sent: Int? = null,
) {
    val notificationBadge: Int
        get() = unreadNotifications + (pendingFollowRequests ?: 0)

    val inboxBadge: Int
        get() = pendingInbox ?: unreadMessages
}

/** Server-driven webview modal shown once per `id` and acked via `POST /v3/webviews/{id}/seen`. */
data class WebModal(
    val id: String,
    val url: String,
    val title: String? = null,
    val showHeader: Boolean? = null,
    val manualClose: Boolean? = null,
    val showCloseAfter: Int? = null,
)

/** Server-driven native alert dialog shown once per `id` and acked via `POST /v3/dialogs/{id}/seen`. */
data class AppDialog(
    val id: String,
    val title: String? = null,
    val body: String? = null,
    val buttonLabel: String? = null,
    val buttonUrl: String? = null,
    val dismissible: Boolean? = null,
)

/** App-shell status snapshot from `GET /v3/auth/status`. */
data class AppStatus(
    val user: StatusUser,
    val counts: StatusCounts = StatusCounts(),
    val vuse: String = "",
    val guestAvatarUrl: String? = null,
    val webModal: WebModal? = null,
    val dialog: AppDialog? = null,
)

/** Owns the live `GET /v3/auth/status` snapshot, optimistic badge updates, and server-driven modal acks. */
interface StatusRepository {
    val status: StateFlow<AppStatus?>

    suspend fun refresh(): AppResult<AppStatus, AppError>

    fun markNotificationsSeen()

    fun markInboxAnswered()

    fun updateRequestCount(n: Int)

    suspend fun markWebviewSeen(id: String): EmptyResult<AppError>

    suspend fun markDialogSeen(id: String): EmptyResult<AppError>

    suspend fun resendVerificationEmail(): EmptyResult<AppError>

    fun clear()
}
