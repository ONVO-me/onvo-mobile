package me.onvo.composeApp.shell

import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** One part of a state, always as new as the state itself. It needs no scope of its own. */
internal fun <T, R> StateFlow<T>.view(part: (T) -> R): StateFlow<R> = StateView(this, part)

@OptIn(ExperimentalForInheritanceCoroutinesApi::class)
private class StateView<T, R>(
    private val source: StateFlow<T>,
    private val part: (T) -> R,
) : StateFlow<R> {
    override val value: R get() = part(source.value)
    override val replayCache: List<R> get() = listOf(value)

    override suspend fun collect(collector: FlowCollector<R>): Nothing {
        source.map(part).distinctUntilChanged().collect(collector)
        error("A state never ends")
    }
}
