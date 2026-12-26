package me.onvo.shared.cards.picker

import me.onvo.core.text.trimmedTo
import me.onvo.domain.games.GameAddress
import me.onvo.domain.games.GameLimits

/** What somebody typed into a search for games. */
object GameSearch {
    /** Somebody pasted the address of a game or a room instead of a name. */
    fun linkedGame(
        text: String,
        site: String = GameAddress.SITE,
    ): String? = if ('/' in text) GameAddress.parse(text.trim(), site)?.game else null

    /** An address is longer than any title, and half of one leads nowhere. */
    fun typed(
        text: String,
        site: String = GameAddress.SITE,
    ): String = if (linkedGame(text, site) != null) text else text.take(GameLimits.search)

    /** What to send to the server. */
    fun query(text: String): String = text.trimmedTo(GameLimits.search)
}
