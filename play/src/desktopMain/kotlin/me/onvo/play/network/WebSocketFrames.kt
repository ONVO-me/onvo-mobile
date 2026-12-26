package me.onvo.play.network

import java.security.SecureRandom
import okio.Buffer
import okio.BufferedSink
import okio.BufferedSource
import okio.IOException

/** One frame of RFC 6455, or a whole message that was put together from several. */
internal class WebSocketFrame(
    val opcode: Int,
    val payload: ByteArray,
) {
    companion object {
        const val CONTINUATION = 0
        const val TEXT = 1
        const val BINARY = 2
        const val CLOSE = 8
        const val PING = 9
        const val PONG = 10

        fun close(
            code: Int,
            reason: String = "",
        ): WebSocketFrame {
            val text = reason.encodeToByteArray()
            return WebSocketFrame(CLOSE, byteArrayOf((code shr 8).toByte(), code.toByte()) + text.copyOf(minOf(text.size, 123)))
        }
    }
}

/** The other side breaks the protocol or a limit. [code] and [reason] are what it gets to hear. */
internal class WebSocketViolation(
    val code: Int,
    val reason: String,
) : IOException(reason)

/** Reads what a server sends. Extensions are never agreed on, so every reserved bit is an error. */
internal class WebSocketReader(
    private val source: BufferedSource,
    private val maxMessageBytes: Long,
    /** Called whenever something arrived. */
    private val heard: () -> Unit,
) {
    private val message = Buffer()
    private var messageOpcode = 0

    /** The next control frame or complete message. Throws [IOException] at the end of the stream. */
    fun next(): WebSocketFrame {
        while (true) {
            source.require(2)
            val first = source.readByte().toInt()
            val second = source.readByte().toInt()
            val isLast = first and 0x80 != 0
            val opcode = first and 0x0F
            val isMasked = second and 0x80 != 0
            if (first and 0x70 != 0 || isMasked) throw violation()
            val length =
                when (val short = second and 0x7F) {
                    126 -> source.readShort().toLong() and 0xFFFF
                    127 -> source.readLong()
                    else -> short.toLong()
                }
            if (opcode >= WebSocketFrame.CLOSE) {
                if (!isLast || length > 125 || opcode > WebSocketFrame.PONG) throw violation()
                val payload = source.readByteArray(length)
                heard()
                return WebSocketFrame(opcode, payload)
            }
            // Only the first frame of a message says what it is.
            if ((opcode == WebSocketFrame.CONTINUATION) != (messageOpcode != 0) || opcode > WebSocketFrame.BINARY) throw violation()
            if (opcode != WebSocketFrame.CONTINUATION) messageOpcode = opcode
            // Before a byte of it is in memory.
            if (length < 0 || length > maxMessageBytes - message.size) throw WebSocketViolation(1009, "too_large")
            readPayload(length)
            if (isLast) return WebSocketFrame(messageOpcode, message.readByteArray()).also { messageOpcode = 0 }
        }
    }

    private fun readPayload(length: Long) {
        var left = length
        while (left > 0) {
            val count = source.read(message, left)
            if (count < 0) throw IOException("The stream ended inside a message")
            left -= count
            heard()
        }
        heard()
    }

    private fun violation() = WebSocketViolation(1002, "bad_frame")
}

/** Writes frames as a client, which has to mask them. */
internal class WebSocketWriter(
    private val sink: BufferedSink,
) {
    private val random = SecureRandom()
    private val mask = ByteArray(4)

    /** Stays in memory until [flush]. */
    fun write(frame: WebSocketFrame) {
        val size = frame.payload.size
        sink.writeByte(0x80 or frame.opcode)
        when {
            size < 126 -> sink.writeByte(0x80 or size)
            size < 65_536 -> sink.writeByte(0x80 or 126).writeShort(size)
            else -> sink.writeByte(0x80 or 127).writeLong(size.toLong())
        }
        random.nextBytes(mask)
        sink.write(mask)
        val masked = ByteArray(size)
        for (index in 0 until size) masked[index] = (frame.payload[index].toInt() xor mask[index and 3].toInt()).toByte()
        sink.write(masked)
    }

    fun flush() = sink.flush()
}
