package me.onvo.feature.rooms.parts

import androidx.compose.runtime.Immutable
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import me.onvo.core.format.trimmedTo
import me.onvo.core.paging.PagedList
import me.onvo.core.paging.PagedState
import me.onvo.core.state.Debouncer
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameLimits
import me.onvo.domain.games.GameQuery
import me.onvo.domain.games.GamesRepository

/** The list a multiplayer game is chosen from. */
@Immutable
data class GameSearchState(
    val text: String = "",
    val games: PagedState<Game> = PagedState(),
)

/** Games with rooms, page by page, with a search that follows the typing. */
class GameSearch(
    scope: CoroutineScope,
    private val games: GamesRepository,
) {
    private val typed = MutableStateFlow("")
    val text: StateFlow<String> = typed.asStateFlow()

    private val list = PagedList(scope, source("")) { it.id }
    val found: StateFlow<PagedState<Game>> = list.state

    private val pause = Debouncer(scope, 180.milliseconds)
    private var asked = ""

    fun load() {
        list.load()
    }

    fun retry() {
        list.refresh()
    }

    fun loadMore() {
        list.loadMore()
    }

    fun search(text: String) {
        typed.value = text
        val query = text.trimmedTo(GameLimits.search)
        // Spaces at the end are no new question.
        if (query == asked) return
        asked = query
        pause { list.change(source(query)) }
    }

    private fun source(text: String) = games.games(GameQuery(text, mode = GameQuery.Mode.Online, sort = GameQuery.Sort.Popular))
}
