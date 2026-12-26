package me.onvo.domain.games

import me.onvo.core.error.isNotFound
import me.onvo.core.state.LoadState

/** What is known about something a card points at. "Not there" is an answer, not a failure. */
sealed interface Lookup<out T> {
    data object Loading : Lookup<Nothing>

    data object Failed : Lookup<Nothing>

    data object Missing : Lookup<Nothing>

    data class Ready<out T>(
        val value: T,
    ) : Lookup<T>
}

val <T> Lookup<T>.value: T? get() = (this as? Lookup.Ready)?.value

inline fun <T, R> Lookup<T>.map(change: (T) -> R): Lookup<R> = when (this) {
    is Lookup.Ready -> Lookup.Ready(change(value))
    Lookup.Loading -> Lookup.Loading
    Lookup.Failed -> Lookup.Failed
    Lookup.Missing -> Lookup.Missing
}

/** The same in the words of a card, where "not found" is an answer. */
val <T> LoadState<T>.lookup: Lookup<T>
    get() =
        when (this) {
            LoadState.Idle, LoadState.Loading -> Lookup.Loading
            is LoadState.Loaded -> Lookup.Ready(content)
            is LoadState.Failed -> if (problem.isNotFound) Lookup.Missing else Lookup.Failed
        }
