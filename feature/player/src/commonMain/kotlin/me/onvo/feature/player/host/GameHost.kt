package me.onvo.feature.player.host

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** One finished document with everything it loads. Only the engine and the host look inside. */
interface GameDocument {
    /** The page is gone, so its files may be removed. A document is not loaded again after this. */
    fun close()
}

/**
 * The page with the plain game in it, and the only path between the two. It survives minimizing:
 * [GameHostView] shows it but does not own it. It belongs to the main thread.
 */
interface GameHost {
    /** How much of the game the player has in front of them. */
    enum class Presence {
        /** On screen, with touches, keys and sound. */
        Interactive,

        /** Below a sheet, or still starting. It goes on without input. */
        Covered,

        /**
         * Out of sight in a room. Other players may depend on this page, so it keeps running
         * without sound.
         */
        Hidden,

        /** Out of sight when playing alone. The page sleeps. */
        Paused,
    }

    /** The page stopped, was replaced, or could not load. */
    var onStop: (() -> Unit)?

    var presence: Presence

    /** The app is not on screen, and nobody in a room depends on the page. It sleeps. */
    var isAsleep: Boolean

    /** There is a page, loading or running. */
    val hasPage: Boolean

    /** Replaces the page. The room stays, and the new page gets a fresh view of it. */
    fun load(document: GameDocument)

    /** Ends the page, whatever it is doing. */
    fun unload()

    /** Ends the page and lets go of everything. A host is not used again after this. */
    fun tearDown()
}

/** Shows the page of a running game. When it leaves the composition the game goes on. */
@Composable
expect fun GameHostView(
    host: GameHost,
    modifier: Modifier = Modifier,
)
