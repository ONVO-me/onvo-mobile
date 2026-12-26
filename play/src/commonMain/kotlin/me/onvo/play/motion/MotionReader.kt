package me.onvo.play.motion

import me.onvo.play.json.JSONError
import me.onvo.play.json.JSONValue
import me.onvo.play.json.RawJSON
import me.onvo.play.room.RoomRules

/**
 * Unpacks movement from the room. The same as the downstream half of `MotionReader` in
 * packages/onvo/src/motion.ts. One reader belongs to one socket.
 */
class MotionReader {
    data class Sample(
        /** The seat it came from. */
        val from: String,
        val name: String,
        val data: RawJSON,
    )

    private class Stream(
        val layout: MotionLayout,
        val values: MotionLayout.Values,
    )

    private val streams = arrayOfNulls<Stream>(64)

    /**
     * Reads one packet with up to 64 samples. After a [MotionError] the streams of both sides no
     * longer agree, so the socket has to be dropped. Samples before the damage are delivered.
     */
    fun read(
        bytes: ByteArray,
        receive: (Sample) -> Unit,
    ) {
        if (bytes.isEmpty() || bytes.size > MAX_PACKET_BYTES) throw MotionError()
        val input = ByteReader(bytes)
        var items = 0
        while (!input.isAtEnd) {
            items += 1
            if (items > 64) throw MotionError()
            val tag = input.integer(1).toInt()
            val id = tag and 0x3F
            val isDelta = tag and 0x40 != 0
            if (tag and 0x80 != 0) {
                if (isDelta) throw MotionError()
                val layout = readLayout(input)
                streams[id] = Stream(layout, MotionLayout.Values(DoubleArray(layout.fields)))
            }
            val stream = streams[id] ?: throw MotionError()
            readValues(input, stream, isDelta)
            receive(Sample(stream.layout.peer.orEmpty(), stream.layout.name, stream.layout.json(stream.values)))
        }
    }

    private fun readLayout(input: ByteReader): MotionLayout {
        val length = input.integer(2).toInt()
        if (length > MotionLayout.MAX_HEADER_BYTES) throw MotionError()
        val header =
            try {
                // Damaged UTF-8 is an error. Replacing it is not what the sender meant.
                JSONValue.parse(input.text(length)).array
            } catch (_: CharacterCodingException) {
                null
            } catch (_: JSONError) {
                null
            }
        if (header == null || header.size != 4) throw MotionError()
        val name = header[0].string
        val peer = header[1].string
        val compact = header[2].bool
        if (name == null || peer == null || !RoomRules.isSeat(peer) || compact == null) throw MotionError()
        return MotionLayout(name, peer, compact, header[3])
    }

    private fun readValues(
        input: ByteReader,
        stream: Stream,
        isDelta: Boolean,
    ) {
        val layout = stream.layout
        stream.values.flags = input.bits(layout.flags)
        val changed = if (isDelta) input.bits(layout.fields) else -1
        for (index in 0 until layout.fields) {
            if (changed ushr index and 1 == 0) continue
            val number =
                if (layout.compact) {
                    Float.fromBits(input.integer(4).toInt()).toDouble()
                } else {
                    Double.fromBits(input.integer(8))
                }
            if (!number.isFinite()) throw MotionError()
            stream.values.numbers[index] = number
        }
    }

    private companion object {
        const val MAX_PACKET_BYTES = 16_384
    }
}

private class ByteReader(
    private val bytes: ByteArray,
) {
    private var position = 0

    val isAtEnd: Boolean get() = position == bytes.size

    private fun take(count: Int): Int {
        if (count > bytes.size - position) throw MotionError()
        return position.also { position += count }
    }

    /** Little-endian. */
    fun integer(size: Int): Long {
        val start = take(size)
        var value = 0L
        for (index in size - 1 downTo 0) value = value shl 8 or (bytes[start + index].toLong() and 0xFF)
        return value
    }

    fun text(length: Int): String {
        val start = take(length)
        return bytes.decodeToString(start, start + length, throwOnInvalidSequence = true)
    }

    /** A mask of `width` bits in as few bytes as possible. Unused bits must be zero. */
    fun bits(width: Int): Int {
        val mask = integer((width + 7) / 8)
        if (mask ushr width != 0L) throw MotionError()
        return mask.toInt()
    }
}
