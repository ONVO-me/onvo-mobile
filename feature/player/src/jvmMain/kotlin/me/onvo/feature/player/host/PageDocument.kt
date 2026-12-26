package me.onvo.feature.player.host

import me.onvo.play.bundles.GamePage

/** A document that the engine has put together, with the files it loads. */
class PageDocument(
    val page: GamePage,
) : GameDocument {
    override fun close() = page.close()
}
