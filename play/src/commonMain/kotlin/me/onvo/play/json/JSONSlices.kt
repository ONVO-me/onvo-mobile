package me.onvo.play.json

/**
 * The members of one JSON object as source text.
 *
 * The whole text is checked once. Values are cut out instead of parsed, so a payload can be
 * passed on exactly as it was sent. The constructor throws [JSONError].
 */
class JSONSlices(
    text: String,
    maxDepth: Int = Int.MAX_VALUE,
) {
    private val members = HashMap<JSONString, RawJSON>()

    constructor(raw: RawJSON) : this(raw.text)

    init {
        val scanner = JSONScanner(text)
        scanner.skipWhitespace()
        // The last value of a name wins, as in JavaScript.
        scanner.readMembers { key -> members[key] = scanner.readRaw(maxDepth) }
        scanner.finish()
    }

    operator fun get(name: String): RawJSON? = members[JSONString(name)]

    /** The parsed value of a small member. Null when it is missing or nested too deeply. */
    fun value(name: String): JSONValue? = this[name]?.let { JSONValue.parseOrNull(it) }

    fun string(name: String): String? = value(name)?.string

    companion object {
        fun orNull(raw: RawJSON): JSONSlices? = orNull(raw.text)

        fun orNull(text: String): JSONSlices? = try {
            JSONSlices(text)
        } catch (_: JSONError) {
            null
        }
    }
}
