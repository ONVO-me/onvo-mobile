package me.onvo.presentation.feature.dms

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.result.onSuccess
import me.onvo.domain.repository.DirectMessagesRepository

/**
 * App-scoped store for the unread DM count, backed exclusively by `GET dms/unread/count`.
 *
 * Kept strictly separate from anonymous Q&A inbox counts so answering an inbox question never
 * decrements or corrupts the DM unread indicator (fixes the iOS `markInboxAnswered` coupling bug).
 */
class DirectMessagesUnreadStore(
    private val repository: DirectMessagesRepository,
    private val dispatchers: DispatcherProvider,
) {
    private val _unreadCount = MutableStateFlow(0)
    val unreadCount: StateFlow<Int> = _unreadCount.asStateFlow()

    suspend fun refresh() {
        try {
            withContext(dispatchers.io) { repository.unreadCount() }
                .onSuccess { count -> _unreadCount.value = count.coerceAtLeast(0) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Keep the last known count on transient network failure.
        }
    }

    fun setCount(count: Int) {
        _unreadCount.value = count.coerceAtLeast(0)
    }

    fun clear() {
        _unreadCount.value = 0
    }
}
