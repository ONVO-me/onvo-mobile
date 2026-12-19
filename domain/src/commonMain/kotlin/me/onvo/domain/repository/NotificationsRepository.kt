package me.onvo.domain.repository

import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.common.PageCursor
import me.onvo.domain.common.PagedResult
import me.onvo.domain.feature.notifications.AppNotification

enum class NotificationFilter { All, Replies, Likes, Follows }

interface NotificationsRepository {
    suspend fun fetch(
        cursor: PageCursor,
        filter: NotificationFilter = NotificationFilter.All,
    ): AppResult<PagedResult<AppNotification>, AppError>

    suspend fun markRead(id: String): EmptyResult<AppError>

    suspend fun markRead(id: String, expectedUpdatedAt: String): EmptyResult<AppError> = markRead(id)

    suspend fun remove(id: String): EmptyResult<AppError>

    suspend fun muteSource(postId: String): EmptyResult<AppError>

    suspend fun muteSource(postId: String, unmute: Boolean): EmptyResult<AppError> = muteSource(postId)
}

/** Persists FCM/APNs token and device metadata to `POST /v3/devices`. */
interface DeviceTokenRepository {
    suspend fun registerPushToken(
        token: String?,
        platform: String,
    ): me.onvo.core.result.EmptyResult<AppError>

    suspend fun registerDevice(
        token: String?,
        platform: String,
        osVersion: String? = null,
        deviceModel: String? = null,
        deviceManufacturer: String? = null,
        deviceId: String? = null,
        appVersion: String? = null,
    ): EmptyResult<AppError> = registerPushToken(token, platform)
}
