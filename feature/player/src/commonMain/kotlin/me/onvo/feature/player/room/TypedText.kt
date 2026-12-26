package me.onvo.feature.player.room

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue

/**
 * The text of a field while somebody types. The state of the player comes back a frame later, and
 * a keyboard loses letters when the field waits for it.
 */
@Stable
internal class TypedText(
    initial: String,
    private val send: (String) -> Unit,
) {
    var text by mutableStateOf(initial)
        private set

    /** What the state knows. Anything else that arrives was changed from outside. */
    private val sent = ArrayDeque(listOf(initial))

    fun type(next: String) {
        text = next
        sent += next
        send(next)
    }

    /** The words went out. The state learns it by itself. */
    fun clear() {
        text = ""
        sent += ""
    }

    fun receive(known: String) {
        val index = sent.lastIndexOf(known)
        if (index < 0) {
            text = known
            sent.clear()
            sent += known
        } else {
            repeat(index) { sent.removeFirst() }
        }
    }
}

@Composable
internal fun rememberTyped(
    known: String,
    onChange: (String) -> Unit,
): TypedText {
    val change by rememberUpdatedState(onChange)
    val typed = remember { TypedText(known) { change(it) } }
    // Written here and not in an effect, so that no frame shows the old words.
    remember(known) { typed.receive(known) }
    return typed
}
