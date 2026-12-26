package me.onvo.core.state

import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult

/** What a screen knows about one value it loads. */
sealed interface LoadState<out T> {
    data object Idle : LoadState<Nothing>

    data object Loading : LoadState<Nothing>

    data class Loaded<out T>(
        val content: T,
    ) : LoadState<T>

    data class Failed(
        val problem: AppError,
    ) : LoadState<Nothing>
}

val <T> LoadState<T>.value: T? get() = (this as? LoadState.Loaded)?.content
val LoadState<*>.error: AppError? get() = (this as? LoadState.Failed)?.problem
val LoadState<*>.isLoading: Boolean get() = this is LoadState.Loading

/** The state for a request that starts now. A value on screen stays there while it is refreshed. */
fun <T> LoadState<T>.begin(): LoadState<T> = if (this is LoadState.Loaded) this else LoadState.Loading

/** The state after a request. A failed refresh keeps the last value. */
fun <T> LoadState<T>.finish(result: AppResult<T, AppError>): LoadState<T> = when (result) {
    is AppResult.Success -> LoadState.Loaded(result.value)
    is AppResult.Failure -> if (this is LoadState.Loaded) this else LoadState.Failed(result.error)
}
