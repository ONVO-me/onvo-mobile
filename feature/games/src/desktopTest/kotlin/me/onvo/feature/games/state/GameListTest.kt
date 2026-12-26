package me.onvo.feature.games.state

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import me.onvo.core.error.AppError
import me.onvo.core.paging.PagedPhase
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GameQuery

class GameListTest {
    private val server = StoreServer()
    private val clock = TestClock()

    private fun test(body: suspend TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher(), testBody = body)

    private fun CoroutineScope.list(
        origin: GameListOrigin = GameListOrigin.Store,
        base: GameQuery = GameQuery(),
    ) = GameList(this, origin, base, clock, source = server::source)

    private fun TestScope.shelf(vararg ids: String): GameList {
        server.answers[GameQuery()] = ids.map { game(it, saved = true) }
        return backgroundScope.list(GameListOrigin.Saved).also { it.open() }
    }

    private val GameList.ids get() =
        state.value.rows.items
            .map { it.id }

    // Filtering

    @Test
    fun theLastOfTwoChangesWins() = test {
        val puzzle = GameQuery(category = GameCategory.Puzzle)
        val racing = GameQuery(category = GameCategory.Racing)
        server.answers += mapOf(GameQuery() to gamesOf("a"), puzzle to gamesOf("p"), racing to gamesOf("r"))
        val list = backgroundScope.list()
        list.open()
        server.hold(puzzle)
        list.change { it.copy(category = GameCategory.Puzzle) }
        assertTrue(list.state.value.isChanging)
        assertEquals(listOf("a"), list.ids, "The old rows stay until the new ones are there.")
        list.change { it.copy(category = GameCategory.Racing) }
        server.release(puzzle)
        assertEquals(listOf("r"), list.ids)
        assertEquals(racing, list.state.value.shownQuery)
        assertFalse(list.state.value.isChanging)
        assertEquals(1, list.state.value.changes)
    }

    @Test
    fun clearFiltersKeepsTheWordsAndTheGenreOfThePage() = test {
        val list = backgroundScope.list(base = GameQuery(category = GameCategory.Puzzle))
        assertFalse(list.state.value.isNarrowed)
        list.change { it.copy(text = "maya", sort = GameQuery.Sort.Rating, mode = GameQuery.Mode.Solo) }
        assertTrue(list.state.value.isNarrowed)
        list.clearFilters()
        assertFalse(list.state.value.isNarrowed)
        assertEquals(GameQuery(text = "maya", category = GameCategory.Puzzle), list.state.value.query)
    }

    @Test
    fun theSameQueryAsksNothing() = test {
        val list = backgroundScope.list()
        list.open()
        val count = server.asked.size
        list.change { it.copy(category = null) }
        assertEquals(count, server.asked.size)
    }

    @Test
    fun filtersHideOnlyWhileThereIsNothingToFilter() = test {
        val list = backgroundScope.list()
        list.open()
        assertFalse(list.state.value.showsFilters, "An empty store has no genres to choose from.")
        list.change { it.copy(category = GameCategory.Party) }
        assertTrue(list.state.value.showsFilters, "The way back stays.")
    }

    // Freshness

    @Test
    fun aVisitAfterAMinuteLoadsAgain() = test {
        val list = shelf("a")
        list.open()
        assertEquals(1, server.asked.size)
        clock.advance(61.seconds)
        list.open()
        assertEquals(2, server.asked.size)
    }

    @Test
    fun aFailedLoadIsTriedAgainOnTheNextVisit() = test {
        server.error = AppError.Network.NoConnection()
        val list = backgroundScope.list()
        list.open()
        assertTrue(list.state.value.rows.phase is PagedPhase.Failed)
        assertFalse(list.isOld())
        server.error = null
        server.answers[GameQuery()] = gamesOf("a")
        list.open()
        assertEquals(listOf("a"), list.ids)
    }

    @Test
    fun anUpdateChangesNumbersAndNoPlaces() = test {
        server.answers[GameQuery()] = gamesOf("a", "b")
        val list = backgroundScope.list()
        list.open()
        server.answers[GameQuery()] = listOf(game("new"), game("b", votes = 7), game("a"))
        list.update()
        assertEquals(listOf("a", "b"), list.ids)
        assertEquals(
            7,
            list.state.value.rows.items
                .last()
                .ratingCount,
        )
    }

    // The shelf of saved games

    @Test
    fun undoPutsTheGameBackInItsPlace() = test {
        val list = shelf("a", "b", "c")
        assertEquals(listOf("b"), list.follow(mapOf("b" to false)).map { it.id })
        assertEquals(listOf("a", "c"), list.ids)
        assertTrue(list.follow(mapOf("b" to false)).isEmpty(), "It left only once.")
        assertTrue(list.follow(mapOf("b" to true)).isEmpty())
        assertEquals(listOf("a", "b", "c"), list.ids)
    }

    @Test
    fun aFailedRemovalComesBackToo() = test {
        val list = shelf("a", "b")
        list.follow(mapOf("a" to false))
        list.follow(emptyMap())
        assertEquals(listOf("a", "b"), list.ids)
    }

    @Test
    fun twoRemovedGamesReturnInOrder() = test {
        val list = shelf("a", "b", "c", "d")
        list.follow(mapOf("b" to false, "c" to false))
        assertEquals(listOf("a", "d"), list.ids)
        list.follow(emptyMap())
        assertEquals(listOf("a", "b", "c", "d"), list.ids)
    }

    @Test
    fun anOldAnswerDoesNotBringARemovedGameBack() = test {
        val list = shelf("a", "b")
        list.follow(mapOf("a" to false))
        list.refresh()
        list.follow(mapOf("a" to false))
        assertEquals(listOf("b"), list.ids)
    }

    @Test
    fun aGameSavedElsewhereIsMissing() = test {
        val list = shelf("a")
        assertFalse(list.misses(mapOf("a" to true, "b" to false)))
        assertTrue(list.misses(mapOf("b" to true)))
    }

    @Test
    fun otherListsKeepGamesWithoutABookmark() = test {
        server.answers[GameQuery()] = gamesOf("a")
        val list = backgroundScope.list(GameListOrigin.Played)
        list.open()
        assertTrue(list.follow(mapOf("a" to false)).isEmpty())
        assertEquals(listOf("a"), list.ids)
        assertFalse(list.misses(mapOf("b" to true)))
    }
}
