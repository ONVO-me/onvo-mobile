package me.onvo.platform.system

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Which way the screen of a phone may turn. */
enum class Turning {
    /** Upright. The app is used with one hand. */
    Upright,

    /** Follows the phone: videos, pictures and games for both ways. */
    Free,

    /** Always wide, whichever way the phone is held. */
    Landscape,
}

/**
 * Phones stay upright, except where something asks for more. Tablets always turn. The activity
 * follows [current], so nobody sets the orientation of the activity directly.
 *
 * ```kotlin
 * DisposableEffect(Unit) {
 *     val request = ScreenTurning.request(Turning.Free)
 *     onDispose { request.close() }
 * }
 * ```
 */
object ScreenTurning {
    private val requests = MutableStateFlow(emptyList<Request>())
    private val state = MutableStateFlow(Turning.Upright)
    val current: StateFlow<Turning> = state.asStateFlow()

    /** The newest request counts until it is closed. Call it on the main thread. */
    fun request(turning: Turning): AutoCloseable = Request(turning).also { request -> change { it + request } }

    private fun change(edit: (List<Request>) -> List<Request>) {
        requests.update(edit)
        state.value = requests.value.lastOrNull()?.turning ?: Turning.Upright
    }

    private class Request(
        val turning: Turning,
    ) : AutoCloseable {
        override fun close() = change { all -> all.filterNot { it === this } }
    }
}
