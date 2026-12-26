package me.onvo.data.live

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.io.IOException

/** One message of a `text/event-stream` answer. */
internal data class ServerEvent(
    val data: String,
    /** "message" when the server gave no name. */
    val name: String = "message",
    /** Only set when this event had an `id` line of its own. */
    val id: String? = null,
)

/** Reads server-sent events from bytes that arrive in any portions. */
internal class EventStreamParser(
    /** The largest event, and the largest line, in bytes. */
    private val limit: Int = 64 * 1024,
) {
    sealed interface Output {
        data class Event(
            val event: ServerEvent,
        ) : Output

        /** Servers send comments to show that a quiet connection is alive. */
        data class Comment(
            val text: String,
        ) : Output

        /** How long the server wants a client to wait before it connects again. */
        data class Retry(
            val after: Duration,
        ) : Output
    }

    class TooLong : IOException("An event is too long")

    private var line = ByteArray(256)
    private var length = 0
    private var isFirstLine = true

    /** The last byte was a CR. An LF right after it belongs to the same line ending. */
    private var endedWithCR = false

    private var name = ""
    private val data = mutableListOf<String>()
    private var dataBytes = 0
    private var id: String? = null

    fun feed(bytes: ByteArray): List<Output> {
        val outputs = mutableListOf<Output>()
        for (byte in bytes) {
            val continuesLineEnding = endedWithCR && byte == LF
            endedWithCR = byte == CR
            if (continuesLineEnding) continue
            if (byte == LF || byte == CR) {
                endLine()?.let(outputs::add)
                length = 0
                continue
            }
            if (length >= limit) throw TooLong()
            if (length == line.size) line = line.copyOf(length * 2)
            line[length++] = byte
        }
        return outputs
    }

    private fun endLine(): Output? {
        var text = line.decodeToString(0, length)
        if (isFirstLine) {
            isFirstLine = false
            text = text.removePrefix("\uFEFF")
        }
        if (text.isEmpty()) return endEvent()
        val value = text.substringAfter(':', "").removePrefix(" ")
        return if (text.startsWith(':')) Output.Comment(value) else field(text.substringBefore(':'), value)
    }

    private fun field(
        field: String,
        value: String,
    ): Output? {
        when (field) {
            "event" -> name = value
            "data" -> {
                dataBytes += value.encodeToByteArray().size + 1
                if (dataBytes > limit) throw TooLong()
                data += value
            }
            "id" -> if ('\u0000' !in value) id = value
            "retry" ->
                if (value.isNotEmpty() && value.all { it in '0'..'9' }) {
                    return value.toLongOrNull()?.let { Output.Retry(it.milliseconds) }
                }
        }
        return null
    }

    /** An event without data is not an event. */
    private fun endEvent(): Output? {
        val event = if (data.isEmpty()) null else ServerEvent(data.joinToString("\n"), name.ifEmpty { "message" }, id)
        name = ""
        data.clear()
        dataBytes = 0
        id = null
        return event?.let(Output::Event)
    }

    private companion object {
        const val LF: Byte = 0x0A
        const val CR: Byte = 0x0D
    }
}
