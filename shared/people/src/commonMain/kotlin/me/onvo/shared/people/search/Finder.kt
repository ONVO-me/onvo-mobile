package me.onvo.shared.people.search

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.state.Debouncer
import me.onvo.domain.people.PeopleSearch

data class FinderState<T>(
    /** What is searched for, without spaces and @ around it. Empty while nobody searches. */
    val query: String = "",
    /** The last answer. Null before the first one, and after a failure. */
    val results: ImmutableList<T>? = null,
    /** The results belong to an older text. */
    val isSearching: Boolean = false,
    val error: AppError? = null,
)

/**
 * A search while somebody types. It waits for a pause, keeps the last results until the next ones
 * are there, and never shows the answer to an older text.
 */
class Finder<T>(
    scope: CoroutineScope,
    pause: Duration = 250.milliseconds,
    /** The server refuses shorter texts, so nothing is asked and nothing is found. */
    private val shortest: Int = 1,
    private val none: ImmutableList<T>,
    private val search: suspend (query: String) -> AppResult<ImmutableList<T>, AppError>,
) {
    private val shown = MutableStateFlow(FinderState<T>())
    val state: StateFlow<FinderState<T>> = shown.asStateFlow()
    private val waiting = Debouncer(scope, pause)

    fun typed(text: String) {
        val next = PeopleSearch.query(text)
        if (next == shown.value.query) return
        ask(next)
    }

    /** Asks again for the same text. */
    fun retry() = ask(shown.value.query)

    private fun ask(query: String) {
        if (query.length < shortest) {
            waiting.cancel()
            shown.value = FinderState(query, results = if (query.isEmpty()) null else none)
            return
        }
        shown.update { it.copy(query = query, isSearching = true, error = null) }
        waiting {
            val answer = search(query)
            shown.update { state ->
                when {
                    state.query != query -> state
                    answer is AppResult.Success -> FinderState(query, answer.value)
                    answer is AppResult.Failure -> FinderState(query, error = answer.error)
                    else -> state
                }
            }
        }
    }
}
