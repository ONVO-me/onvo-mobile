package me.onvo.domain.notifications

import kotlinx.coroutines.flow.SharedFlow
import me.onvo.core.error.AppError
import me.onvo.core.paging.PageSource
import me.onvo.core.result.EmptyResult

/**
 * The server takes few calls for all of these together, so nothing here may be polled. Calls wait
 * for their turn by themselves. The number at the bell is in `AccountBadges`.
 */
interface NotificationsRepository {
    /**
     * Reading a page marks its rows as seen on the server. `state` still tells how each one was
     * before.
     */
    fun pages(filter: NotificationFilter = NotificationFilter.All): PageSource<AppNotification>

    suspend fun read(id: String): EmptyResult<AppError>

    suspend fun readAll(): EmptyResult<AppError>

    suspend fun remove(id: String): EmptyResult<AppError>

    /** Stops notifications about one post, message or story: `targetId` of the row. */
    suspend fun setMuted(
        targetId: String,
        muted: Boolean,
    ): EmptyResult<AppError>

    /** Confirmed changes, so that the lists of every filter follow. */
    val changes: SharedFlow<NotificationChange>
}

sealed interface NotificationChange {
    data class Read(
        val id: String,
    ) : NotificationChange

    data object AllRead : NotificationChange

    data class Removed(
        val id: String,
    ) : NotificationChange
}
