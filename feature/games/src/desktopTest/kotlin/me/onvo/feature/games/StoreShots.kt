package me.onvo.feature.games

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.error.AppError
import me.onvo.core.paging.PagedPhase
import me.onvo.core.paging.PagedState
import me.onvo.core.text.Strings
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalBottomInset
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GameQuery
import me.onvo.feature.games.genre.GenreScreen
import me.onvo.feature.games.genre.GenreState
import me.onvo.feature.games.library.LibraryScreen
import me.onvo.feature.games.library.LibrarySignIn
import me.onvo.feature.games.library.LibraryState
import me.onvo.feature.games.list.FilterChoices
import me.onvo.feature.games.search.GameSearchScreen
import me.onvo.feature.games.search.GameSearchState
import me.onvo.feature.games.state.GameExtras
import me.onvo.feature.games.state.GameListOrigin
import me.onvo.feature.games.store.GamesHeader
import me.onvo.feature.games.store.GamesHeaderState
import me.onvo.feature.games.store.GamesPart
import me.onvo.feature.games.store.Rail
import me.onvo.feature.games.store.StoreScreen
import me.onvo.feature.games.store.StoreState
import me.onvo.feature.games.store.StoreViewModel
import me.onvo.feature.games.support.loaded
import me.onvo.feature.games.support.sampleGames
import me.onvo.feature.games.support.sampleRooms
import me.onvo.navigation.AppLink.LibraryShelf
import me.onvo.shared.cards.rooms.RoomCard
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.extremeShots
import me.onvo.testkit.shoot
import me.onvo.testkit.standardShots

/** Pictures of every page and state, in `build/shots`. */
class StoreShots {
    private val quick = listOf(ShotSpec(), ShotSpec(isDark = false, language = "ar"))

    private fun picture(
        name: String,
        specs: List<ShotSpec> = quick,
        content: @Composable (language: String) -> Unit,
    ) = shoot(
        name,
        specs,
        theme = { spec, page ->
            Strings.setLanguage(spec.language)
            OnvoTheme(spec.isDark, spec.language) { CompositionLocalProvider(LocalBottomInset provides 84.dp, content = page) }
        },
    ) { content(LocalLanguage.current) }

    private fun store(language: String): StoreState {
        val games = sampleGames(language)
        return StoreState(
            grid = loaded(games, hasMore = true),
            featured = games.take(4).toImmutableList(),
            played = games.drop(3).take(4).toImmutableList(),
            popular = games.reversed().take(6).toImmutableList(),
            topRated = games.sortedByDescending { it.ratingAverage ?: 0.0 }.take(9).toImmutableList(),
            genres = StoreViewModel.genreTiles(games),
            isLoadingShelves = false,
        )
    }

    @Composable
    private fun at(
        item: Int,
        offset: Int = 0,
    ) = remember { LazyGridState(item, offset) }

    @Composable
    private fun Store(
        state: StoreState,
        language: String,
        grid: LazyGridState = at(0),
    ) {
        val header = remember { GamesHeaderState() }
        OnvoPage(
            topBar = {
                GamesHeader(
                    part = GamesPart.Games,
                    isMember = true,
                    hasGames = true,
                    onSelectPart = {},
                    onSearchGames = {},
                    onAnalytics = {},
                    onToggleRoomsSearch = {},
                    onCreateRoom = {},
                    onLibrary = {},
                    onProjects = {},
                    onBuildChats = {},
                    state = header,
                )
            },
        ) { padding ->
            StoreScreen(state, {}, header, padding, grid, rooms = { margin ->
                Rail(tr("rooms.playingNow"), margin, onSeeAll = {}) {
                    items(sampleRooms(language)) { RoomCard(it, Modifier.width(280.dp)) }
                }
            })
        }
    }

    @Test
    fun storeTop() = shots("store-top", standardShots + extremeShots) { Store(store(it), it) }

    @Test
    fun storeShelves() = shots("store-shelves", standardShots) { Store(store(it), it, at(1)) }

    @Test
    fun storeRanking() = shots("store-ranking", standardShots) { Store(store(it), it, at(3)) }

    @Test
    fun storeGrid() = shots("store-grid", standardShots + extremeShots) { Store(store(it), it, at(8, 60)) }

    @Test
    fun storeLoading() = shots("store-loading") { Store(StoreState(), it) }

    @Test
    fun storeEmpty() = shots("store-empty") { Store(StoreState(grid = loaded(persistentListOf()), isLoadingShelves = false), it) }

    @Test
    fun storeFailed() = shots("store-failed") {
        val rows = PagedState<Game>(phase = PagedPhase.Failed(AppError.Network.NoConnection()))
        Store(StoreState(grid = loaded(persistentListOf()).copy(rows = rows), isLoadingShelves = false, isOnline = false), it)
    }

    @Test
    fun storeFiltered() = shots("store-filtered") {
        val games = sampleGames(it)
        val query = GameQuery(category = GameCategory.Racing, sort = GameQuery.Sort.Rating, mode = GameQuery.Mode.Online)
        Store(store(it).copy(grid = loaded(games, query = query).copy(base = GameQuery(), extras = GameExtras(4, true))), it)
    }

    @Test
    fun filters() = shots("filters", quick + ShotSpec(width = 320, height = 640, fontScale = 2f)) {
        val list = loaded(sampleGames(it)).copy(extras = GameExtras(4, true))
        Box(Modifier.fillMaxSize().background(OnvoTheme.colors.canvas)) { FilterChoices(list, {}, {}) }
    }

    @Test
    fun genre() = shots("genre", quick + extremeShots) {
        val base = GameQuery(category = GameCategory.Racing)
        GenreScreen(GenreState(GameCategory.Racing, loaded(sampleGames(it), base = base)), {}, {})
    }

    @Composable
    private fun Library(
        state: LibraryState,
        shelf: LibraryShelf = LibraryShelf.Saved,
    ) = OnvoPage(topBar = { OnvoTopBar(tr("games.section.library"), onBack = {}) }) { LibraryScreen(state, shelf, {}, it) }

    @Test
    fun library() = shots("library", standardShots + extremeShots) {
        Library(LibraryState(saved = loaded(sampleGames(it), GameListOrigin.Saved)))
    }

    @Test
    fun libraryEmpty() = shots("library-empty") {
        Library(
            LibraryState(saved = loaded(persistentListOf(), GameListOrigin.Saved), suggestions = sampleGames(it).take(3).toImmutableList()),
        )
    }

    @Test
    fun libraryGuest() = shots("library-guest") {
        OnvoPage(topBar = { OnvoTopBar(tr("games.section.library"), onBack = {}) }) { LibrarySignIn(it) {} }
    }

    @Composable
    private fun Search(state: GameSearchState) = GameSearchScreen(state, {}, {}, focuses = false)

    @Test
    fun searchStart() = shots("search-start", quick + extremeShots.take(1)) {
        Search(
            GameSearchState(
                recent =
                    if (it ==
                        "ar"
                    ) {
                        persistentListOf("سباق", "ألغاز")
                    } else {
                        persistentListOf("rally", "puzzle with friends")
                    },
            ),
        )
    }

    @Test
    fun searchFound() = shots("search-found", quick + extremeShots.takeLast(1)) {
        val games = sampleGames(it)
        val query = GameQuery(text = "a")
        Search(
            GameSearchState(
                text = "a",
                results = loaded(games, query = query).copy(base = GameQuery()),
                genres = persistentListOf(GameCategory.Action, GameCategory.Adventure),
                creators = games.take(2).toImmutableList(),
            ),
        )
    }

    @Test
    fun searchNothing() = shots("search-nothing") {
        Search(
            GameSearchState(text = "qwx", results = loaded(persistentListOf(), query = GameQuery(text = "qwx")).copy(base = GameQuery())),
        )
    }

    private fun shots(
        name: String,
        specs: List<ShotSpec> = quick,
        content: @Composable (String) -> Unit,
    ) {
        picture(name, specs, content)
    }
}
