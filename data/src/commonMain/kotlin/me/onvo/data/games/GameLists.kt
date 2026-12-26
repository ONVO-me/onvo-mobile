package me.onvo.data.games

import kotlin.concurrent.Volatile
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import me.onvo.core.error.AppError
import me.onvo.core.paging.Offsets
import me.onvo.core.paging.Page
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.core.result.map
import me.onvo.data.api.Api
import me.onvo.data.api.ApiRequest
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameQuery

/** Pages of games from the Store and from the shelves of a member. Everything they bring goes into the [GameBook]. */
class GameLists(
    private val api: Api,
    private val book: GameBook,
    scope: CoroutineScope,
) {
    enum class Shelf(
        val path: String,
    ) {
        Store("games"),
        Saved("games/library"),
        Played("games/library/played"),
    }

    private data class Question(
        val shelf: Shelf,
        val query: GameQuery,
        val limit: Int,
        val offset: Int,
    )

    /** The grid and the shelf above it begin with the same page and share its request. */
    private val shared = Shared<Question, Page<Game>>(scope)

    internal var onGames: (List<Game>) -> Unit = {}

    private val plays = MutableStateFlow<ImmutableList<String>>(persistentListOf())
    val justPlayed: StateFlow<ImmutableList<String>> = plays.asStateFlow()

    @Volatile
    private var playsRead = 0

    @Volatile
    private var playsCounted = 0

    fun source(
        shelf: Shelf,
        query: GameQuery,
    ): PageSource<Game> = PageSource.of(
        cached = { saved(shelf, query)?.let { Page(it) } },
        load = { cursor -> page(Question(shelf, query, GameQuery.PAGE_SIZE, Offsets.read(cursor))) },
    )

    /** The first games of a list. */
    suspend fun load(
        shelf: Shelf,
        query: GameQuery,
        limit: Int = GameQuery.PAGE_SIZE,
    ): AppResult<List<Game>, AppError> = page(Question(shelf, query, limit, 0)).map { it.items }

    /** What the list began with the last time. */
    suspend fun saved(
        shelf: Shelf,
        query: GameQuery,
    ): List<Game>? = api
        .offsetPage({ request(Question(shelf, query, GameQuery.PAGE_SIZE, it)) }) { it.game() }
        .cached()
        ?.items
        ?.let(book::remember)

    private fun request(question: Question) = ApiRequest.games(question.shelf.path, question.query, question.limit, question.offset)

    private suspend fun page(question: Question): AppResult<Page<Game>, AppError> = shared.run(question) {
        val since = book.now()
        val counted = playsCounted
        val source = api.offsetPage({ request(question.copy(offset = it)) }) { it.game() }
        val answer = source.load(if (question.offset == 0) null else Offsets.cursor(question.offset))
        if (answer is AppResult.Success && question.shelf == Shelf.Played && question.offset == 0) playsRead = counted
        answer.map { page ->
            // Without a connection these are the rows of the last visit, which are no news.
            val games = if (page.savedBecause == null) book.take(page.items, since).also(onGames) else book.remember(page.items)
            page.copy(items = games)
        }
    }

    /** Something was played after the shelf of played games was read. */
    fun hasNewPlays(): Boolean = playsCounted > playsRead

    fun played(game: String) {
        playsCounted++
        plays.update { (listOf(game) + it.filter { other -> other != game }).toImmutableList() }
    }

    suspend fun clear() {
        shared.clear()
        plays.value = persistentListOf()
        playsRead = 0
        playsCounted = 0
    }
}
