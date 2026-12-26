package me.onvo.data.session

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.session.SessionGeneration

/**
 * Runs a request inside work that outlives a login. The API cancels whoever asks when the account
 * changes, which would end that work for good. Here it only costs the one request: null.
 */
internal suspend fun <T> untilAccountChanges(request: suspend () -> AppResult<T, AppError>): AppResult<T, AppError>? {
    val login = SessionGeneration.current
    val answer =
        try {
            request()
        } catch (_: CancellationException) {
            currentCoroutineContext().ensureActive()
            null
        }
    return answer.takeIf { login == SessionGeneration.current }
}

/**
 * For work of several steps. A step after a pause would otherwise go out with the token of the next
 * account.
 */
internal fun ensureSameAccount(login: Long) {
    if (login != SessionGeneration.current) throw CancellationException("Account changed")
}

/**
 * Whoever asked is cancelled when the account changes before the answer is used. The client looks
 * when the answer begins, and this looks again after it was read.
 */
internal suspend fun <T> forThisAccount(request: suspend () -> T): T {
    val login = SessionGeneration.current
    return request().also { ensureSameAccount(login) }
}

/** A number for a body that takes one, or an answer that says why nothing was sent. */
internal inline fun <T> withNumber(
    id: String,
    send: (Long) -> AppResult<T, AppError>,
): AppResult<T, AppError> = id.toLongOrNull()?.let(send) ?: AppResult.failure(AppError.Local.NotFound(id))
