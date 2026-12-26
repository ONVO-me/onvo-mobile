package me.onvo.data.notifications

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.onvo.core.error.AppError
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.result.onSuccess
import me.onvo.data.api.Api
import me.onvo.data.api.ApiRequest
import me.onvo.data.api.jsonBody
import me.onvo.data.posts.patient
import me.onvo.data.session.withNumber
import me.onvo.domain.notifications.AppNotification
import me.onvo.domain.notifications.NotificationChange
import me.onvo.domain.notifications.NotificationFilter
import me.onvo.domain.notifications.NotificationsRepository

class NotificationsRepositoryImpl(
    private val api: Api,
) : NotificationsRepository {
    private val told = MutableSharedFlow<NotificationChange>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Ten calls in ten seconds are allowed for all of these together. */
    private val turn = Mutex()

    override val changes: SharedFlow<NotificationChange> = told.asSharedFlow()

    override fun pages(filter: NotificationFilter): PageSource<AppNotification> {
        val source =
            api.page({ cursor ->
                ApiRequest.get(
                    "notifications",
                    "cursor" to cursor,
                    "limit" to 30,
                    "filter" to filter.wire,
                    cached = cursor == null && filter == NotificationFilter.All,
                )
            }) { it.notification() }
        return PageSource.of(cached = { source.cached() }, load = { cursor -> queued { source.load(cursor) } })
    }

    override suspend fun read(id: String): EmptyResult<AppError> =
        queued { api.post("notifications/$id/read") }.onSuccess { told.tryEmit(NotificationChange.Read(id)) }

    override suspend fun readAll(): EmptyResult<AppError> =
        queued { api.post("notifications/read-all") }.onSuccess { told.tryEmit(NotificationChange.AllRead) }

    override suspend fun remove(id: String): EmptyResult<AppError> =
        queued { api.delete("notifications/$id") }.onSuccess { told.tryEmit(NotificationChange.Removed(id)) }

    override suspend fun setMuted(
        targetId: String,
        muted: Boolean,
    ): EmptyResult<AppError> = withNumber(targetId) { id ->
        queued { api.post("notifications/mute", jsonBody("target_id" to id, "action" to if (muted) "mute" else "unmute")) }
    }

    /** One after the other. Too many of them are nobody's fault, so a refused one gets a second chance. */
    private suspend fun <T> queued(ask: suspend () -> AppResult<T, AppError>): AppResult<T, AppError> = turn.withLock { patient(ask) }
}
