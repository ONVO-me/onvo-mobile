package me.onvo.feature.player.host

import me.onvo.play.session.GameSession

/** Pages that only have a picture, see [GameHostView]. */
internal object PictureHosts : GameHostFactory {
    override fun create(session: GameSession): GameHost = PictureHost()
}

private class PictureHost : GameHost {
    override var onStop: (() -> Unit)? = null
    override var presence = GameHost.Presence.Covered
    override var isAsleep = false
    private var document: GameDocument? = null
    override val hasPage: Boolean get() = document != null

    override fun load(document: GameDocument) {
        unload()
        this.document = document
    }

    override fun unload() {
        document?.close()
        document = null
    }

    override fun tearDown() = unload()
}
