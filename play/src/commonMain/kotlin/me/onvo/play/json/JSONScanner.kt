package me.onvo.play.json

/**
 * Walks JSON text without building values. Everything it passes over is fully checked, so a
 * slice between two positions is valid JSON.
 */
internal class JSONScanner(
    val text: String,
) {
    var position = 0
        private set

    // Tokens

    fun skipWhitespace() {
        while (position < text.length) {
            when (text[position]) {
                ' ', '\n', '\r', '\t' -> position += 1
                else -> return
            }
        }
    }

    fun peek(): Char = if (position < text.length) text[position] else throw JSONError.Invalid()

    /** Takes the character when it is next. */
    fun take(char: Char): Boolean {
        if (position >= text.length || text[position] != char) return false
        position += 1
        return true
    }

    fun expect(char: Char) {
        if (!take(char)) throw JSONError.Invalid()
    }

    fun expect(literal: String) {
        if (!text.startsWith(literal, position)) throw JSONError.Invalid()
        position += literal.length
    }

    fun finish() {
        skipWhitespace()
        if (position != text.length) throw JSONError.Invalid()
    }

    // Numbers and strings

    /** Passes over a number. It ends at `position`. */
    fun skipNumber() {
        take('-')
        if (!take('0')) skipDigits()
        if (take('.')) skipDigits()
        if (take('e') || take('E')) {
            if (!take('-')) take('+')
            skipDigits()
        }
    }

    private fun skipDigits() {
        val start = position
        while (position < text.length && text[position] in '0'..'9') position += 1
        if (position == start) throw JSONError.Invalid()
    }

    /** Passes over a string. Returns whether its content is not in the canonical form already. */
    private fun skipString(): Boolean {
        expect('"')
        var isPlain = true
        while (true) {
            val char = peek()
            position += 1
            when {
                char == '"' -> return !isPlain
                char == '\\' -> {
                    isPlain = false
                    skipEscape()
                }
                char < ' ' -> throw JSONError.Invalid()
                char.isSurrogate() && text.isLoneSurrogate(position - 1) -> isPlain = false
            }
        }
    }

    private fun skipEscape() {
        val code = peek()
        position += 1
        when (code) {
            '"', '\\', '/', 'b', 'f', 'n', 'r', 't' -> Unit
            'u' ->
                repeat(4) {
                    if (hexValue(peek()) < 0) throw JSONError.Invalid()
                    position += 1
                }
            else -> throw JSONError.Invalid()
        }
    }

    fun readString(): JSONString {
        val start = position + 1
        val needsRewrite = skipString()
        val end = position - 1
        return if (needsRewrite) {
            JSONString(JSONString.unescape(text, start, end))
        } else {
            JSONString.trusted(text.substring(start, end))
        }
    }

    // Values

    /**
     * Passes over one value and returns its text. It keeps its own stack, so another player's
     * deeply nested payload can neither overflow ours nor end the connection.
     */
    fun readRaw(maxDepth: Int = Int.MAX_VALUE): RawJSON {
        skipWhitespace()
        val start = position
        val open = StringBuilder()
        while (true) {
            skipWhitespace()
            val char = peek()
            if (char == '{' || char == '[') {
                if (open.length >= maxDepth) throw JSONError.TooDeep()
                position += 1
                val closing = if (char == '{') '}' else ']'
                skipWhitespace()
                if (!take(closing)) {
                    open.append(closing)
                    if (closing == '}') skipKey()
                    continue
                }
            } else {
                skipScalar()
            }
            // A value ended. Close containers until one of them goes on.
            while (open.isNotEmpty()) {
                val closing = open[open.length - 1]
                skipWhitespace()
                if (take(',')) {
                    if (closing == '}') skipKey()
                    break
                }
                expect(closing)
                open.setLength(open.length - 1)
            }
            if (open.isEmpty()) return RawJSON.trusted(text.substring(start, position))
        }
    }

    private fun skipKey() {
        skipWhitespace()
        skipString()
        skipWhitespace()
        expect(':')
    }

    /** Takes a member name and its colon. */
    fun readKey(): JSONString {
        skipWhitespace()
        val key = readString()
        skipWhitespace()
        expect(':')
        return key
    }

    /** Calls `member` in front of every value of an object. It has to read the value. */
    inline fun readMembers(member: (JSONString) -> Unit) {
        expect('{')
        skipWhitespace()
        if (take('}')) return
        do {
            member(readKey())
            skipWhitespace()
        } while (take(','))
        expect('}')
    }

    /** Calls `element` in front of every value of an array. It has to read the value. */
    inline fun readElements(element: () -> Unit) {
        expect('[')
        skipWhitespace()
        if (take(']')) return
        do {
            element()
            skipWhitespace()
        } while (take(','))
        expect(']')
    }

    private fun skipScalar() {
        when (peek()) {
            '"' -> skipString()
            't' -> expect("true")
            'f' -> expect("false")
            'n' -> expect("null")
            else -> skipNumber()
        }
    }
}
