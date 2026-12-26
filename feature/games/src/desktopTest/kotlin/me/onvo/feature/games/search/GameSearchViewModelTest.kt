package me.onvo.feature.games.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GameQuery
import me.onvo.domain.games.StoreSections
import me.onvo.feature.games.state.GameListOrigin
import me.onvo.feature.games.state.GameView
import me.onvo.feature.games.state.game
import me.onvo.feature.games.state.gamesOf
import me.onvo.feature.games.support.FakeFollows
import me.onvo.feature.games.support.FakeGames
import me.onvo.feature.games.support.FakeHistory
import me.onvo.feature.games.support.FakeLibrary
import me.onvo.feature.games.support.FakeNetwork
import me.onvo.feature.games.support.ViewModelTest

class GameSearchViewModelTest : ViewModelTest() {
    private val games = FakeGames()
    private val library = FakeLibrary()
    private val history = FakeHistory()

    private fun model(origin: GameListOrigin = GameListOrigin.Store) =
        GameSearchViewModel(origin, games, library, GameView(games, FakeFollows()), history, FakeNetwork())

    @Test
    fun typingAsksOnceAfterAPause() = test {
        games.server.answers[GameQuery(text = "rally")] = gamesOf("r")
        val model = model()
        for (text in listOf("r", "ra", "rally ")) model.onIntent(GameSearchIntent.Type(text))
        assertTrue(model.state.value.isSearching)
        advanceTimeBy(300)
        runCurrent()
        assertEquals(listOf(GameQuery(text = "rally")), games.server.asked)
        assertFalse(model.state.value.isSearching)
        assertEquals(
            listOf("r"),
            model.state.value.results.games
                .map { it.id },
        )
        assertEquals(persistentListOf(), history.words.value, "Only words that led somewhere are kept.")
    }

    @Test
    fun theSearchKeyDoesNotWaitAndKeepsTheWords() = test {
        val model = model()
        model.onIntent(GameSearchIntent.Submit(" rally "))
        assertEquals(listOf(GameQuery(text = "rally")), games.server.asked)
        assertEquals(listOf("rally"), history.words.value.toList())
        advanceTimeBy(300)
        runCurrent()
        assertEquals(1, games.server.asked.size)
    }

    @Test
    fun aClearedFieldShowsTheRecentWordsAndAsksNothing() = test {
        history.remember("rally")
        val model = model()
        model.onIntent(GameSearchIntent.Type("x"))
        model.onIntent(GameSearchIntent.Type("  "))
        advanceTimeBy(300)
        runCurrent()
        assertFalse(model.state.value.hasWords)
        assertEquals(
            listOf("rally"),
            model.state.value.recent
                .toList(),
        )
        assertEquals(emptyList(), games.server.asked)
    }

    @Test
    fun knownGamesAnswerAtOnce() = test {
        games.store.value = StoreSections(popular = gamesOf("rally", "moon").toImmutableList())
        val model = model()
        model.onIntent(GameSearchIntent.Type("RALLY"))
        assertEquals(
            listOf("rally"),
            model.state.value.quick
                .map { it.id },
        )
    }

    @Test
    fun genresAndCreatorsAreSuggested() = test {
        games.server.answers[GameQuery(text = "puz")] = listOf(game("a", creator = "puzzler"), game("b", creator = "puzzler"), game("c"))
        val model = model()
        model.onIntent(GameSearchIntent.Submit("puz"))
        assertEquals(
            listOf(GameCategory.Puzzle),
            model.state.value.genres
                .toList(),
        )
        assertEquals(
            listOf("puzzler"),
            model.state.value.creators
                .map { it.creator },
        )
    }

    @Test
    fun aShelfIsSearchedOnTheShelf() = test {
        library.played.answers[GameQuery(text = "a")] = gamesOf("a")
        val model = model(GameListOrigin.Played)
        model.onIntent(GameSearchIntent.Submit("a"))
        assertEquals(
            listOf("a"),
            model.state.value.results.games
                .map { it.id },
        )
        assertEquals(emptyList(), games.server.asked)
    }
}
