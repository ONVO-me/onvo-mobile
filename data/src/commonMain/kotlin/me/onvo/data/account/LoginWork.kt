package me.onvo.data.account

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.session.SessionGeneration

/**
 * Work for one login. It goes on when the screen that asked for it is gone, and stops when the
 * login ends.
 *
 * @param forget drops everything that belongs to the old login. Can be called twice.
 */
internal class LoginWork(
    private val scope: CoroutineScope,
    private val forget: () -> Unit,
) {
    private class Login(
        val generation: Long,
        val job: Job,
        val order: Mutex = Mutex(),
    )

    private val login = MutableStateFlow(begin())

    init {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            SessionGeneration.state.drop(1).collect { current() }
        }
    }

    private fun begin() = Login(SessionGeneration.current, SupervisorJob(scope.coroutineContext.job))

    /** The login changes on another thread. Whoever notices first cleans up. */
    private fun current(): Login {
        val known = login.value
        if (known.generation != SessionGeneration.current) end(known)
        return login.value
    }

    private fun end(old: Login) {
        old.job.cancel()
        forget()
        login.compareAndSet(old, begin())
    }

    fun end() = end(login.value)

    /** Call it before memory changes outside of [run] and [turn]. */
    fun check() {
        current()
    }

    suspend fun <T> run(work: suspend () -> AppResult<T, AppError>): AppResult<T, AppError> = run(current(), work)

    /** Runs after everything that was asked for before it. */
    suspend fun <T> turn(work: suspend () -> AppResult<T, AppError>): AppResult<T, AppError> {
        val login = current()
        return run(login) { login.order.withLock { work() } }
    }

    private suspend fun <T> run(
        login: Login,
        work: suspend () -> AppResult<T, AppError>,
    ): AppResult<T, AppError> {
        // Undispatched, so that turns stand in line in the order of the calls.
        val task = scope.async(login.job, CoroutineStart.UNDISPATCHED) { work() }
        return try {
            task.await()
        } catch (_: CancellationException) {
            currentCoroutineContext().ensureActive()
            // The login ended, not the caller.
            AppResult.failure(AppError.Auth.SessionExpired())
        }
    }
}
