package me.onvo.feature.games.store

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCategory
import me.onvo.feature.games.state.GameListIntent
import me.onvo.feature.games.state.GameListState

/** A genre with the art of one of its games. */
@Immutable
data class GenreTile(
    val genre: GameCategory,
    val game: Game,
)

@Immutable
data class StoreState(
    val grid: GameListState = GameListState(),
    /** The newest games, as posters. */
    val featured: ImmutableList<Game> = persistentListOf(),
    /** Empty for a guest. */
    val played: ImmutableList<Game> = persistentListOf(),
    val popular: ImmutableList<Game> = persistentListOf(),
    val topRated: ImmutableList<Game> = persistentListOf(),
    val genres: ImmutableList<GenreTile> = persistentListOf(),
    val isLoadingShelves: Boolean = true,
    /** Somebody pulled the page down. */
    val isRefreshing: Boolean = false,
    val isOnline: Boolean = true,
) {
    /** Filters and orders turn the Store into a list of results. A genre does not. */
    val showsShelves: Boolean get() = !grid.isFiltered && grid.query.text.isEmpty()
}

sealed interface StoreIntent {
    data object Refresh : StoreIntent

    /** This poster stays on screen, so its game may be played next. */
    data class Settle(
        val game: Game,
    ) : StoreIntent

    data class Grid(
        val intent: GameListIntent,
    ) : StoreIntent
}
