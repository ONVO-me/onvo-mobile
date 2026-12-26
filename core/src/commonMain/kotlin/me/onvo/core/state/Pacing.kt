package me.onvo.core.state

import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Waits for a pause before it does the newest thing it was asked for, such as a search while
 * somebody types. Work that was still waiting or running for an older call is cancelled.
 */
class Debouncer(
    private val scope: CoroutineScope,
    private val wait: Duration = 300.milliseconds,
) {
    private var job: Job? = null

    operator fun invoke(work: suspend () -> Unit) {
        job?.cancel()
        job =
            scope.launch {
                delay(wait)
                work()
            }
    }

    fun cancel() {
        job?.cancel()
        job = null
    }
}

/** Growing pauses between attempts, spread out so that many devices do not return together. */
class Backoff(
    private val first: Duration = 2.seconds,
    private val longest: Duration = 60.seconds,
    private val chance: () -> Double = { Random.nextDouble() },
) {
    var failures = 0
        private set

    /** [atLeast] is what the server asked for with `Retry-After`. */
    fun next(atLeast: Duration? = null): Duration {
        val steps = 1 shl failures.coerceAtMost(5)
        failures += 1
        val chance = chance()
        val spread = minOf(first * steps, longest) * (0.7 + 0.6 * chance)
        return maxOf(spread, atLeast ?: Duration.ZERO) + 200.milliseconds * chance
    }

    fun reset() {
        failures = 0
    }
}
