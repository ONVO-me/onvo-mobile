package me.onvo.data.games

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult

/**
 * Things a person switches back and forth, such as a like, a vote or a bookmark.
 *
 * The screen shows every tap at once. The server hears only of the state that is left after a
 * short pause, one request at a time, and nothing when that is what it already has. The API
 * allows 120 changes an hour, which quick fingers would use up otherwise.
 *
 * @param scope outlives the screens, so leaving one does not lose a change.
 */
class SettledChanges<K : Any, V>(
    private val scope: CoroutineScope,
    private val send: suspend (key: K, value: V) -> EmptyResult<AppError>,
    /** Every tap, and the last value that the server confirmed when a change was refused. */
    private val show: (key: K, value: V) -> Unit,
    /** Nothing is on its way any more. From now on the server is right again. */
    private val settled: (key: K, refusal: AppError?) -> Unit,
    private val pause: Duration = 300.milliseconds,
) {
    private class Change<V>(
        var confirmed: V,
        var wanted: V,
    ) {
        var taps = 0
        var work: Deferred<EmptyResult<AppError>>? = null
    }

    private val lock = Mutex()
    private val changes = HashMap<K, Change<V>>()

    /**
     * Returns when the last tap is stored or taken back.
     *
     * @param confirmed what the server has. Only asked when nothing is on its way.
     */
    suspend fun set(
        key: K,
        value: V,
        confirmed: () -> V,
    ): EmptyResult<AppError> {
        val work =
            lock.withLock {
                val change = changes.getOrPut(key) { confirmed().let { Change(it, it) } }
                change.wanted = value
                change.taps++
                show(key, value)
                change.work ?: scope.async { settle(key, change) }.also { change.work = it }
            }
        return unlessAccountChanged { work.await() }
    }

    /** The end of a login. Nothing of it may be sent any more. */
    suspend fun clear() = lock.withLock {
        changes.values.forEach { it.work?.cancel() }
        changes.clear()
    }

    private suspend fun settle(
        key: K,
        change: Change<V>,
    ): EmptyResult<AppError> {
        while (true) {
            val seen = quiet(change)
            val next =
                lock.withLock {
                    when {
                        change.taps != seen -> null
                        change.wanted == change.confirmed -> return done(key, null)
                        else -> Next(change.wanted)
                    }
                } ?: continue
            val answer = send(key, next.value)
            lock.withLock {
                if (answer is AppResult.Success) {
                    change.confirmed = next.value
                    if (change.taps == seen) return done(key, null)
                } else if (answer is AppResult.Failure && change.taps == seen) {
                    show(key, change.confirmed)
                    return done(key, answer.error)
                }
                // After another tap the answer is about a state nobody wants any more.
            }
        }
    }

    private fun done(
        key: K,
        refusal: AppError?,
    ): EmptyResult<AppError> {
        changes.remove(key)
        settled(key, refusal)
        return if (refusal == null) AppResult.success(Unit) else AppResult.failure(refusal)
    }

    private class Next<V>(
        val value: V,
    )

    /** Waits until nobody has tapped for a moment. */
    private suspend fun quiet(change: Change<V>): Int {
        while (true) {
            val seen = lock.withLock { change.taps }
            delay(pause)
            if (lock.withLock { change.taps } == seen) return seen
        }
    }
}
