package me.onvo.core.net

/**
 * The parts of an address, read strictly: what a browser could understand in two ways is no address.
 */
class WebAddress private constructor(
    /** In lower case. */
    val scheme: String,
    /** As it was written. Hosts of web addresses do not care about the case, our own scheme does. */
    val host: String,
    /** Null for the usual port of the scheme. */
    val port: Int?,
    /** Decoded, without empty parts. */
    val path: List<String>,
    /** As it was written. */
    val rawQuery: String?,
    val fragment: String?,
    val hasCredentials: Boolean,
    private val text: String,
) {
    /** The first value of every name. */
    val query: Map<String, String> by lazy {
        buildMap {
            for (part in rawQuery.orEmpty().split('&')) {
                if (part.isEmpty()) continue
                val name = decode(part.substringBefore('='))
                if (name !in this) put(name, decode(part.substringAfter('=', "")))
            }
        }
    }

    val isWeb: Boolean get() = scheme == "https" || scheme == "http"

    /** Host and port are those of [site]. The scheme may differ, because mails still contain http. */
    fun isOn(site: WebAddress): Boolean {
        if (!isWeb || hasCredentials || port != site.port) return false
        val host = host.lowercase()
        val own = site.host.lowercase()
        return host == own || host == "www.$own"
    }

    override fun toString(): String = text

    companion object {
        private val schemePattern = Regex("[A-Za-z][A-Za-z0-9+.-]*")

        fun parse(raw: String): WebAddress? {
            val text = raw.trim()
            if (text.any { it.isWhitespace() || it.isISOControl() || it == '\\' }) return null
            val colon = text.indexOf(':')
            if (colon <= 0) return null
            val scheme = text.substring(0, colon).takeIf(schemePattern::matches)?.lowercase() ?: return null

            var rest = text.substring(colon + 1)
            val fragment = if ('#' in rest) decode(rest.substringAfter('#')) else null
            rest = rest.substringBefore('#')
            val query = if ('?' in rest) rest.substringAfter('?') else null
            rest = rest.substringBefore('?')

            var host = ""
            var port: Int? = null
            var hasCredentials = false
            if (rest.startsWith("//")) {
                rest = rest.drop(2)
                var authority = rest.substringBefore('/')
                rest = rest.drop(authority.length)
                // A member's name may stand with its @ where the host would be: onvo://@lina
                val isHandle = scheme == "onvo" && authority.startsWith('@')
                if ('@' in authority && !isHandle) {
                    hasCredentials = true
                    authority = authority.substringAfterLast('@')
                }
                host = authority
                if (!authority.startsWith('[') && ':' in authority) {
                    host = authority.substringBefore(':')
                    port = authority.substringAfter(':').toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
                }
                if ((scheme == "https" && port == 443) || (scheme == "http" && port == 80)) port = null
            }
            if ((scheme == "https" || scheme == "http") && host.isEmpty()) return null
            val path = decode(rest).split('/').filter { it.isNotEmpty() }
            return WebAddress(scheme, host, port, path, query, fragment, hasCredentials, text)
        }

        /** Decodes `%41`. What is not valid stays as it was written. */
        fun decode(text: String): String {
            if ('%' !in text) return text
            val bytes = ArrayList<Byte>(text.length)
            var index = 0
            while (index < text.length) {
                val code = if (text[index] == '%') text.substring(index + 1, minOf(index + 3, text.length)) else ""
                val value = code.takeIf { it.length == 2 }?.toIntOrNull(16)?.takeIf { code[0] != '+' && code[0] != '-' }
                if (value != null) {
                    bytes.add(value.toByte())
                    index += 3
                } else {
                    val end = if (text[index].isHighSurrogate() && index + 1 < text.length) index + 2 else index + 1
                    text.substring(index, end).encodeToByteArray().forEach(bytes::add)
                    index = end
                }
            }
            return bytes.toByteArray().decodeToString()
        }

        private const val UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"

        /** Encodes one part of a path or one value of a query. */
        fun encode(text: String): String = buildString {
            for (byte in text.encodeToByteArray()) {
                val char = (byte.toInt() and 0xFF).toChar()
                if (char in UNRESERVED) append(char) else append('%').append(byte.toHexString(HexFormat.UpperCase))
            }
        }
    }
}
