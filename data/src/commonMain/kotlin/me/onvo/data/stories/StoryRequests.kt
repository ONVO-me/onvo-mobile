package me.onvo.data.stories

import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import me.onvo.core.error.AppError
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.data.session.ensureSameAccount
import me.onvo.domain.session.SessionGeneration

/**
 * The door in front of every story request.
 *
 * All story calls of one address share a budget of twenty in ten seconds, and a family can sit
 * behind one address. What a person taps goes out at once. Everything they did not ask for waits
 * its turn here.
 */
internal class StoryRequests(
    private val scope: CoroutineScope,
) {
    private data class Rest(
        val isOn: Boolean = false,
        val refusals: Int = 0,
    )

    private val free = Semaphore(QUIET)
    private val rest = MutableStateFlow(Rest())

    /** Views, the tray, and news for an open sheet. */
    suspend fun <T> quiet(ask: suspend () -> AppResult<T, AppError>): AppResult<T, AppError> {
        free.acquire()
        scope.launch {
            delay(WINDOW)
            free.release()
        }
        rest.first { !it.isOn }
        val answer = ask()
        if (answer.isRefused) rest() else rest.update { it.copy(refusals = 0) }
        return answer
    }

    /**
     * Something a person waits for. Too many requests are nobody's fault here, so it gets a second
     * chance before anybody hears of it.
     *
     * @param isFinal a refusal that waiting does not change.
     */
    suspend fun <T> tapped(
        isFinal: (AppError) -> Boolean = { false },
        ask: suspend () -> AppResult<T, AppError>,
    ): AppResult<T, AppError> {
        val login = SessionGeneration.current
        val answer = ask()
        if (!answer.isRefused || isFinal((answer as AppResult.Failure).error)) return answer
        rest()
        delay(WINDOW)
        ensureSameAccount(login)
        return ask()
    }

    private val AppResult<*, AppError>.isRefused: Boolean get() = (this as? AppResult.Failure)?.error?.status == 429

    private fun rest() {
        var isFirst = false
        rest.update {
            isFirst = !it.isOn
            if (isFirst) Rest(isOn = true, refusals = it.refusals + 1) else it
        }
        if (!isFirst) return
        scope.launch {
            delay(minOf(WINDOW * rest.value.refusals.coerceAtLeast(1), LONGEST_REST))
            rest.update { it.copy(isOn = false) }
        }
    }

    private companion object {
        const val QUIET = 8
        val WINDOW = 10.seconds
        val LONGEST_REST = 60.seconds
    }
}
