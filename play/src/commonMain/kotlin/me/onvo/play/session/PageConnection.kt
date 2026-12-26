package me.onvo.play.session

import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.launch

/**
 * Connects a document to the session, once it is loaded and its port works. This sends the first
 * view, which mounts the game. Close the connection before the document is replaced, reloaded or
 * destroyed, and when its process is gone.
 */
fun GameSession.connect(port: PagePort): PageConnection = PageConnection(this, port)

/** One page and its session, as long as the page lives. The room does not depend on it. */
class PageConnection internal constructor(
    private val session: GameSession,
    private val port: PagePort,
) {
    // Used as an atomic value: a page can go on its own while the app closes it.
    private val isOpen = MutableStateFlow(true)
    private val pump: Job

    init {
        // Whatever still holds on to this can not speak for the next page.
        port.onMessage = { message, gesture -> if (isOpen.value) session.receive(message, gesture) }
        session.pageConnected()
        pump = session.scope.launch { deliver() }
    }

    /** At most one batch per frame, and never a second one while the page works on the first. */
    private suspend fun deliver() {
        while (true) {
            val batch = session.outbox.take() ?: return
            val frame = session.scope.launch { delay(Frame) }
            try {
                port.send(batch)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return close()
            }
            frame.join()
        }
    }

    /** Safe to call more than once and from any thread. */
    fun close() {
        if (!isOpen.getAndUpdate { false }) return
        port.onMessage = null
        pump.cancel()
        session.pageLost()
    }

    private companion object {
        val Frame = 16.milliseconds
    }
}
