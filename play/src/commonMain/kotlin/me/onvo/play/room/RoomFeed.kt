package me.onvo.play.room

import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.decrementAndFetch
import kotlin.concurrent.atomics.incrementAndFetch
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import me.onvo.play.contract.RoomEvent

/**
 * What a room has to tell, on its way to the one reader of `RoomLink.events`.
 *
 * Everything keeps its order. Only signals are limited: they may get lost anyway, and sixteen
 * moving players would otherwise fill the memory while a reader is held up.
 */
@OptIn(ExperimentalAtomicApi::class)
internal class RoomFeed {
    private val channel = Channel<RoomEvent>(Channel.UNLIMITED)
    private val waiting = AtomicInt(0)

    val events: Flow<RoomEvent> =
        flow {
            try {
                while (true) {
                    val event = channel.receiveCatching().getOrNull() ?: break
                    waiting.decrementAndFetch()
                    emit(event)
                }
            } finally {
                // The reader is gone, so nothing has to be kept for it.
                channel.cancel()
            }
        }

    fun send(event: RoomEvent) {
        if (event is RoomEvent.Signal && waiting.load() >= MAX_WAITING) return
        waiting.incrementAndFetch()
        channel.trySend(event)
    }

    /** What is waiting can still be read. Nothing follows it. */
    fun finish() {
        channel.close()
    }

    companion object {
        const val MAX_WAITING = 1024
    }
}
