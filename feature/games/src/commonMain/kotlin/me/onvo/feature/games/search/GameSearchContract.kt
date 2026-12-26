package me.onvo.feature.games.search

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCategory
import me.onvo.feature.games.state.GameListIntent
import me.onvo.feature.games.state.GameListOrigin
import me.onvo.feature.games.state.GameListState

@Immutable
data class GameSearchState(
    val origin: GameListOrigin = GameListOrigin.Store,
    val text: String = "",
    val recent: ImmutableList<String> = persistentListOf(),
    val results: GameListState = GameListState(origin),
    /** Games this phone already knows, shown until the server has answered. */
    val quick: ImmutableList<Game> = persistentListOf(),
    val genres: ImmutableList<GameCategory> = persistentListOf(),
    /** Creators whose name fits, with one of their games. */
    val creators: ImmutableList<Game> = persistentListOf(),
    val isOnline: Boolean = true,
) {
    val hasWords: Boolean get() = text.isNotBlank()

    /** The rows answer to other words than the ones in the field. */
    val isSearching: Boolean get() = hasWords && (results.isChanging || results.shownQuery.text != text.trim().take(MAX_WORDS))

    companion object {
        const val MAX_WORDS = 72
    }
}

sealed interface GameSearchIntent {
    /** The page was opened again. */
    data object Start : GameSearchIntent

    data class Type(
        val text: String,
    ) : GameSearchIntent

    /** The search key of the keyboard, or a word from the list of recent ones. */
    data class Submit(
        val text: String,
    ) : GameSearchIntent

    /** Something was opened from the results, so these words were good ones. */
    data object Opened : GameSearchIntent

    data class Forget(
        val word: String,
    ) : GameSearchIntent

    data object ForgetAll : GameSearchIntent

    data object Refresh : GameSearchIntent

    data class Results(
        val intent: GameListIntent,
    ) : GameSearchIntent
}
