package me.onvo.feature.games.state

import androidx.compose.runtime.Immutable
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.onvo.core.paging.PageSource
import me.onvo.core.paging.PagedList
import me.onvo.core.paging.PagedPhase
import me.onvo.core.paging.PagedState
import me.onvo.core.result.AppResult
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameQuery

/** Where a list of games comes from. */
enum class GameListOrigin(
    /** The name of the order that is used when nothing else was chosen. */
    val standardSortKey: String,
) {
    Store("games.sort.newest"),
    Saved("games.sort.saved"),
    Played("games.sort.played"),
}

/** Everything a page draws of a [GameList]. */
@Immutable
data class GameListState(
    val origin: GameListOrigin = GameListOrigin.Store,
    /** What the list always filters by, such as the genre of its page. */
    val base: GameQuery = GameQuery(),
    /** What the controls say. */
    val query: GameQuery = base,
    /** What the rows on screen answer to. */
    val shownQuery: GameQuery = base,
    /** Rows of the last query are still on screen. */
    val isChanging: Boolean = false,
    /** Counts finished changes, for TalkBack. */
    val changes: Int = 0,
    val extras: GameExtras = GameExtras(),
    /** What was loaded, with everything that is hidden from this person. */
    val rows: PagedState<Game> = PagedState(),
    /** What is on screen. */
    val games: ImmutableList<Game> = persistentListOf(),
) {
    /** Mode, order or a wish. The genre has a control of its own. */
    val isFiltered: Boolean get() = query.mode != base.mode || query.sort != base.sort || extras.isActive

    val filterCount: Int
        get() = listOf(query.mode != base.mode, query.sort != base.sort, extras.group != null, extras.guests).count { it }

    /** Something that "Clear filters" would reset. */
    val isNarrowed: Boolean get() = isFiltered || query.category != base.category

    /** With nothing to filter, the row of genres would only promise something. */
    val showsFilters: Boolean
        get() = query != base || extras.isActive || (rows.phase !is PagedPhase.Failed && !rows.isEmpty)
}

/** Games that can be searched, filtered and sorted: the Store grid, a genre, a shelf. */
@OptIn(ExperimentalCoroutinesApi::class)
class GameList(
    private val scope: CoroutineScope,
    private val origin: GameListOrigin,
    private val base: GameQuery = GameQuery(),
    private val clock: Clock = Clock.System,
    /** Runs before another query takes the place of the rows. */
    private val beforeChange: () -> Unit = {},
    /** The same games with every later change, without the ones this person does not want to see. */
    private val present: (List<Game>) -> Flow<ImmutableList<Game>> = { flowOf(it.toImmutableList()) },
    private val source: (GameQuery) -> PageSource<Game>,
) {
    private class Taken(
        val index: Int,
        val game: Game,
    )

    private val list = PagedList(scope, source(base), prefetchDistance = 6) { it.id }
    private val shown = MutableStateFlow(GameListState(origin, base, rows = list.state.value))
    val state: StateFlow<GameListState> = shown.asStateFlow()

    private val query: GameQuery get() = shown.value.query
    private var turn = 0
    private var loadedAt: Instant? = null

    /** Rows that left the shelf of saved games, and where they were. */
    private val taken = LinkedHashMap<String, Taken>()

    init {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            combine(
                list.state.flatMapLatest { rows -> present(rows.items).map { rows to it } },
                shown.map { it.extras }.distinctUntilChanged(),
            ) { (rows, games), extras ->
                rows to if (extras.isActive) games.filter(extras::matches).toImmutableList() else games
            }.collect { (rows, games) -> shown.update { it.copy(rows = rows, games = games) } }
        }
    }

    // Loading

    /** For every visit: loads the first time, and again when the last time was a while ago. */
    fun open(): Job = if (isOld()) refresh() else following(list.load())

    /** Loaded, but a while ago. */
    fun isOld(): Boolean = loadedAt?.let { clock.now() - it > MAX_AGE } ?: false

    fun refresh(): Job = following(list.refresh())

    /** A page that starts now is as old as this moment, however long it takes. */
    private fun following(job: Job): Job {
        val asked = clock.now()
        return scope.launch(start = CoroutineStart.UNDISPATCHED) {
            job.join()
            val rows = list.state.value
            if (rows.phase == PagedPhase.Loaded && rows.refreshError == null) {
                loadedAt = maxOf(loadedAt ?: asked, asked)
            }
        }
    }

    /** New numbers and pictures in their old places. Nothing moves under the finger. */
    suspend fun update() {
        if (shown.value.isChanging || list.items.isEmpty()) return
        val current = turn
        val page = (source(query).load(null) as? AppResult.Success)?.value ?: return
        if (page.savedBecause != null || current != turn) return
        val old = list.items.associateBy { it.id }
        for (game in page.items) {
            if (old[game.id]?.let { it != game } == true) list.replace(game)
        }
    }

    fun loadMore(after: Game) = list.loadMore(after)

    fun loadMore(): Job = list.loadMore()

    /** Rows of an earlier visit can not be continued before the first page is there again. */
    fun goOn() {
        scope.launch {
            list.load().join()
            list.loadMore()
        }
    }

    // Filtering

    /** Starts from the top with another query. A second change in between wins. */
    fun change(edit: (GameQuery) -> GameQuery): Job {
        val next = edit(query)
        if (next == query) return finished
        beforeChange()
        turn += 1
        val current = turn
        taken.clear()
        shown.update { it.copy(query = next, isChanging = true) }
        val job = list.change(source(next))
        return scope.launch(start = CoroutineStart.UNDISPATCHED) {
            job.join()
            if (current != turn) return@launch
            shown.update { it.copy(shownQuery = next, isChanging = false, changes = it.changes + 1) }
        }
    }

    fun wish(extras: GameExtras) {
        if (extras != shown.value.extras) shown.update { it.copy(extras = extras, changes = it.changes + 1) }
    }

    /** Genre, mode, order and wishes. The words in the search field have a button of their own. */
    fun clearFilters(): Job {
        wish(GameExtras())
        return change { it.copy(category = base.category, mode = base.mode, sort = base.sort) }
    }

    // The shelf of saved games

    /**
     * A game that lost its bookmark leaves the shelf, and comes back to its place with Undo or
     * after a failure. Returns the ones that left.
     *
     * @param saved what this person changed since the login, by game.
     */
    fun follow(saved: Map<String, Boolean>): List<Game> {
        if (origin != GameListOrigin.Saved) return emptyList()
        val left = mutableListOf<Game>()
        list.items.forEachIndexed { index, game ->
            if (saved[game.id] == false) {
                taken[game.id] = Taken(index, game)
                left += game
            }
        }
        left.forEach { list.remove(it.id) }
        // From the top down, so that every index means what it meant.
        val back = taken.values.filter { saved[it.game.id] != false }.sortedBy { it.index }
        for (row in back) {
            taken.remove(row.game.id)
            if (list.items.none { it.id == row.game.id }) list.insert(row.game, row.index)
        }
        return left
    }

    /** Something was saved elsewhere and is not on this shelf yet. */
    fun misses(saved: Map<String, Boolean>): Boolean {
        if (origin != GameListOrigin.Saved || query != base) return false
        val known = list.items.mapTo(HashSet()) { it.id }
        return saved.any { (game, isSaved) -> isSaved && game !in known }
    }

    private companion object {
        val MAX_AGE = 60.seconds
        val finished: Job = Job().apply { complete() }
    }
}
