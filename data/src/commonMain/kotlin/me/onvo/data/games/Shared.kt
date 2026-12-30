package me.onvo.data.games

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult

/** One request for everybody who asks for the same thing at the same time. */
class Shared<K : Any, T>(
    private val scope: CoroutineScope,
) {
    private val lock = Mutex()
    private val running = HashMap<K, Deferred<AppResult<T, AppError>>>()

    suspend fun run(
        key: K,
        work: suspend () -> AppResult<T, AppError>,
    ): AppResult<T, AppError> {
        val job =
            lock.withLock {
                running[key] ?: run {
                    lateinit var created: Deferred<AppResult<T, AppError>>
                    created =
                        scope.async(start = CoroutineStart.LAZY) {
                            try {
                                work()
                            } finally {
                                withContext(NonCancellable) {
                                    lock.withLock {
                                        if (running[key] === created) running.remove(key)
                                    }
                                }
                            }
                        }
                    running[key] = created
                    created
                }
            }
        return unlessAccountChanged { job.await() }
    }

    suspend fun isRunning(key: K): Boolean = lock.withLock { key in running }

    /** The end of a login: nobody gets the answers that are still on their way. */
    suspend fun clear() = lock.withLock {
        running.values.forEach { it.cancel() }
        running.clear()
    }
}

/**
 * A change of the account cancels its requests. Whoever waits for one of them was not cancelled,
 * so for them it is an answer that did not come.
 */
internal suspend fun <T> unlessAccountChanged(work: suspend () -> AppResult<T, AppError>): AppResult<T, AppError> = try {
    work()
} catch (cancelled: CancellationException) {
    currentCoroutineContext().ensureActive()
    AppResult.failure(AppError.Unknown(cancelled))
}
