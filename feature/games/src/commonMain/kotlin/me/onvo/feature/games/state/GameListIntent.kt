package me.onvo.feature.games.state

import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GameQuery

/** What every page with a [GameList] can do with it. */
sealed interface GameListIntent {
    data class Genre(
        val genre: GameCategory?,
    ) : GameListIntent

    data class Mode(
        val mode: GameQuery.Mode,
    ) : GameListIntent

    data class Sort(
        val sort: GameQuery.Sort,
    ) : GameListIntent

    data class Wish(
        val extras: GameExtras,
    ) : GameListIntent

    data object ClearFilters : GameListIntent

    /** This row came on screen. */
    data class Reached(
        val game: Game,
    ) : GameListIntent

    data object LoadMore : GameListIntent

    /** After a failed first or next page. */
    data object Retry : GameListIntent
}

fun GameList.on(intent: GameListIntent) {
    when (intent) {
        is GameListIntent.Genre -> change { it.copy(category = intent.genre) }
        is GameListIntent.Mode -> {
            // Alone there is no group.
            if (intent.mode == GameQuery.Mode.Solo) wish(state.value.extras.copy(group = null))
            change { it.copy(mode = intent.mode) }
        }
        is GameListIntent.Sort -> change { it.copy(sort = intent.sort) }
        is GameListIntent.Wish -> wish(intent.extras)
        GameListIntent.ClearFilters -> clearFilters()
        is GameListIntent.Reached -> loadMore(intent.game)
        GameListIntent.LoadMore -> loadMore()
        GameListIntent.Retry ->
            if (state.value.rows.items
                    .isEmpty()
            ) {
                open()
            } else {
                goOn()
            }
    }
}
