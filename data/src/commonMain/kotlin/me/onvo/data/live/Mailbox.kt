package me.onvo.data.live

import kotlin.time.Duration
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import me.onvo.domain.live.AccountTopics

/**
 * Holds what a listener has not read yet, merged into one value.
 *
 * A listener that is busy loading gets everything that happened meanwhile as one update, so a
 * burst of events never becomes a burst of requests.
 */
internal class Mailbox(
    private val topics: AccountTopics,
) {
    private val pending = MutableStateFlow(AccountTopics(0))

    fun post(changed: AccountTopics) {
        val part = changed and topics
        if (!part.isEmpty) pending.update { it + part }
    }

    fun clear() {
        pending.value = AccountTopics(0)
    }

    /** Hands out the content, neither piece by piece nor too often. */
    fun updates(
        collect: Duration,
        gap: Duration,
    ): Flow<AccountTopics> = flow {
        while (true) {
            pending.first { !it.isEmpty }
            delay(collect)
            val news = pending.getAndUpdate { AccountTopics(0) }
            if (news.isEmpty) continue
            emit(news)
            delay(gap)
        }
    }
}
