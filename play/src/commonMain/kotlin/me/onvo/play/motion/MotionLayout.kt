package me.onvo.play.motion

import me.onvo.play.json.JSONNumber
import me.onvo.play.json.JSONString
import me.onvo.play.json.JSONValue
import me.onvo.play.json.RawJSON
import me.onvo.play.room.RoomRules

/** Both sides no longer agree on a movement stream, or a value has no binary form. */
class MotionError : Exception("bad_motion")

/**
 * The fixed form of one movement stream: which values change, and what stays constant.
 * The same as `compile` in packages/onvo/src/motion.ts.
 *
 * The constructor throws [MotionError] for a shape the binary form does not cover.
 */
internal class MotionLayout(
    val name: String,
    /** The sending seat, or the group scope of an outgoing stream. */
    val peer: String?,
    val compact: Boolean,
    shape: JSONValue,
) {
    /** Flags and numbers that filled a layout once. */
    class Values(
        val numbers: DoubleArray,
        var flags: Int = 0,
    )

    enum class Fit {
        Fits,
        OtherShape,

        /** The value does not survive 32 bits: a large integer or an overflow. */
        NeedsDouble,
    }

    private sealed interface Node {
        class Number(
            val index: Int,
        ) : Node

        class Flag(
            val index: Int,
        ) : Node

        class Constant(
            val value: JSONValue,
        ) : Node

        class Array(
            val nodes: List<Node>,
        ) : Node

        class Object(
            val keys: List<JSONString>,
            val nodes: List<Node>,
        ) : Node
    }

    var fields = 0
        private set
    var flags = 0
        private set
    private var nodes = 0
    private val root: Node

    init {
        if (!RoomRules.isEventName(name)) throw MotionError()
        root = compile(shape, 0)
        if (fields == 0 && flags == 0) throw MotionError()
    }

    private fun compile(
        value: JSONValue,
        depth: Int,
    ): Node {
        nodes += 1
        if (nodes > 64 || depth > 5) throw MotionError()
        return when (value) {
            is JSONValue.Number -> if (fields < 32) Node.Number(fields++) else throw MotionError()
            is JSONValue.Bool -> if (flags < 32) Node.Flag(flags++) else throw MotionError()
            JSONValue.Null -> Node.Constant(value)
            is JSONValue.String -> if (value.value.utf16Count <= 64) Node.Constant(value) else throw MotionError()
            is JSONValue.Array -> {
                if (value.items.size > 32) throw MotionError()
                Node.Array(value.items.map { compile(it, depth + 1) })
            }
            is JSONValue.Object ->
                Node.Object(
                    value.members.map { if (isKey(it.key.escaped)) it.key else throw MotionError() },
                    value.members.map { compile(it.value, depth + 1) },
                )
        }
    }

    // Reading a value into the layout

    /** Fills [output], which has to be new. */
    fun read(
        value: JSONValue,
        output: Values,
    ): Fit = read(value, root, output)

    private fun read(
        value: JSONValue,
        node: Node,
        output: Values,
    ): Fit {
        when (node) {
            is Node.Number -> {
                val number = (value as? JSONValue.Number)?.value ?: return Fit.OtherShape
                if (!number.isFinite()) return Fit.OtherShape
                if (!compact) {
                    output.numbers[node.index] = number
                    return Fit.Fits
                }
                val rounded = number.toFloat().toDouble()
                // Never turn an integer ID or a millisecond timestamp into another integer.
                val isWhole = number % 1.0 == 0.0
                if (!rounded.isFinite() || (rounded != number && isWhole)) return Fit.NeedsDouble
                output.numbers[node.index] = rounded
            }
            is Node.Flag -> {
                val flag = (value as? JSONValue.Bool)?.value ?: return Fit.OtherShape
                if (flag) output.flags = output.flags or (1 shl node.index)
            }
            is Node.Constant -> if (node.value != value) return Fit.OtherShape
            is Node.Array -> {
                val items = (value as? JSONValue.Array)?.items
                if (items == null || items.size != node.nodes.size) return Fit.OtherShape
                for (index in items.indices) {
                    val fit = read(items[index], node.nodes[index], output)
                    if (fit != Fit.Fits) return fit
                }
            }
            is Node.Object -> {
                val members = (value as? JSONValue.Object)?.members
                if (members == null || members.size != node.nodes.size) return Fit.OtherShape
                for (index in members.indices) {
                    val key = node.keys[index]
                    // The order is nearly always the same as before.
                    val member = members[index].takeIf { it.key == key } ?: members.firstOrNull { it.key == key }
                    val fit = read((member ?: return Fit.OtherShape).value, node.nodes[index], output)
                    if (fit != Fit.Fits) return fit
                }
            }
        }
        return Fit.Fits
    }

    // Writing values as JSON

    fun json(values: Values): RawJSON = RawJSON.trusted(StringBuilder(96).also { write(root, values, it) }.toString())

    private fun write(
        node: Node,
        values: Values,
        output: StringBuilder,
    ) {
        when (node) {
            is Node.Number -> {
                val number = values.numbers[node.index]
                // The packet keeps the sign of a zero, which decides angles, and so does the page's parser.
                if (number == 0.0 && number.toRawBits() < 0) output.append('-')
                JSONNumber.append(number, output)
            }
            is Node.Flag -> output.append(values.flags ushr node.index and 1 == 1)
            is Node.Constant -> node.value.append(output)
            is Node.Array -> {
                output.append('[')
                node.nodes.forEachIndexed { index, item ->
                    if (index > 0) output.append(',')
                    write(item, values, output)
                }
                output.append(']')
            }
            is Node.Object -> {
                output.append('{')
                node.nodes.forEachIndexed { index, item ->
                    if (index > 0) output.append(',')
                    node.keys[index].appendQuoted(output)
                    output.append(':')
                    write(item, values, output)
                }
                output.append('}')
            }
        }
    }

    /** The header that announces this layout: name, peer, precision and an empty shape. */
    fun definition(): ByteArray {
        val header =
            RawJSON.arrayOf(
                listOf(
                    RawJSON.of(name),
                    peer?.let { RawJSON.of(it) } ?: RawJSON.Null,
                    RawJSON.of(compact),
                    json(Values(DoubleArray(fields))),
                ),
            )
        return header.text.encodeToByteArray().also { if (it.size > MAX_HEADER_BYTES) throw MotionError() }
    }

    companion object {
        const val MAX_HEADER_BYTES = 1024

        /** `/^[a-zA-Z_][a-zA-Z0-9_]{0,47}$/`, without names that reach a JavaScript prototype. */
        private fun isKey(name: String): Boolean = name.length in 1..48 &&
            name[0] !in '0'..'9' &&
            name.all { RoomRules.isAlphanumeric(it) || it == '_' } &&
            name != "constructor" &&
            name != "prototype" &&
            name != "__proto__"
    }
}
