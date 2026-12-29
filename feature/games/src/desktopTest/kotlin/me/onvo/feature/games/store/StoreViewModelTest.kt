package me.onvo.feature.games.store

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GameQuery
import me.onvo.domain.games.StoreSections
import me.onvo.feature.games.state.GameListIntent
import me.onvo.feature.games.state.GameView
import me.onvo.feature.games.state.TestClock
import me.onvo.feature.games.state.game
import me.onvo.feature.games.state.gamesOf
import me.onvo.feature.games.support.FakeFollows
import me.onvo.feature.games.support.FakeGames
import me.onvo.feature.games.support.FakeNetwork
import me.onvo.feature.games.support.FakePlay
import me.onvo.feature.games.support.ViewModelTest

class StoreViewModelTest : ViewModelTest() {
    private val games = FakeGames()
    private val follows = FakeFollows()
    private val play = FakePlay()
    private val network = FakeNetwork()

    private fun model() = StoreViewModel(games, GameView(games, follows), play, network, TestClock())

    private fun List<Game>.ids() = map { it.id }

    @Test
    fun shelvesAndGridComeWithTheFirstVisit() = test {
        games.server.answers[GameQuery()] = gamesOf("a", "b", "c")
        games.sections = StoreSections(featured = gamesOf("a", "b").toImmutableList(), played = gamesOf("p").toImmutableList())
        val model = model()
        assertTrue(model.state.value.isLoadingShelves)
        backgroundScope.launch { model.watch() }
        runCurrent()
        val state = model.state.value
        assertFalse(state.isLoadingShelves)
        assertEquals(listOf("a", "b"), state.featured.ids())
        assertEquals(listOf("a", "b", "c"), state.grid.games.ids())
        assertEquals(listOf("p"), play.prefetched, "The game to go on with is loaded ahead.")
    }

    @Test
    fun shelvesWithTooFewGamesStayAway() = test {
        games.sections = StoreSections(popular = gamesOf("a", "b").toImmutableList(), topRated = gamesOf("a", "b", "c").toImmutableList())
        games.unavailable.value = persistentSetOf("c")
        val model = model()
        backgroundScope.launch { model.watch() }
        runCurrent()
        assertEquals(emptyList(), model.state.value.popular)
        assertEquals(emptyList(), model.state.value.topRated, "Two games are no ranking.")
    }

    @Test
    fun blockedCreatorsAreGoneEverywhereAtOnce() = test {
        val rows = listOf(game("a"), game("b", creator = "ben"))
        games.server.answers[GameQuery()] = rows
        games.sections = StoreSections(featured = rows.toImmutableList())
        val model = model()
        backgroundScope.launch { model.watch() }
        runCurrent()
        follows.block("ben-id")
        assertEquals(
            listOf("a"),
            model.state.value.grid.games
                .ids(),
        )
        assertEquals(
            listOf("a"),
            model.state.value.featured
                .ids(),
        )
    }

    @Test
    fun aSaveShowsOnEveryShelf() = test {
        games.server.answers[GameQuery()] = gamesOf("a")
        games.sections = StoreSections(featured = gamesOf("a").toImmutableList())
        val model = model()
        backgroundScope.launch { model.watch() }
        runCurrent()
        games.changed.value = mapOf("a" to game("a", saved = true))
        assertTrue(
            model.state.value.grid.games
                .single()
                .isSaved,
        )
        assertTrue(
            model.state.value.featured
                .single()
                .isSaved,
        )
    }

    @Test
    fun filtersTurnTheStoreIntoResultsAndAGenreDoesNot() = test {
        val model = model()
        model.onIntent(StoreIntent.Grid(GameListIntent.Genre(GameCategory.Puzzle)))
        assertTrue(model.state.value.showsShelves)
        model.onIntent(StoreIntent.Grid(GameListIntent.Sort(GameQuery.Sort.Rating)))
        assertFalse(model.state.value.showsShelves)
    }

    @Test
    fun theWayBackOnlineLoadsAgain() = test {
        val model = model()
        backgroundScope.launch { model.watch() }
        runCurrent()
        network.isOnline.value = false
        assertFalse(model.state.value.isOnline)
        games.storeLoads.clear()
        network.isOnline.value = true
        assertEquals(listOf(true), games.storeLoads)
    }

    @Test
    fun numbersStayFreshWithoutMovingAnything() = test {
        games.server.answers[GameQuery()] = gamesOf("a", "b")
        val model = model()
        backgroundScope.launch { model.watch() }
        runCurrent()
        games.server.answers[GameQuery()] = listOf(game("b", votes = 7), game("a"))
        advanceTimeBy(31.seconds)
        runCurrent()
        val rows = model.state.value.grid.games
        assertEquals(listOf("a", "b"), rows.ids())
        assertEquals(7, rows[1].ratingCount)
    }

    @Test
    fun pullingDownEndsWhenEverythingIsThere() = test {
        val model = model()
        model.onIntent(StoreIntent.Refresh)
        assertFalse(model.state.value.isRefreshing)
        assertEquals(listOf(true), games.storeLoads)
    }

    @Test
    fun aPosterThatStaysIsLoadedAhead() = test {
        val model = model()
        model.onIntent(StoreIntent.Settle(game("a")))
        assertEquals(listOf("a"), play.prefetched)
    }

    @Test
    fun featuredGameIsPrefetchedWhenNoPlayedHistory() = test {
        games.sections = StoreSections(featured = gamesOf("hero", "second").toImmutableList())
        val model = model()
        backgroundScope.launch { model.watch() }
        runCurrent()
        assertEquals(listOf("hero"), play.prefetched)
    }

    @Test
    fun genreTilesTakeTheBestGameWithArt() {
        fun of(
            id: String,
            genre: GameCategory,
            cover: String? = "/cover.webp",
        ) = game(id).let { it.copy(manifest = it.manifest.copy(category = genre, images = listOfNotNull(cover).toImmutableList())) }
        val known =
            listOf(
                of("plain", GameCategory.Racing, cover = null),
                of("fast", GameCategory.Racing),
                of("faster", GameCategory.Racing),
                of("cards", GameCategory.Party),
                of("blocks", GameCategory.Puzzle),
            )
        val tiles = StoreViewModel.genreTiles(known)
        assertEquals(setOf(GameCategory.Racing, GameCategory.Party, GameCategory.Puzzle), tiles.map { it.genre }.toSet())
        assertEquals("fast", tiles.first { it.genre == GameCategory.Racing }.game.id)
        assertEquals(persistentListOf(), StoreViewModel.genreTiles(known.take(3)), "One genre is nothing to choose from.")
    }
}
