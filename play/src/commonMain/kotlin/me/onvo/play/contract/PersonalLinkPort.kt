package me.onvo.play.contract

import me.onvo.play.json.RawJSON

/**
 * The personal link of an interactive game, as its page gets it: who the player is there, and the one
 * who answers what the page asks of it.
 *
 * The page can read the link, create it, send a contribution and read the results. It names only the
 * action and its own data. Which link, which game and which account is known here alone, so a page can
 * never reach another link, another player or a token.
 */
class PersonalLinkPort(
    val role: Role,
    val answer: suspend (action: String, input: RawJSON?, gesture: Boolean) -> RawJSON?,
) {
    enum class Role(
        val wire: String,
    ) {
        /** Nobody has made a link yet. The page asks for what it needs and creates one. */
        Setup("setup"),

        /** Somebody else's link. The page shows their setup and takes a contribution. */
        Participate("participate"),

        /** The player's own link. The page shows what came in. */
        Manage("manage"),

        ;

        companion object {
            fun of(wire: String?): Role? = entries.firstOrNull { it.wire == wire }
        }
    }
}
