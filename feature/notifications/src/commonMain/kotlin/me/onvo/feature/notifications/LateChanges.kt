package me.onvo.feature.notifications

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.collections.immutable.PersistentSet
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Changes that wait until nobody wants to take them back, because the server can not undo them.
 * The rows are hidden at once. It lives as long as the app, so leaving the screen changes nothing,
 * and when the process ends early the row is simply still there.
 */
internal class LateChanges(
    private val scope: CoroutineScope,
    /** A little longer than the message with the button stays, also with TalkBack. */
    private val pause: Duration = 16.seconds,
) {
    private class Waiting(
        val send: suspend () -> Unit,
        val timer: Job,
    )

    private val waiting = mutableMapOf<String, Waiting>()
    private val hiddenRows = MutableStateFlow<PersistentSet<String>>(persistentSetOf())
    val hidden: StateFlow<PersistentSet<String>> = hiddenRows.asStateFlow()

    /** Only the last change can be taken back, so the ones before it go out now. */
    fun make(
        id: String,
        send: suspend () -> Unit,
    ) {
        waiting.keys.toList().forEach(::sendNow)
        hiddenRows.update { it.add(id) }
        waiting[id] =
            Waiting(
                send,
                scope.launch {
                    delay(pause)
                    sendNow(id)
                },
            )
    }

    /** False when it is on its way already. */
    fun undo(id: String): Boolean {
        val change = waiting.remove(id) ?: return false
        change.timer.cancel()
        hiddenRows.update { it.remove(id) }
        return true
    }

    /** Another person signed in. What the last one did not confirm is forgotten. */
    fun forget() {
        waiting.values.forEach { it.timer.cancel() }
        waiting.clear()
        hiddenRows.value = persistentSetOf()
    }

    private fun sendNow(id: String) {
        val change = waiting.remove(id) ?: return
        scope.launch {
            change.send()
            // The lists have taken the row out by now. A failed change brings it back.
            hiddenRows.update { it.remove(id) }
        }
        change.timer.cancel()
    }
}
