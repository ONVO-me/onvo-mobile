package me.onvo.play.network

import me.onvo.play.contract.PlayError

/**
 * Where one game talks to the play service.
 * @param api HTTPS, or HTTP on the loopback address for the local stack.
 */
class PlayEndpoint(
    api: String,
    val game: String,
) {
    private val base: String

    /** The room socket, unless admission sends the player to another edge. */
    val socket: String

    init {
        if (!isGameID(game)) throw PlayError("invalid_game")
        val address = WebAddress.parse(api)?.takeIf { it.isPlain && (it.scheme == "https" || (it.scheme == "http" && it.isLocal)) }
        val root = (address ?: throw PlayError("invalid_endpoint")).let { it.copy(path = it.path.trimEnd('/')) }
        base = root.toString()
        socket = root.copy(scheme = if (root.scheme == "https") "wss" else "ws", path = root.path + SOCKET_PATH).toString()
    }

    /** A call that needs a grant. */
    fun play(path: String): String = "$base/play/$game/$path"

    /** A public call. */
    fun shared(suffix: String): String = "$base/games/$game/shared$suffix"

    companion object {
        private const val SOCKET_PATH = "/play/socket"

        private fun isGameID(id: String) = id.length in 1..64 && id.all { it in 'a'..'z' || it in '0'..'9' || it == '_' || it == '-' }

        /**
         * Only the admission service may send a one-use ticket to a separate edge. No grant and no
         * account token ever goes to that address.
         */
        fun socket(
            override: String?,
            current: String,
        ): String {
            if (override.isNullOrEmpty()) return current
            val address = WebAddress.parse(override)
            val isSecure = address?.scheme == "wss"
            val isTest = address?.scheme == "ws" && address.host == "127.0.0.1" && current.startsWith("ws:")
            if (address == null || !address.isPlain || address.path != "/v3$SOCKET_PATH" || !(isSecure || isTest)) {
                throw PlayError("invalid_endpoint")
            }
            return address.toString()
        }
    }
}
