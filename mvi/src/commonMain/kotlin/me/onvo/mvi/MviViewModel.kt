package me.onvo.mvi

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update

/**
 * One immutable [State] for the screen, [Intent]s from it, and [Effect]s that happen once:
 * open a screen, show a toast, play a haptic. The `XxxRoot` composable collects both.
 */
abstract class MviViewModel<State, Intent, Effect>(
    initial: State,
) : ViewModel() {
    private val current = MutableStateFlow(initial)
    val state: StateFlow<State> = current.asStateFlow()

    private val pending = Channel<Effect>(Channel.BUFFERED)
    val effects: Flow<Effect> = pending.receiveAsFlow()

    abstract fun onIntent(intent: Intent)

    protected fun update(change: State.() -> State) = current.update(change)

    protected fun send(effect: Effect) {
        pending.trySend(effect)
    }
}
