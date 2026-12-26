package me.onvo.play.json

/**
 * A JavaScript string: UTF-16 that may contain lone surrogates.
 *
 * It is kept in the escaped form that `JSON.stringify` writes. That form is unique for every
 * string, so equal text means an equal string, and writing it back costs nothing.
 */
class JSONString private constructor(
    /** Escaped text without the surrounding quotes. */
    internal val escaped: String,
    @Suppress("UNUSED_PARAMETER") isEscaped: Unit,
) {
    constructor(value: String) : this(escape(value), Unit)

    /** The text for display and lookups. */
    val value: String
        get() = if ('\\' in escaped) unescape(escaped, 0, escaped.length) else escaped

    /** `length` as JavaScript counts it. */
    val utf16Count: Int
        get() {
            var count = 0
            var index = 0
            while (index < escaped.length) {
                index +=
                    if (escaped[index] != '\\') {
                        1
                    } else if (escaped[index + 1] == 'u') {
                        6
                    } else {
                        2
                    }
                count += 1
            }
            return count
        }

    override fun equals(other: Any?): Boolean = other is JSONString && other.escaped == escaped

    override fun hashCode(): Int = escaped.hashCode()

    override fun toString(): String = value

    internal fun appendQuoted(output: StringBuilder) {
        output.append('"').append(escaped).append('"')
    }

    internal companion object {
        /** For text that needs no escape or was escaped by the canonical rules. */
        fun trusted(escaped: String) = JSONString(escaped, Unit)

        private fun needsEscape(
            text: String,
            index: Int,
        ): Boolean {
            val char = text[index]
            return char < ' ' || char == '"' || char == '\\' || text.isLoneSurrogate(index)
        }

        private fun escape(text: String): String {
            // Most strings need no escape at all.
            val first = text.indices.firstOrNull { needsEscape(text, it) } ?: return text
            val output = StringBuilder(text.length + 8).append(text, 0, first)
            for (index in first until text.length) {
                if (needsEscape(text, index)) appendEscaped(text[index], output) else output.append(text[index])
            }
            return output.toString()
        }

        private fun appendEscaped(
            char: Char,
            output: StringBuilder,
        ) {
            when (char) {
                '"', '\\' -> output.append('\\').append(char)
                '\b' -> output.append("\\b")
                '\u000C' -> output.append("\\f")
                '\n' -> output.append("\\n")
                '\r' -> output.append("\\r")
                '\t' -> output.append("\\t")
                else -> appendUnit(char, output)
            }
        }

        /** Appends one UTF-16 unit as `\uXXXX` in lowercase hex. */
        fun appendUnit(
            char: Char,
            output: StringBuilder,
        ) {
            output.append("\\u")
            for (shift in intArrayOf(12, 8, 4, 0)) output.append("0123456789abcdef"[char.code shr shift and 0xF])
        }

        /** The characters behind escapes that were checked before. */
        fun unescape(
            text: String,
            start: Int,
            end: Int,
        ): String {
            val output = StringBuilder(end - start)
            var index = start
            while (index < end) {
                val char = text[index]
                if (char != '\\') {
                    output.append(char)
                    index += 1
                    continue
                }
                when (val code = text[index + 1]) {
                    'b' -> output.append('\b')
                    'f' -> output.append('\u000C')
                    'n' -> output.append('\n')
                    'r' -> output.append('\r')
                    't' -> output.append('\t')
                    'u' -> {
                        var unit = 0
                        for (place in index + 2 until index + 6) unit = unit shl 4 or hexValue(text[place])
                        output.append(unit.toChar())
                        index += 4
                    }
                    else -> output.append(code)
                }
                index += 2
            }
            return output.toString()
        }
    }
}

/** The value of a hex digit, or -1. */
internal fun hexValue(char: Char): Int = when (char) {
    in '0'..'9' -> char - '0'
    in 'a'..'f' -> char - 'a' + 10
    in 'A'..'F' -> char - 'A' + 10
    else -> -1
}
