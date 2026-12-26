package me.onvo.feature.player.host

import me.onvo.play.session.GameSession

/** Makes the page of a game. */
interface GameHostFactory {
    fun create(session: GameSession): GameHost

    /** The first page takes a moment to set up. This does it while the game still loads. */
    fun warmUp() = Unit
}
