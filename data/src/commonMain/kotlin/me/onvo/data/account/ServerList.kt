package me.onvo.data.account

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import me.onvo.core.error.AppError
import me.onvo.core.error.isNotFound
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.result.map
import me.onvo.core.state.LoadState
import me.onvo.core.state.begin
import me.onvo.core.state.finish
import me.onvo.core.state.value

/** A short list of the account that comes at once. A row leaves at once and comes back when the server refuses. */
internal class ServerList<T : Any>(
    private val id: (T) -> String,
    private val read: suspend () -> AppResult<List<T>, AppError>,
) {
    /** Answers to questions from before the last change are not shown, so every change counts [revision] up. */
    private data class Memory<T>(
        val state: LoadState<List<T>> = LoadState.Idle,
        val revision: Int = 0,
    ) {
        fun changed(state: LoadState<List<T>>) = Memory(state, revision + 1)
    }

    private val memory = MutableStateFlow(Memory<T>())
    val state: StateFlow<LoadState<List<T>>> = memory.view { it.state }
    val rows: List<T>? get() = memory.value.state.value

    suspend fun load(): AppResult<List<T>, AppError> {
        val asked = memory.value.revision
        memory.update { it.copy(state = it.state.begin()) }
        val result = read()
        memory.update { if (it.revision == asked) it.copy(state = it.state.finish(result)) else it }
        return result
    }

    /** Changes a list that is known. */
    fun edit(change: (List<T>) -> List<T>) = memory.update { now ->
        now.state.value?.let { now.changed(LoadState.Loaded(change(it))) } ?: now
    }

    fun show(rows: List<T>) = memory.update { it.changed(LoadState.Loaded(rows)) }

    fun clear() = memory.update { it.changed(LoadState.Idle) }

    /** What is gone on the server already counts as removed: another device was faster. */
    suspend fun remove(
        row: String,
        send: suspend () -> EmptyResult<AppError>,
    ): EmptyResult<AppError> {
        val before = rows.orEmpty()
        val place = before.indexOfFirst { id(it) == row }
        edit { rows -> rows.filter { id(it) != row } }
        val result = send()
        if (result is AppResult.Failure && !result.error.isNotFound) {
            if (place >= 0) {
                edit { rows ->
                    if (rows.any { id(it) == row }) rows else rows.toMutableList().apply { add(place.coerceAtMost(size), before[place]) }
                }
            }
            return result
        }
        // A list that was read in the meantime can still have it.
        edit { rows -> rows.filter { id(it) != row } }
        return AppResult.success(Unit)
    }
}

internal fun AppResult<*, AppError>.done(): EmptyResult<AppError> = map { }
