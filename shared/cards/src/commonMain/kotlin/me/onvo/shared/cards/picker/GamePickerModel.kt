package me.onvo.shared.cards.picker

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.paging.Page
import me.onvo.core.paging.PageSource
import me.onvo.core.paging.PagedList
import me.onvo.core.paging.PagedPhase
import me.onvo.core.paging.PagedState
import me.onvo.core.result.map
import me.onvo.core.state.Debouncer
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameQuery
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.games.LibraryRepository

/** What a [GamePicker] chooses. */
enum class PickerSection {
    /** The game itself. */
    Games,

    /** An invitation to play a game with rooms. */
    Invite,

    /** One of the open rooms. */
    Rooms,
}

/** Which games a [GamePicker] lists while nobody searches. */
enum class PickerShelf { All, Saved, Played }

@Immutable
data class GamePickerState(
    val section: PickerSection = PickerSection.Games,
    val shelf: PickerShelf = PickerShelf.All,
    val text: String = "",
    val games: ImmutableList<Game>,
    /** Nothing is known yet, so an empty list says nothing. */
    val isSearching: Boolean = true,
    val error: AppError? = null,
    val isLoadingMore: Boolean = false,
    val moreError: AppError? = null,
    /** The game whose rooms are open in the list. */
    val expanded: String? = null,
)

/** The games to choose from, for a post, a story, a chat or a room. */
@Stable
class GamePickerModel(
    private val scope: CoroutineScope,
    private val games: GamesRepository,
    private val library: LibraryRepository,
    first: PickerSection = PickerSection.Games,
) {
    private data class Choice(
        val section: PickerSection,
        val shelf: PickerShelf = PickerShelf.All,
        val text: String = "",
        val expanded: String? = null,
    )

    private val choice = MutableStateFlow(Choice(first))
    private val list = PagedList(scope, source()) { it.id }
    private val debounce = Debouncer(scope, 180.milliseconds)
    private var filling: Job? = null

    val state: Flow<GamePickerState> = combine(choice, list.state, ::state)

    fun first(): GamePickerState = state(choice.value, list.state.value)

    private fun state(
        choice: Choice,
        list: PagedState<Game>,
    ): GamePickerState {
        val shown = fitting(list.items, choice.section)
        return GamePickerState(
            section = choice.section,
            shelf = choice.shelf,
            text = choice.text,
            games = shown,
            isSearching = list.isFirstLoad || (choice.section == PickerSection.Rooms && shown.isEmpty() && list.isLoadingMore),
            error = (list.phase as? PagedPhase.Failed)?.error,
            isLoadingMore = list.isLoadingMore,
            moreError = list.moreError,
            expanded = choice.expanded,
        )
    }

    /**
     * What belongs into the section. The server sorts out games for one only in a search, and a
     * pasted address can name any game.
     */
    private fun fitting(
        items: List<Game>,
        section: PickerSection,
    ): ImmutableList<Game> = when (section) {
        PickerSection.Games -> items
        PickerSection.Invite -> items.filter { it.isMultiplayer }
        PickerSection.Rooms -> items.filter { (it.publicRooms ?: 0) > 0 }
    }.toImmutableList()

    /** Loads the first page once, or again after it failed. */
    fun load() = fillAfter { list.load() }

    fun show(section: PickerSection) {
        val now = choice.value
        if (section == now.section) return
        // Solo games are in the first section only. The other two share one list.
        val isSameList = section != PickerSection.Games && now.section != PickerSection.Games
        choice.update { it.copy(section = section, expanded = null) }
        fillAfter { if (isSameList) null else list.change(source()) }
    }

    fun show(shelf: PickerShelf) {
        if (shelf == choice.value.shelf) return
        choice.update { it.copy(shelf = shelf, expanded = null) }
        fillAfter { list.change(source()) }
    }

    fun search(text: String) {
        val next = GameSearch.typed(text)
        if (next == choice.value.text) return
        choice.update { it.copy(text = next, expanded = null) }
        debounce { fillAfter { list.change(source()) } }
    }

    fun toggle(game: Game) = choice.update { it.copy(expanded = game.id.takeIf { id -> id != it.expanded }) }

    fun appeared(game: Game) = list.loadMore(after = game)

    fun retryMore() {
        list.loadMore()
    }

    private fun source(): PageSource<Game> {
        val now = choice.value
        GameSearch.linkedGame(now.text)?.let { id -> return PageSource { games.load(id).map { Page(listOf(it)) } } }
        val mode = if (now.section == PickerSection.Games) GameQuery.Mode.All else GameQuery.Mode.Online
        val query = GameQuery(text = GameSearch.query(now.text), mode = mode)
        return when (now.shelf) {
            PickerShelf.All -> games.games(query)
            PickerShelf.Saved -> library.saved(query)
            PickerShelf.Played -> library.played(query)
        }
    }

    /** The server can not filter by rooms, so a page can hold none that belong here. */
    private fun fillAfter(work: () -> Job?) {
        filling?.cancel()
        filling =
            scope.launch {
                work()?.join()
                var extra = 0
                while (choice.value.section == PickerSection.Rooms && extra < MOST_EXTRA_PAGES) {
                    val now = list.state.value
                    if (!now.hasMore || now.moreError != null || fitting(now.items, PickerSection.Rooms).size >= ONE_SCREEN) return@launch
                    extra += 1
                    list.loadMore().join()
                }
            }
    }

    private companion object {
        const val MOST_EXTRA_PAGES = 5
        const val ONE_SCREEN = 8
    }
}
