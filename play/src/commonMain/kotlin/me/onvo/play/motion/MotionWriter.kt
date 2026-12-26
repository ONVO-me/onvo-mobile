package me.onvo.play.motion

import me.onvo.play.json.JSONValue

/**
 * Packs outgoing movement. Four streams per socket, each with the values sent last, so a pose
 * costs only what changed. The same as `MotionWriter` in packages/onvo/src/motion.ts.
 */
class MotionWriter {
    private class Stream(
        val layout: MotionLayout,
        var values: MotionLayout.Values,
    )

    private val streams = ArrayList<Stream>(MAX_STREAMS)

    /** Null when this value has to travel as JSON. */
    fun encode(
        name: String,
        data: JSONValue,
        scope: String?,
        compact: Boolean,
    ): ByteArray? {
        // Compact data may use a full-precision stream. The reverse would round a signal.
        val known =
            streams.indexOfFirst {
                it.layout.name == name && it.layout.peer == scope && (compact || !it.layout.compact)
            }
        val layout =
            try {
                if (known >= 0) streams[known].layout else newLayout(name, data, scope, compact) ?: return null
            } catch (_: MotionError) {
                return null
            }
        val values = MotionLayout.Values(DoubleArray(layout.fields))
        return when (layout.read(data, values)) {
            MotionLayout.Fit.OtherShape -> null
            MotionLayout.Fit.NeedsDouble -> encode(name, data, scope, compact = false)
            MotionLayout.Fit.Fits ->
                if (known >= 0) {
                    pack(layout, values, known, previous = streams[known].values).also { streams[known].values = values }
                } else {
                    pack(layout, values, streams.size, header = layout.definition()).also { streams += Stream(layout, values) }
                }
        }
    }

    private fun newLayout(
        name: String,
        data: JSONValue,
        scope: String?,
        compact: Boolean,
    ): MotionLayout? {
        if (streams.size >= MAX_STREAMS) return null
        val layout = MotionLayout(name, scope, compact, data)
        // Leave room for the seat the server puts in the header, and for the JSON form.
        return layout.takeIf { it.definition().size <= 960 && data.encodedCount <= 1800 }
    }

    /** Tag, optional header, flag bits, optional change mask, numbers. Little-endian. */
    private fun pack(
        layout: MotionLayout,
        values: MotionLayout.Values,
        id: Int,
        previous: MotionLayout.Values? = null,
        header: ByteArray? = null,
    ): ByteArray {
        val fields = layout.fields
        var changed = 0
        for (index in 0 until fields) {
            // Compared as numbers: a zero that only changes its sign is not news.
            if (previous == null || values.numbers[index] != previous.numbers[index]) changed = changed or (1 shl index)
        }
        val width = if (layout.compact) 4 else 8
        val maskBytes = (fields + 7) / 8
        val isDelta = previous != null && (fields - changed.countOneBits()) * width > maskBytes

        val output = ByteWriter(1 + (header?.let { it.size + 2 } ?: 0) + 8 + fields * width)
        output.integer(
            (
                if (header != null) {
                    0x80L
                } else if (isDelta) {
                    0x40L
                } else {
                    0L
                }
            ) or id.toLong(),
            1,
        )
        if (header != null) {
            output.integer(header.size.toLong(), 2)
            output.bytes(header)
        }
        output.integer(values.flags.toLong() and 0xFFFF_FFFFL, (layout.flags + 7) / 8)
        if (isDelta) output.integer(changed.toLong() and 0xFFFF_FFFFL, maskBytes)
        for (index in 0 until fields) {
            if (isDelta && changed ushr index and 1 == 0) continue
            val number = values.numbers[index]
            output.integer(if (layout.compact) number.toFloat().toRawBits().toLong() else number.toRawBits(), width)
        }
        return output.finish()
    }

    private companion object {
        const val MAX_STREAMS = 4
    }
}

private class ByteWriter(
    capacity: Int,
) {
    private val buffer = ByteArray(capacity)
    private var count = 0

    /** Little-endian. */
    fun integer(
        value: Long,
        size: Int,
    ) {
        for (index in 0 until size) buffer[count++] = (value ushr (8 * index)).toByte()
    }

    fun bytes(bytes: ByteArray) {
        bytes.copyInto(buffer, count)
        count += bytes.size
    }

    fun finish(): ByteArray = buffer.copyOf(count)
}
