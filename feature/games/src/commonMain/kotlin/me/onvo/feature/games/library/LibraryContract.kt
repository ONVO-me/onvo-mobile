package me.onvo.feature.games.library

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import me.onvo.domain.games.Game
import me.onvo.feature.games.state.GameListIntent
import me.onvo.feature.games.state.GameListOrigin
import me.onvo.feature.games.state.GameListState
import me.onvo.navigation.AppLink

@Immutable
data class LibraryState(
    val saved: GameListState = GameListState(GameListOrigin.Saved),
    val played: GameListState = GameListState(GameListOrigin.Played),
    /** A few games for somebody who has not saved any. */
    val suggestions: ImmutableList<Game> = persistentListOf(),
    val isRefreshing: Boolean = false,
    val isOnline: Boolean = true,
) {
    fun list(shelf: AppLink.LibraryShelf): GameListState = when (shelf) {
        AppLink.LibraryShelf.Saved -> saved
        AppLink.LibraryShelf.Played -> played
    }
}

sealed interface LibraryIntent {
    data class Refresh(
        val shelf: AppLink.LibraryShelf,
    ) : LibraryIntent

    /** Takes the game from the shelf of saved ones. */
    data class Remove(
        val game: Game,
    ) : LibraryIntent

    data class Restore(
        val game: Game,
    ) : LibraryIntent

    data class List(
        val shelf: AppLink.LibraryShelf,
        val intent: GameListIntent,
    ) : LibraryIntent
}

sealed interface LibraryEffect {
    /** The game left the shelf. The message offers to undo it. */
    data class Removed(
        val game: Game,
    ) : LibraryEffect

    data class Failed(
        val message: String,
    ) : LibraryEffect
}
