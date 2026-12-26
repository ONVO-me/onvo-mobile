package me.onvo.feature.games.library

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import me.onvo.core.error.AppError
import me.onvo.domain.games.GameQuery
import me.onvo.domain.games.StoreSections
import me.onvo.feature.games.state.GameView
import me.onvo.feature.games.state.TestClock
import me.onvo.feature.games.state.game
import me.onvo.feature.games.state.gamesOf
import me.onvo.feature.games.support.FakeFollows
import me.onvo.feature.games.support.FakeGames
import me.onvo.feature.games.support.FakeLibrary
import me.onvo.feature.games.support.FakeNetwork
import me.onvo.feature.games.support.ViewModelTest
import me.onvo.navigation.AppLink.LibraryShelf

class LibraryViewModelTest : ViewModelTest() {
    private val library = FakeLibrary()
    private val games = FakeGames()
    private val effects = mutableListOf<LibraryEffect>()

    private fun TestScope.model(shelf: LibraryShelf = LibraryShelf.Saved): LibraryViewModel {
        val model = LibraryViewModel(library, games, GameView(games, FakeFollows()), FakeNetwork(), TestClock())
        backgroundScope.launch { model.effects.collect { effects += it } }
        backgroundScope.launch { model.watch(shelf) }
        return model
    }

    private val LibraryViewModel.savedIds get() =
        state.value.saved.games
            .map { it.id }

    @Test
    fun aRemovedGameLeavesAndUndoBringsItToItsPlace() = test {
        library.saved.answers[GameQuery()] = listOf("a", "b", "c").map { game(it, saved = true) }
        val model = model()
        val row = model.state.value.saved.games[1]
        model.onIntent(LibraryIntent.Remove(row))
        assertEquals(listOf("a", "c"), model.savedIds)
        assertEquals("b", assertIs<LibraryEffect.Removed>(effects.single()).game.id)
        model.onIntent(LibraryIntent.Restore(row))
        assertEquals(listOf("a", "b", "c"), model.savedIds)
    }

    @Test
    fun aRefusedRemovalBringsTheRowBackAndSaysSo() = test {
        library.saved.answers[GameQuery()] = listOf(game("a", saved = true))
        library.error = AppError.Network.NoConnection()
        val model = model()
        model.onIntent(
            LibraryIntent.Remove(
                model.state.value.saved.games
                    .single(),
            ),
        )
        assertEquals(listOf("a"), model.savedIds)
        assertTrue(effects.any { it is LibraryEffect.Failed })
    }

    @Test
    fun aGameSavedElsewhereAppears() = test {
        library.saved.answers[GameQuery()] = listOf(game("a", saved = true))
        val model = model()
        library.saved.answers[GameQuery()] = listOf(game("b", saved = true), game("a", saved = true))
        library.setSaved(game("b"), true)
        assertEquals(listOf("b", "a"), model.savedIds)
    }

    @Test
    fun anEmptyShelfSuggestsGamesThatAreNotSaved() = test {
        games.sections = StoreSections(featured = (listOf(game("s", saved = true)) + gamesOf("a", "b", "c", "d")).toImmutableList())
        assertEquals(
            listOf("a", "b", "c"),
            model()
                .state.value.suggestions
                .map { it.id },
        )
    }

    @Test
    fun aPlayBringsTheShelfOfPlayedGamesUpToDate() = test {
        library.played.answers[GameQuery()] = gamesOf("a", "b")
        val model = model(LibraryShelf.Played)
        assertEquals(1, library.played.asked.size)
        library.justPlayed.value = persistentListOf("b")
        backgroundScope.launch { model.watch(LibraryShelf.Played) }
        assertEquals(2, library.played.asked.size)
        backgroundScope.launch { model.watch(LibraryShelf.Played) }
        assertEquals(2, library.played.asked.size, "Nothing new was played.")
    }
}
