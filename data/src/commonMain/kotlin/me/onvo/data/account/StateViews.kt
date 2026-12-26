package me.onvo.data.account

import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.StateFlow

/** A part of a state. Its value is right at once, without a coroutine that carries it over. */
@OptIn(ExperimentalForInheritanceCoroutinesApi::class)
private class StateView<S, T>(
    private val source: StateFlow<S>,
    private val part: (S) -> T,
) : StateFlow<T> {
    override val value: T get() = part(source.value)
    override val replayCache: List<T> get() = listOf(value)

    override suspend fun collect(collector: FlowCollector<T>): Nothing {
        var last: Any? = NOTHING
        source.collect { state ->
            val next = part(state)
            if (next != last) {
                last = next
                collector.emit(next)
            }
        }
    }

    private companion object {
        val NOTHING = Any()
    }
}

internal fun <S, T> StateFlow<S>.view(part: (S) -> T): StateFlow<T> = StateView(this, part)
