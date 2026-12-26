package me.onvo.data.live

import kotlinx.coroutines.channels.Channel
import me.onvo.data.api.ApiRequest

/** Event connections that a test opens, feeds and closes. */
internal class ScriptedTransport(
    /** Answers of the first connections. All later ones open. */
    vararg heads: EventStreamHead,
) : EventStreamTransport {
    private val heads = ArrayDeque(heads.asList())
    private val bodies = mutableListOf<Channel<ByteArray>>()
    var closed = 0
        private set
    val opened: Int get() = bodies.size

    /** Thrown by every new connection. */
    var failure: Throwable? = null

    override suspend fun open(
        request: ApiRequest,
        head: (EventStreamHead) -> Boolean,
        portion: suspend (ByteArray) -> Unit,
    ) {
        val body = Channel<ByteArray>(Channel.UNLIMITED).also(bodies::add)
        try {
            failure?.let { throw it }
            if (!head(heads.removeFirstOrNull() ?: EventStreamHead(200, "text/event-stream; charset=utf-8"))) return
            for (bytes in body) portion(bytes)
        } finally {
            closed += 1
        }
    }

    fun send(text: String) {
        bodies.last().trySend(text.encodeToByteArray())
    }

    fun close() {
        bodies.last().close()
    }
}
