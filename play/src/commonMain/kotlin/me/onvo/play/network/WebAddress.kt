package me.onvo.play.network

/**
 * The parts of an absolute address with a host. Everything that several parsers could read in
 * different ways is refused, so what was checked here is also what gets connected to.
 */
internal data class WebAddress(
    /** Lowercase. */
    val scheme: String,
    /** With an `@` inside when somebody put a name or password there. */
    val userInfo: String?,
    /** Lowercase. An IPv6 address keeps its brackets. */
    val host: String,
    val port: Int?,
    /** Still percent-encoded. Empty, or it starts with a slash. */
    val path: String,
    val query: String?,
    val fragment: String?,
) {
    /** Nothing but a place: no credentials, no query, no fragment. */
    val isPlain: Boolean get() = userInfo == null && query == null && fragment == null

    /** A server on this very device, during development. */
    val isLocal: Boolean get() = (scheme == "http" || scheme == "ws") && host in localHosts

    val origin: String get() = "$scheme://$host" + (port?.let { ":$it" } ?: "")

    override fun toString(): String = "$scheme://" + (userInfo?.let { "$it@" } ?: "") + host + (port?.let { ":$it" } ?: "") + path +
        (query?.let { "?$it" } ?: "") + (fragment?.let { "#$it" } ?: "")

    companion object {
        val localHosts = setOf("127.0.0.1", "localhost", "[::1]")

        private val form = Regex("([A-Za-z][A-Za-z0-9+.-]*)://([^/?#]*)([^?#]*)(?:\\?([^#]*))?(?:#(.*))?")
        private val authority = Regex("(?:(.*)@)?(\\[[0-9A-Fa-f:.]+]|[A-Za-z0-9._-]+)(?::([0-9]{1,5}))?")
        private const val marks = "-._~!$&'()*+,;=:@/?#[]"

        fun parse(text: String): WebAddress? {
            if (!isSpelledRight(text)) return null
            val (scheme, place, path) = (form.matchEntire(text) ?: return null).destructured
            val parts = form.matchEntire(text)?.groups ?: return null
            val names = authority.matchEntire(place)?.groups ?: return null
            val port = names[3]?.value?.toInt()
            if (port != null && port !in 1..65535) return null
            return WebAddress(
                scheme = scheme.lowercase(),
                userInfo = names[1]?.value,
                host = names[2]?.value?.lowercase() ?: return null,
                port = port,
                path = path,
                query = parts[4]?.value,
                fragment = parts[5]?.value,
            )
        }

        private fun isSpelledRight(text: String): Boolean = text.indices.all { index ->
            val char = text[index]
            when {
                char.isAsciiLetterOrDigit() || char in marks -> true
                char == '%' -> index + 2 < text.length && text[index + 1].isHex() && text[index + 2].isHex()
                else -> false
            }
        }

        /** Everything except letters, digits and `-_.~` becomes `%XX`, like one part of a path needs it. */
        fun encodePart(text: String): String = buildString {
            for (byte in text.encodeToByteArray()) {
                val char = (byte.toInt() and 0xFF).toChar()
                if (char.isAsciiLetterOrDigit() || char in "-_.~") {
                    append(char)
                } else {
                    append('%').append(
                        char.code
                            .toString(16)
                            .uppercase()
                            .padStart(2, '0'),
                    )
                }
            }
        }

        /** The text behind `%XX`. Null when the escapes are broken or do not spell UTF-8. */
        fun decode(text: String): String? {
            if ('%' !in text) return text
            val bytes = ArrayList<Byte>(text.length)
            var index = 0
            while (index < text.length) {
                if (text[index] == '%') {
                    val code = text.substring(index + 1, minOf(index + 3, text.length))
                    if (code.length != 2 || !code.all { it.isHex() }) return null
                    bytes += code.toInt(16).toByte()
                    index += 3
                } else {
                    val end = text.indexOf('%', index).let { if (it < 0) text.length else it }
                    text.substring(index, end).encodeToByteArray().forEach { bytes += it }
                    index = end
                }
            }
            return try {
                bytes.toByteArray().decodeToString(throwOnInvalidSequence = true)
            } catch (_: CharacterCodingException) {
                null
            }
        }
    }
}

private fun Char.isAsciiLetterOrDigit() = this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9'

private fun Char.isHex() = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'
