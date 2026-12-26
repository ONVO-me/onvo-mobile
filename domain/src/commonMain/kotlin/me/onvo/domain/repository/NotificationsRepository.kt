package me.onvo.domain.repository

import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.common.PageCursor
import me.onvo.domain.common.PagedResult
import me.onvo.domain.feature.notifications.AppNotification

enum class NotificationFilter { All, Replies, Likes, Follows }

interface NotificationsRepository {
    suspend fun fetch(cursor: PageCursor, filter: NotificationFilter = NotificationFilter.All): AppResult<PagedResult<AppNotification>, AppError>

    suspend fun markRead(id: String): EmptyResult<AppError>

    suspend fun markRead(id: String, expectedUpdatedAt: String): EmptyResult<AppError> = markRead(id)

    suspend fun remove(id: String): EmptyResult<AppError>

    suspend fun muteSource(postId: String): EmptyResult<AppError>
}

/** Persists FCM/APNs token to the backend. */
interface DeviceTokenRepository {
    suspend fun registerPushToken(
        token: String?,
        platform: String,
    ): me.onvo.core.result.EmptyResult<AppError>
}
