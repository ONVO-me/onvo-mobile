package me.onvo.data.rooms

import kotlin.concurrent.Volatile
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Slows down everybody who asks about rooms after the service answered "too often". */
internal class RoomPace(
    private val now: () -> Long,
) {
    @Volatile
    private var pause: Duration = Duration.ZERO

    @Volatile
    private var until: Long = Long.MIN_VALUE

    val isOpen: Boolean get() = now() >= until

    /** How long the rest still takes. */
    val rest: Duration get() = if (isOpen) Duration.ZERO else (until - now()).milliseconds

    fun refused(atLeast: Duration? = null) {
        pause = minOf(LONGEST, maxOf(STEP, pause) * 2)
        until = now() + maxOf(pause, minOf(atLeast ?: Duration.ZERO, LONGEST)).inWholeMilliseconds
    }

    fun answered() {
        pause = Duration.ZERO
        until = Long.MIN_VALUE
    }

    companion object {
        val STEP = 8.seconds
        val LONGEST = 60.seconds
    }
}

/**
 * Asks for things again and again, but only for as long as somebody looks at them. Everything
 * that is looked at is asked for together.
 *
 * @param age milliseconds since the last answer about a thing, null when there was none.
 */
internal class Watch<K : Any>(
    private val scope: CoroutineScope,
    private val every: Duration,
    private val pace: RoomPace,
    private val age: (K) -> Long?,
    private val load: suspend (Set<K>) -> Unit,
) {
    private val lock = Mutex()
    private val watchers = HashMap<K, Int>()
    private val arrivals = Channel<Unit>(Channel.CONFLATED)
    private var job: Job? = null

    /** The same flow, and [key] is kept fresh while somebody collects it. */
    fun <T> keepFresh(
        key: K,
        values: Flow<T>,
    ): Flow<T> = flow {
        begin(key)
        try {
            relay(values)
        } finally {
            withContext(NonCancellable) { end(key) }
        }
    }

    private suspend fun <T> FlowCollector<T>.relay(values: Flow<T>) = values.collect { emit(it) }

    private suspend fun begin(key: K) = lock.withLock {
        watchers[key] = (watchers[key] ?: 0) + 1
        if (job?.isActive != true) job = scope.launch { run() }
        arrivals.trySend(Unit)
        Unit
    }

    private suspend fun end(key: K) = lock.withLock {
        val left = (watchers[key] ?: 1) - 1
        if (left > 0) watchers[key] = left else watchers.remove(key)
        if (watchers.isEmpty()) {
            job?.cancel()
            job = null
        }
    }

    private suspend fun run() {
        while (currentCoroutineContext().isActive) {
            // Cards of one screen appear within some milliseconds and travel together.
            delay(GATHERING)
            val keys = lock.withLock { watchers.keys.toSet() }
            val isDue = keys.any { key -> age(key).let { it == null || it >= every.inWholeMilliseconds } }
            // What is on screen can wait for its turn. A first look can not.
            val due = keys.filter { key -> age(key).let { it == null || (isDue && pace.isOpen && it >= every.inWholeMilliseconds / 2) } }
            if (due.isNotEmpty()) load(due.toSet())
            val next = keys.minOfOrNull { key -> every - (age(key) ?: 0).milliseconds } ?: every
            withTimeoutOrNull(maxOf(next, pace.rest, SHORTEST)) { arrivals.receive() }
        }
    }

    private companion object {
        val GATHERING = 25.milliseconds
        val SHORTEST = 500.milliseconds
    }
}
