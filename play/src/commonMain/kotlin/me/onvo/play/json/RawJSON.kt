package me.onvo.play.json

import kotlin.jvm.JvmInline

/**
 * A JSON value kept as its source text.
 *
 * Games compare and iterate what they receive, so payloads cross the app untouched: key order
 * and number spelling stay exactly as the sender wrote them.
 */
@JvmInline
value class RawJSON private constructor(
    val text: String,
) {
    /** UTF-8 bytes. */
    val byteCount: Int get() = text.utf8Count()

    val isNull: Boolean get() = text == "null"

    /** The elements of an array as source text. Throws [JSONError]. */
    fun elements(): List<RawJSON> {
        val scanner = JSONScanner(text)
        val items = ArrayList<RawJSON>()
        scanner.skipWhitespace()
        scanner.readElements { items += scanner.readRaw() }
        scanner.finish()
        return items
    }

    override fun toString(): String = text

    companion object {
        val Null = RawJSON("null")

        /** For text that came out of a JSON encoder or a parser. Nothing is checked. */
        fun trusted(text: String): RawJSON = RawJSON(text)

        /**
         * Checks text from an untrusted source and keeps it as it is, without surrounding space.
         * Throws [JSONError].
         *
         * @param maxBytes UTF-8 bytes of the whole text.
         * @param maxDepth containers inside each other.
         */
        fun validating(
            text: String,
            maxBytes: Int = 1 shl 20,
            maxDepth: Int = 64,
        ): RawJSON {
            if (text.length > maxBytes || text.utf8Count() > maxBytes) throw JSONError.TooLarge()
            val scanner = JSONScanner(text)
            val value = scanner.readRaw(maxDepth)
            scanner.finish()
            return RawJSON(withoutLoneSurrogates(value.text))
        }

        /** UTF-8 cannot carry half a pair. Its escape means the same string to JavaScript. */
        private fun withoutLoneSurrogates(text: String): String {
            if (text.indices.none { text.isLoneSurrogate(it) }) return text
            return buildString(text.length + 8) {
                for (index in text.indices) {
                    if (text.isLoneSurrogate(index)) JSONString.appendUnit(text[index], this) else append(text[index])
                }
            }
        }

        /** A JSON string with this content. */
        fun of(value: String): RawJSON = JSONValue.String(value).raw

        fun of(value: Double): RawJSON = JSONValue.Number(value).raw

        fun of(value: Int): RawJSON = RawJSON(value.toString())

        fun of(value: Long): RawJSON = RawJSON(value.toString())

        fun of(value: Boolean): RawJSON = RawJSON(value.toString())

        /**
         * An object with these members in this order. A null value leaves its member out, like
         * `undefined` in `JSON.stringify`.
         */
        fun objectOf(members: List<Pair<String, RawJSON?>>): RawJSON {
            val output = StringBuilder("{")
            for ((name, value) in members) {
                if (value == null) continue
                if (output.length > 1) output.append(',')
                JSONString(name).appendQuoted(output)
                output.append(':').append(value.text)
            }
            return RawJSON(output.append('}').toString())
        }

        fun objectOf(vararg members: Pair<String, RawJSON?>): RawJSON = objectOf(members.asList())

        fun arrayOf(items: List<RawJSON>): RawJSON = RawJSON(items.joinToString(",", "[", "]") { it.text })
    }
}
