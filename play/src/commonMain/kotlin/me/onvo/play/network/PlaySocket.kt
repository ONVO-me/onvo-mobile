package me.onvo.play.network

import kotlinx.coroutines.channels.ReceiveChannel

sealed interface SocketEvent {
    data object Opened : SocketEvent

    data class Text(
        val text: String,
    ) : SocketEvent

    class Binary(
        val bytes: ByteArray,
    ) : SocketEvent

    /** The connection ended from the other side. 1006 stands for a loss without a close frame. */
    data class Closed(
        val code: Int,
        val reason: String,
    ) : SocketEvent
}

/** One WebSocket. It starts connecting when it is created and is never used twice. */
interface PlaySocket {
    /** In the order they happened. Ends after `Closed`, and at once after a local [close]. */
    val events: ReceiveChannel<SocketEvent>

    /** Bytes accepted by [send] that the system has not taken yet. */
    val bufferedBytes: Int

    /** Keeps the order of the calls and never blocks. A failure shows up as `Closed`. */
    fun send(text: String)

    fun send(bytes: ByteArray)

    /** Answers once, with false when the socket failed. A dead path may never answer. */
    fun ping(answer: (Boolean) -> Unit)

    /** Only the first call counts. */
    fun close(
        code: Int = 1000,
        reason: String = "",
    )
}

fun interface PlaySocketDialer {
    fun dial(
        url: String,
        subprotocol: String?,
    ): PlaySocket
}
