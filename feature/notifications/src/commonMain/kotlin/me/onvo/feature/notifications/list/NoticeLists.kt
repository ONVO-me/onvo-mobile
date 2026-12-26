package me.onvo.feature.notifications.list

import kotlinx.coroutines.CoroutineScope
import me.onvo.core.error.AppError
import me.onvo.core.paging.PagedList
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.notifications.AppNotification
import me.onvo.domain.notifications.AppNotification.State
import me.onvo.domain.notifications.NotificationChange
import me.onvo.domain.notifications.NotificationFilter
import me.onvo.domain.notifications.NotificationsRepository

/** One list for each chip. A change shows at once in all of them, and a failed one takes it back. */
internal class NoticeLists(
    private val notices: NotificationsRepository,
    private val scope: CoroutineScope,
) {
    private val lists = mutableMapOf<NotificationFilter, PagedList<AppNotification>>()

    operator fun get(filter: NotificationFilter): PagedList<AppNotification> =
        lists.getOrPut(filter) { PagedList(scope, notices.pages(filter)) { it.id } }

    suspend fun markRead(id: String): EmptyResult<AppError> = replacing(id, holding(id)) { notices.read(id) }

    suspend fun markAllRead(): EmptyResult<AppError> {
        val before = lists.values.map { list -> list to list.items.filter { it.state != State.Read } }
        for ((list, rows) in before) rows.forEach { list.replace(it.copy(state = State.Read)) }
        val answer = notices.readAll()
        if (answer is AppResult.Failure) for ((list, rows) in before) rows.forEach { row -> list.update(row.id) { row } }
        return answer
    }

    /** Confirmed changes, also the ones that another screen made. */
    fun apply(change: NotificationChange) {
        when (change) {
            is NotificationChange.Read -> lists.values.forEach { list -> list.update(change.id) { it.copy(state = State.Read) } }
            NotificationChange.AllRead ->
                lists.values.forEach { list ->
                    list.items.filter { it.state != State.Read }.forEach { list.replace(it.copy(state = State.Read)) }
                }
            is NotificationChange.Removed -> holding(change.id).forEach { it.remove(change.id) }
        }
    }

    private fun holding(id: String) = lists.values.filter { list -> list.items.any { it.id == id } }

    /** One request inside the pending change of every list, so that they all share its end. */
    private suspend fun replacing(
        id: String,
        lists: List<PagedList<AppNotification>>,
        send: suspend () -> EmptyResult<AppError>,
    ): EmptyResult<AppError> {
        val list = lists.firstOrNull() ?: return send()
        val row = list.items.firstOrNull { it.id == id } ?: return replacing(id, lists.drop(1), send)
        return list.replace(row.copy(state = State.Read)) { replacing(id, lists.drop(1), send) }
    }
}
