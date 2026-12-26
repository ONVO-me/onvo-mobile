package me.onvo.feature.games.state

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import me.onvo.domain.games.GameQuery

class GameExtrasTest {
    private val duo = game("duo").let { it.copy(manifest = it.manifest.copy(capacity = 2, guests = false)) }
    private val party = game("party").let { it.copy(manifest = it.manifest.copy(capacity = 8, guests = true)) }
    private val alone = game("alone", online = false).let { it.copy(manifest = it.manifest.copy(capacity = 1, guests = true)) }

    @Test
    fun aGroupNeedsAGameWithEnoughSeats() {
        val extras = GameExtras(group = 4)
        assertEquals(listOf(party), listOf(duo, party, alone).filter(extras::matches))
    }

    @Test
    fun guestsJoinOnlyWhereThereAreRooms() {
        assertEquals(listOf(party), listOf(duo, party, alone).filter(GameExtras(guests = true)::matches))
    }

    @Test
    fun wishesSortOutWhatWasLoadedAndLeaveWithTheFilters() = runTest(UnconfinedTestDispatcher()) {
        val server = StoreServer()
        server.answers[GameQuery()] = listOf(duo, party, alone)
        val list = GameList(backgroundScope, GameListOrigin.Store, source = server::source)
        list.open()
        list.on(GameListIntent.Wish(GameExtras(group = 4)))
        assertEquals(
            listOf("party"),
            list.state.value.games
                .map { it.id },
        )
        assertEquals(3, list.state.value.rows.items.size)
        assertEquals(1, list.state.value.filterCount)
        assertEquals(1, server.asked.size, "The server is not asked for something it can not do.")
        list.on(GameListIntent.ClearFilters)
        assertFalse(list.state.value.isFiltered)
        assertEquals(3, list.state.value.games.size)
    }

    @Test
    fun aloneThereIsNoGroup() = runTest(UnconfinedTestDispatcher()) {
        val list = GameList(backgroundScope, GameListOrigin.Store, source = StoreServer()::source)
        list.on(GameListIntent.Wish(GameExtras(group = 4, guests = true)))
        list.on(GameListIntent.Mode(GameQuery.Mode.Solo))
        assertEquals(GameExtras(guests = true), list.state.value.extras)
        assertTrue(list.state.value.isFiltered)
    }
}
