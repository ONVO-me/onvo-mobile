package me.onvo.domain.games

/** What a shared game card is: the game, an invitation to play it, or a seat in a room. */
enum class GameShareKind(
    val wire: String,
) {
    Game("game"),
    Invite("invite"),
    Room("room"),
    ;

    companion object {
        /** A kind added later still shows its game. */
        fun of(wire: String?): GameShareKind = entries.firstOrNull { it.wire == wire } ?: Game
    }
}

/**
 * The game card in the `media` of a post, a story or a message. It is a snapshot: read the live
 * game and room before showing seats or a Join button.
 */
data class GameRef(
    val id: String,
    val kind: GameShareKind = GameShareKind.Game,
    /**
     * The release the card was made for. An invitation ends when the game moves on. Null for a
     * pasted link, which names no release.
     */
    val version: Int? = null,
    val room: String? = null,
    /** Which image of the game it shows. */
    val shot: Int = 0,
    val title: String? = null,
    val image: String? = null,
    /** A username. */
    val creator: String? = null,
    /** Personal link ID for an interactive game card. */
    val link: String? = null,
) {
    /** What the server has to be told to attach the same card again. */
    val share: GameShare get() = GameShare(id, kind, room.takeIf { kind == GameShareKind.Room }, shot.takeIf { it > 0 }, link)

    companion object {
        /** The card for a composer, before the server has made its own. */
        fun of(
            game: Game,
            kind: GameShareKind = GameShareKind.Game,
            room: String? = null,
            shot: Int = 0,
            link: String? = null,
        ): GameRef = GameRef(
            id = game.id,
            kind = kind,
            version = game.version,
            room = room,
            shot = shot,
            title = game.title,
            image = game.images.getOrNull(shot),
            creator = game.creator,
            link = link,
        )
    }
}

/** The `media` to send with a post, a story, a message or a group message. */
data class GameShare(
    val id: String,
    val kind: GameShareKind = GameShareKind.Game,
    /** Required for a room and refused otherwise. The room must be public and have a free seat. */
    val room: String? = null,
    /** Which image of the game to use, 0 to 7. It must exist. */
    val shot: Int? = null,
    /** Personal link ID (`instance_id`), omitted when null. */
    val link: String? = null,
)

/** An ONVO address of a game or a room that somebody pasted. */
data class PastedGame(
    val ref: GameRef,
) {
    /**
     * The card to attach. Null behind a private link: the server refuses it, so the address has
     * to stay in the text.
     */
    val share: GameShare? get() = if (GameID.isLink(ref.id)) null else ref.share

    data class Trailing(
        val game: PastedGame,
        /** The text without the address. */
        val caption: String,
    )

    companion object {
        fun parse(
            url: String,
            site: String = GameAddress.SITE,
        ): PastedGame? = when (val address = GameAddress.parse(url, site)) {
            is GameAddress.Page ->
                PastedGame(
                    GameRef(
                        id = address.game,
                        kind = if (address.isInvite && !GameID.isLink(address.game)) GameShareKind.Invite else GameShareKind.Game,
                    ),
                )

            is GameAddress.Play -> PastedGame(GameRef(id = address.game))
            is GameAddress.Room -> PastedGame(GameRef(id = address.game, kind = GameShareKind.Room, room = address.room))
            is GameAddress.PersonalLink -> PastedGame(GameRef(id = address.game, link = address.id))
            null -> null
        }

        /** Composers accept a link only as the last word. The rest stays as the caption. */
        fun trailing(
            text: String,
            site: String = GameAddress.SITE,
        ): Trailing? {
            val trimmed = text.trim()
            val last = trimmed.takeLastWhile { !it.isWhitespace() }
            if (!last.startsWith("http", ignoreCase = true)) return null
            val game = parse(last, site) ?: return null
            return Trailing(game, trimmed.dropLast(last.length).trim())
        }
    }
}
