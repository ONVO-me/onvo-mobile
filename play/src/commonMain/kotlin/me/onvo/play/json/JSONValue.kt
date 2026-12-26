package me.onvo.play.json

/** A parsed JSON value. Objects keep the order of their members. */
sealed class JSONValue {
    data object Null : JSONValue()

    data class Bool(
        val value: Boolean,
    ) : JSONValue()

    /** Compared as JavaScript does: zero equals negative zero. */
    class Number(
        val value: Double,
    ) : JSONValue() {
        override fun equals(other: Any?): Boolean = other is Number && other.value == value

        override fun hashCode(): Int = (value + 0.0).hashCode()

        override fun toString(): kotlin.String = value.toString()
    }

    data class String(
        val value: JSONString,
    ) : JSONValue() {
        constructor(value: kotlin.String) : this(JSONString(value))
    }

    data class Array(
        val items: List<JSONValue>,
    ) : JSONValue()

    data class Object(
        val members: List<JSONMember>,
    ) : JSONValue()

    operator fun get(name: kotlin.String): JSONValue? {
        if (this !is Object) return null
        val key = JSONString(name)
        return members.firstOrNull { it.key == key }?.value
    }

    val isNull: Boolean get() = this === Null

    val string: kotlin.String? get() = (this as? String)?.value?.value

    val bool: Boolean? get() = (this as? Bool)?.value

    /** Nil for a number that is not finite. */
    val double: Double? get() = (this as? Number)?.value?.takeIf { it.isFinite() }

    /** A whole number that JavaScript can represent exactly. */
    val long: Long?
        get() = double?.takeIf { it in -MAX_SAFE_INTEGER..MAX_SAFE_INTEGER && it == it.toLong().toDouble() }?.toLong()

    /** A whole number that fits. */
    val int: Int? get() = long?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()

    val array: List<JSONValue>? get() = (this as? Array)?.items

    /** The text `JSON.stringify` writes for this value. */
    val raw: RawJSON get() = RawJSON.trusted(StringBuilder().also(::append).toString())

    /** UTF-8 bytes of [raw]. */
    val encodedCount: Int get() = raw.byteCount

    internal fun append(output: StringBuilder) {
        when (this) {
            Null -> output.append("null")
            is Bool -> output.append(value)
            is Number -> JSONNumber.append(value, output)
            is String -> value.appendQuoted(output)
            is Array -> {
                output.append('[')
                items.forEachIndexed { index, item ->
                    if (index > 0) output.append(',')
                    item.append(output)
                }
                output.append(']')
            }
            is Object -> {
                output.append('{')
                members.forEachIndexed { index, member ->
                    if (index > 0) output.append(',')
                    member.key.appendQuoted(output)
                    output.append(':')
                    member.value.append(output)
                }
                output.append('}')
            }
        }
    }

    companion object {
        private const val MAX_SAFE_INTEGER = 9_007_199_254_740_991.0

        /**
         * Reads JSON text as `JSON.parse` does. A repeated name keeps its first place and its last
         * value. Throws [JSONError].
         */
        fun parse(
            text: kotlin.String,
            maxDepth: Int = 64,
        ): JSONValue {
            val scanner = JSONScanner(text)
            val value = read(scanner, maxDepth)
            scanner.finish()
            return value
        }

        fun parse(
            raw: RawJSON,
            maxDepth: Int = 64,
        ): JSONValue = parse(raw.text, maxDepth)

        fun parseOrNull(
            raw: RawJSON,
            maxDepth: Int = 64,
        ): JSONValue? = try {
            parse(raw.text, maxDepth)
        } catch (_: JSONError) {
            null
        }

        private fun read(
            scanner: JSONScanner,
            depth: Int,
        ): JSONValue {
            scanner.skipWhitespace()
            return when (scanner.peek()) {
                '{' -> if (depth > 0) readMembers(scanner, depth - 1) else throw JSONError.TooDeep()
                '[' -> {
                    if (depth <= 0) throw JSONError.TooDeep()
                    val items = ArrayList<JSONValue>()
                    scanner.readElements { items += read(scanner, depth - 1) }
                    Array(items)
                }
                '"' -> String(scanner.readString())
                't' -> {
                    scanner.expect("true")
                    Bool(true)
                }
                'f' -> {
                    scanner.expect("false")
                    Bool(false)
                }
                'n' -> {
                    scanner.expect("null")
                    Null
                }
                else -> {
                    val start = scanner.position
                    scanner.skipNumber()
                    Number(JSONNumber.parse(scanner.text, start, scanner.position))
                }
            }
        }

        private fun readMembers(
            scanner: JSONScanner,
            depth: Int,
        ): Object {
            val members = LinkedHashMap<JSONString, JSONValue>()
            scanner.readMembers { key -> members[key] = read(scanner, depth) }
            return Object(members.map { JSONMember(it.key, it.value) })
        }
    }
}

data class JSONMember(
    val key: JSONString,
    val value: JSONValue,
)
