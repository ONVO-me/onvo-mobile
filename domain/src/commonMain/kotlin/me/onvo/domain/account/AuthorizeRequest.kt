package me.onvo.domain.account

/**
 * Another ONVO app asks to use this account: `/authorize?client_id&redirect_uri&state`.
 *
 * Only addresses that we know are accepted. Refusing opens the address too, before the server has
 * seen it, so an unknown one could send people anywhere.
 */
class AuthorizeRequest private constructor(
    val clientId: String,
    val redirectUri: String,
    val state: String?,
    val appName: String,
) {
    /** Where the person goes after saying no. */
    val refusal: String get() = answer("error", "access_denied")

    fun approval(code: String): String = answer("code", code)

    private fun answer(
        name: String,
        value: String,
    ): String {
        val query =
            listOfNotNull(name to value, state?.let { "state" to it })
                .joinToString("&") { (key, text) -> key + "=" + escape(text) }
        return redirectUri.substringBefore('#').substringBefore('?') + "?" + query
    }

    companion object {
        private class App(
            val name: String,
            val addresses: List<String>,
        )

        private val apps =
            mapOf(
                "tv" to App("ONVO TV", listOf("https://tv.onvo.me", "onvotv://auth")),
            )

        /** Null for anything that is not a request of an app we know. */
        fun parse(url: String): AuthorizeRequest? {
            val query = url.substringBefore('#').substringAfter('?', "")
            if (query.isEmpty()) return null
            val values = query.split('&').map { it.substringBefore('=') to it.substringAfter('=', "") }

            // Two values for one name: the server and the app might read different ones.
            fun value(name: String): String? = values
                .filter { it.first == name }
                .singleOrNull()
                ?.second
                ?.let(::unescape)

            val client = value("client_id") ?: return null
            val app = apps[client] ?: return null
            val address = value("redirect_uri") ?: return null
            if (app.addresses.none { it.trimEnd('/') == address.trimEnd('/') }) return null
            return AuthorizeRequest(client, address, value("state"), app.name)
        }

        private const val SAFE = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-._~"

        /** Everything with a meaning in a query is escaped, because the state must come back unchanged. */
        private fun escape(text: String): String = buildString {
            for (byte in text.encodeToByteArray()) {
                val code = byte.toInt() and 0xff
                val character = code.toChar()
                if (character in SAFE) append(character) else append('%').append(code.toString(16).uppercase().padStart(2, '0'))
            }
        }

        private fun unescape(text: String): String? {
            val bytes = ArrayList<Byte>(text.length)
            var at = 0
            while (at < text.length) {
                when (text[at]) {
                    '%' -> {
                        val code = text.substring(at + 1, minOf(at + 3, text.length))
                        val byte =
                            code.takeIf { it.length == 2 && it.all { digit -> digit.digitToIntOrNull(16) != null } }
                                ?: return null
                        bytes += byte.toInt(16).toByte()
                        at += 3
                        continue
                    }
                    '+' -> bytes += ' '.code.toByte()
                    else -> {
                        val end = text.indexOfAny(charArrayOf('%', '+'), at).takeIf { it >= 0 } ?: text.length
                        bytes += text.substring(at, end).encodeToByteArray().toList()
                        at = end
                        continue
                    }
                }
                at += 1
            }
            return bytes.toByteArray().decodeToString()
        }
    }
}
