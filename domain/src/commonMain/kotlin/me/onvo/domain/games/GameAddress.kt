package me.onvo.domain.games

/** The web addresses of games and rooms, for sharing them and for links that somebody pasted. */
sealed interface GameAddress {
    val game: String

    data class Page(
        override val game: String,
        val isInvite: Boolean = false,
    ) : GameAddress

    /** Goes right into the game. Private links always do. */
    data class Play(
        override val game: String,
    ) : GameAddress

    data class Room(
        override val game: String,
        val room: String,
    ) : GameAddress

    data class PersonalLink(
        override val game: String,
        val id: String,
    ) : GameAddress

    fun url(site: String = SITE): String {
        val games = site.trimEnd('/') + "/games"
        return when (this) {
            is Room -> "$games/$game/rooms/$room"
            is PersonalLink -> me.onvo.domain.games.PersonalLink.address(game, id, site)
            is Play -> if (GameID.isLink(game)) "$games/share/$game" else "$games/$game/play"
            is Page -> if (GameID.isLink(game)) "$games/share/$game" else "$games/$game" + if (isInvite) "?invite=1" else ""
        }
    }

    companion object {
        const val SITE = "https://onvo.me"

        /** Null when it is no address of ours, or not one of a game. Reads the address only. */
        fun parse(
            url: String,
            site: String = SITE,
        ): GameAddress? {
            val parts = Parts.of(url) ?: return null
            val ours = Parts.of(site) ?: return null
            if (parts.host.removePrefix("www.") != ours.host.removePrefix("www.") || parts.port != ours.port) return null
            if (parts.scheme != "https" && parts.scheme != ours.scheme) return null
            val path = parts.path
            return when (path.firstOrNull()?.lowercase()) {
                "games" -> page(path.drop(1), parts.query)
                "g", "game" ->
                    when {
                        path.size == 4 && path[2] == "i" && GameID.isValid(path[1]) &&
                            me.onvo.domain.games.PersonalLink.isId(path[3]) ->
                            PersonalLink(path[1], path[3])
                        path.size == 2 -> play(path[1], parts.query)
                        else -> null
                    }
                else -> null
            }
        }

        private fun page(
            path: List<String>,
            query: Map<String, String>,
        ): GameAddress? {
            val first = path.firstOrNull() ?: return null
            if (first == "share") return path.getOrNull(1)?.let { play(it, query) }
            if (first in PLACES || !GameID.isValid(first)) return null
            return when (path.getOrNull(1)) {
                null -> if (query["createRoom"] == "1") Play(first) else Page(first, isInvite = query["invite"] == "1")
                "play" -> play(first, query)
                "rooms" -> path.getOrNull(2)?.takeIf(GameID::isRoom)?.let { Room(first, it) }
                "preview" -> null
                else -> Page(first, isInvite = query["invite"] == "1")
            }
        }

        private fun play(
            game: String,
            query: Map<String, String>,
        ): GameAddress? {
            if (!GameID.isValid(game)) return null
            val room = query["join"]?.takeIf(GameID::isRoom) ?: return Play(game)
            return Room(game, room)
        }

        /** Pages of the Store that are not games. */
        private val PLACES = setOf("category", "library", "mine")
    }

    /** Just enough of an address to compare it with ours. Anything unusual is refused. */
    private class Parts(
        val scheme: String,
        val host: String,
        val port: String?,
        val path: List<String>,
        val query: Map<String, String>,
    ) {
        companion object {
            private val SHAPE =
                Regex("^(https?)://([^/?#\\s@\\\\:]+)(?::(\\d{1,5}))?([^?#\\s\\\\]*)(?:\\?([^#\\s]*))?(?:#\\S*)?$", RegexOption.IGNORE_CASE)

            fun of(url: String): Parts? {
                val (scheme, host, port, path, query) = SHAPE.matchEntire(url.trim())?.destructured ?: return null
                val pairs = query.split('&').filter { it.isNotEmpty() }.associate { it.substringBefore('=') to it.substringAfter('=', "") }
                val standardPort = if (scheme.equals("https", ignoreCase = true)) "443" else "80"
                return Parts(
                    scheme = scheme.lowercase(),
                    host = host.lowercase().trimEnd('.'),
                    port = port.takeIf { it.isNotEmpty() && it != standardPort },
                    path = path.split('/').filter { it.isNotEmpty() },
                    query = pairs,
                )
            }
        }
    }
}
