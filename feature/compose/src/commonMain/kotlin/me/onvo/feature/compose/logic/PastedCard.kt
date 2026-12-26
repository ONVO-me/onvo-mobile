package me.onvo.feature.compose.logic

import me.onvo.domain.games.GameRef
import me.onvo.domain.games.PastedGame

/** A game address at the end of a text that becomes a card. */
data class PastedCard(
    val ref: GameRef,
    /** As it stood in the text, to put it back when there is no such game. */
    val address: String,
    /** The text without the address. */
    val caption: String,
) {
    companion object {
        fun find(text: String): PastedCard? {
            // Behind a private link there is no card: the server refuses it, so the address stays.
            val found = PastedGame.trailing(text)?.takeIf { it.game.share != null } ?: return null
            val address = text.trimEnd().takeLastWhile { !it.isWhitespace() }
            return PastedCard(found.game.ref, address, found.caption)
        }

        /**
         * The card for a change of the text. An address that is typed letter by letter names a
         * different game with every key, so it only counts after the space that ends it.
         */
        fun find(
            old: String,
            new: String,
        ): PastedCard? {
            if (new.length <= old.length) return null
            val card = find(new) ?: return null
            val wasPasted = new.length - old.length >= card.address.length
            return card.takeIf { wasPasted || new.last().isWhitespace() }
        }
    }
}
