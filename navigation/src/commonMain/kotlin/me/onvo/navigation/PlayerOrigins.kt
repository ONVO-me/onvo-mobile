package me.onvo.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned

/**
 * Where the player grows from and shrinks back to: the cover of the game, or the capsule above the
 * bottom bar. Places are in pixels of the window. Nothing observes them, because they change while
 * scrolling.
 */
class PlayerOrigins {
    /** One place on the screen that shows a cover. The same game can stand in several. */
    class Token {
        internal var place: Rect? = null

        /** Larger was reported later. */
        internal var turn = 0
    }

    private val covers = mutableMapOf<String, MutableSet<Token>>()
    private var turn = 0

    /** The cover inside the capsule of a minimized game, as it was last seen. */
    var capsule: Rect? = null

    /**
     * True once a full-screen game has completely settled over the app shell (morph finished, not
     * being dragged). Lets the background shell skip redundant draw passes and trim image caches
     * while occluded, restoring immediately on the first frame of drag-to-minimize or close.
     */
    var isOpaqueFullScreen by mutableStateOf(false)

    fun setCover(
        game: String,
        token: Token,
        place: Rect,
    ) {
        turn += 1
        token.place = place
        token.turn = turn
        covers.getOrPut(game) { mutableSetOf() } += token
    }

    /** Takes back only what this place reported. The game may still stand elsewhere. */
    fun removeCover(
        game: String,
        token: Token,
    ) {
        val places = covers[game] ?: return
        places -= token
        if (places.isEmpty()) covers -= game
    }

    /**
     * The cover of a game that is really on the screen. With several it is the one that appeared
     * or moved last, which is the one the player just looked at.
     */
    fun cover(
        game: String,
        screen: Size,
    ): Rect? {
        val visible = Rect(Offset.Zero, screen)
        return covers[game]
            ?.filter { token -> token.place?.let { it.width > SMALLEST && it.height > SMALLEST && it.overlaps(visible) } == true }
            ?.maxByOrNull { it.turn }
            ?.place
    }

    private companion object {
        const val SMALLEST = 8f
    }
}

/** The places of the covers in this app. */
val LocalPlayerOrigins = staticCompositionLocalOf { PlayerOrigins() }

/** The player of this game opens out of this cover and closes back into it. */
@Composable
fun Modifier.playerOrigin(gameId: String): Modifier {
    val origins = LocalPlayerOrigins.current
    val token = remember(gameId, origins) { PlayerOrigins.Token() }
    DisposableEffect(gameId, origins) { onDispose { origins.removeCover(gameId, token) } }
    return onGloballyPositioned { origins.setCover(gameId, token, it.boundsInWindow()) }
}
