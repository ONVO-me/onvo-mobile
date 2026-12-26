package me.onvo.feature.rooms.directory

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.onvo.domain.games.GameAddress
import me.onvo.domain.session.SessionState
import me.onvo.feature.rooms.directory.DirectoryContract.Effect
import me.onvo.feature.rooms.directory.DirectoryContract.Intent
import me.onvo.feature.rooms.directory.DirectoryContract.Phase
import me.onvo.feature.rooms.support.FakeGames
import me.onvo.feature.rooms.support.FakeNetwork
import me.onvo.feature.rooms.support.FakePlayCenter
import me.onvo.feature.rooms.support.FakeRooms
import me.onvo.feature.rooms.support.FakeSession
import me.onvo.feature.rooms.support.RoomSamples.plain
import me.onvo.feature.rooms.support.RoomSamples.room
import me.onvo.feature.rooms.support.ViewModelTest
import me.onvo.feature.rooms.support.choices
import me.onvo.feature.rooms.support.offline

class DirectoryViewModelTest : ViewModelTest() {
    private val a = plain("a")
    private val b = plain("b")
    private val games = FakeGames(a, b)
    private val rooms = FakeRooms()
    private val network = FakeNetwork()
    private val session = FakeSession()
    private val play = FakePlayCenter()
    private val choices = choices()

    private fun model(only: String? = null) = DirectoryViewModel(only, rooms, games, choices, session, network, play).kept()

    private fun DirectoryViewModel.names() = state.value.rooms.map { it.room.name }

    private fun TestScope.loaded(only: String? = null) = model(only).also { runCurrent() }

    @Test
    fun `free seats come first and busier rooms before quiet ones`() = runTest(dispatcher) {
        rooms.open =
            mapOf(
                "a" to listOf(room("1", "full", 4, 4), room("2", "quiet", 1), room("3", "busy", 6)),
                "b" to listOf(room("4", "locked", 1, locked = true), room("5", "code", 7, code = true)),
            )
        val model = loaded()
        assertEquals(listOf("busy", "quiet", "code", "full", "locked"), model.names())
        assertEquals(Phase.Loaded, model.state.value.phase)
    }

    @Test
    fun `reads further pages until a screen is full and skips games without rooms`() = runTest(dispatcher) {
        games.pages = listOf(listOf(a, plain("empty", openRooms = 0)), listOf(b), listOf(plain("c")))
        rooms.open = mapOf("a" to listOf(room("1")), "b" to List(8) { room("b$it") }, "c" to listOf(room("9")))
        val model = loaded()
        assertEquals(listOf(listOf("a"), listOf("b")), rooms.asked)
        assertEquals(9, model.state.value.rooms.size)
        assertTrue(model.state.value.hasMore)

        model.onIntent(Intent.LoadMore)
        runCurrent()
        assertEquals(10, model.state.value.rooms.size)
        assertFalse(model.state.value.hasMore)
        assertFalse(model.state.value.isLoadingMore)
    }

    @Test
    fun `seats change in place while new rooms wait for a tap`() = runTest(dispatcher) {
        rooms.open = mapOf("a" to listOf(room("1", occupied = 3), room("2", occupied = 2)))
        val model = loaded()
        val effects = effectsOf(model)
        model.onIntent(Intent.Visible(setOf("a"), isAtTop = false))
        rooms.open = mapOf("a" to listOf(room("2", occupied = 7), room("1", occupied = 3), room("3", occupied = 5)))
        model.onIntent(Intent.Poll)
        runCurrent()
        assertEquals(
            listOf(3, 7),
            model.state.value.rooms
                .map { it.room.occupied },
        )
        assertEquals(1, model.state.value.arrivals)

        model.onIntent(Intent.ShowArrivals)
        runCurrent()
        assertEquals("Room 3", model.names().first())
        assertEquals(0, model.state.value.arrivals)
        assertEquals(listOf<Effect>(Effect.ScrollToTop), effects)
    }

    @Test
    fun `at the top new rooms come in by themselves and closed ones leave`() = runTest(dispatcher) {
        rooms.open = mapOf("a" to listOf(room("1")))
        val model = loaded()
        rooms.open = mapOf("a" to listOf(room("2")))
        model.onIntent(Intent.Poll)
        runCurrent()
        assertEquals(listOf("Room 2"), model.names())
        assertEquals(0, model.state.value.arrivals)
    }

    @Test
    fun `one lost refresh is nobody's business and two are`() = runTest(dispatcher) {
        rooms.open = mapOf("a" to listOf(room("1")))
        val model = loaded()
        rooms.failure = offline
        model.onIntent(Intent.Poll)
        runCurrent()
        assertFalse(model.state.value.isStale)
        model.onIntent(Intent.Poll)
        runCurrent()
        assertTrue(model.state.value.isStale)
        assertEquals(1, model.state.value.rooms.size)

        rooms.failure = null
        model.onIntent(Intent.Poll)
        runCurrent()
        assertFalse(model.state.value.isStale)
    }

    @Test
    fun `a server that wants a pause is no failure`() = runTest(dispatcher) {
        rooms.open = mapOf("a" to listOf(room("1")))
        val model = loaded()
        rooms.isResting = true
        repeat(3) {
            model.onIntent(Intent.Poll)
            runCurrent()
        }
        assertFalse(model.state.value.isStale)
        assertEquals(1, model.state.value.rooms.size)
    }

    @Test
    fun `a first failure shows the error and the way back online tries again`() = runTest(dispatcher) {
        games.failure = offline
        network.isOnline.value = false
        rooms.open = mapOf("a" to listOf(room("1")))
        val model = loaded()
        assertIs<Phase.Failed>(model.state.value.phase)
        games.failure = null
        network.isOnline.value = true
        runCurrent()
        assertEquals(listOf("Room 1"), model.names())
    }

    @Test
    fun `offline nobody asks`() = runTest(dispatcher) {
        rooms.open = mapOf("a" to listOf(room("1")))
        val model = loaded()
        val before = rooms.asked.size
        network.isOnline.value = false
        runCurrent()
        model.onIntent(Intent.Poll)
        runCurrent()
        assertEquals(before, rooms.asked.size)
    }

    @Test
    fun `a filter that leaves few rooms looks through more games after a pause`() = runTest(dispatcher) {
        games.pages = listOf(listOf(a), listOf(b))
        rooms.open = mapOf("a" to List(8) { room("a$it", "Lobby $it") }, "b" to listOf(room("b1", "Moon base")))
        val model = loaded()
        model.onIntent(Intent.Search("moon"))
        runCurrent()
        assertTrue(
            model.state.value.rooms
                .isEmpty(),
        )
        assertTrue(model.state.value.looksFurther)
        advanceTimeBy(349.milliseconds)
        assertEquals(1, rooms.asked.size)
        advanceTimeBy(10.milliseconds)
        runCurrent()
        assertEquals(listOf("Moon base"), model.names())
        assertFalse(model.state.value.looksFurther)

        model.onIntent(Intent.ClearFilter)
        assertEquals(9, model.state.value.rooms.size)
    }

    @Test
    fun `a search also finds the name of the game`() = runTest(dispatcher) {
        rooms.open = mapOf("a" to listOf(room("1", "x")), "b" to listOf(room("2", "y")))
        val model = loaded()
        model.onIntent(Intent.Search("game B"))
        assertEquals(listOf("y"), model.names())
    }

    @Test
    fun `an invitation in the search field opens its room`() = runTest(dispatcher) {
        rooms.open = mapOf("a" to listOf(room("1")))
        val model = loaded()
        val effects = effectsOf(model)
        val id = "0123456789abcdef0123"
        model.onIntent(Intent.Search(" ${GameAddress.Room("a", id).url()} "))
        runCurrent()
        assertEquals(listOf<Effect>(Effect.OpenRoom("a", id)), effects)
        assertEquals("", model.state.value.filter.text)
    }

    @Test
    fun `chosen games replace the list and letting go brings it back`() = runTest(dispatcher) {
        rooms.open = mapOf("a" to listOf(room("1")), "b" to listOf(room("2")))
        val model = loaded()
        model.onIntent(Intent.ChooseGames(true))
        model.onIntent(Intent.SetGames(listOf(b)))
        assertFalse(model.state.value.isChoosingGames)
        assertEquals(Phase.Loading, model.state.value.phase)
        runCurrent()
        assertEquals(listOf("Room 2"), model.names())
        assertEquals(b, model.state.value.onlyGame)
        model.onIntent(Intent.SetGames(emptyList()))
        runCurrent()
        assertEquals(2, model.state.value.rooms.size)
    }

    @Test
    fun `a link brings its games, but only the ones with rooms`() = runTest(dispatcher) {
        games.hidden["c"] = plain("c")
        games.hidden["solo"] = plain("solo", capacity = 1, online = false)
        rooms.open = mapOf("c" to listOf(room("7")))
        val model = loaded()
        model.onIntent(Intent.SetGameIds(listOf("c", "solo")))
        runCurrent()
        assertEquals(
            listOf("c"),
            model.state.value.games
                .map { it.id },
        )
        assertEquals(listOf("Room 7"), model.names())
    }

    @Test
    fun `the page of one game keeps to it`() = runTest(dispatcher) {
        rooms.open = mapOf("a" to listOf(room("1")), "b" to listOf(room("2")))
        val model = loaded(only = "b")
        assertEquals(listOf("Room 2"), model.names())
        assertTrue(model.state.value.isOneGame)
        model.onIntent(Intent.SetGames(listOf(a)))
        runCurrent()
        assertEquals(listOf("Room 2"), model.names())
    }

    @Test
    fun `an answer for the old list is dropped`() = runTest(dispatcher) {
        rooms.open = mapOf("a" to listOf(room("1")), "b" to listOf(room("2")))
        val gate = CompletableDeferred<Unit>()
        rooms.gate = gate
        val model = loaded()
        model.onIntent(Intent.SetGames(listOf(b)))
        rooms.gate = null
        runCurrent()
        gate.complete(Unit)
        runCurrent()
        assertEquals(listOf("Room 2"), model.names())
    }

    @Test
    fun `the guest filter shows only when it would do something`() = runTest(dispatcher) {
        rooms.open = mapOf("a" to listOf(room("1")))
        val model = loaded()
        assertFalse(model.state.value.offersGuestFilter)
        rooms.open = mapOf("a" to listOf(room("1"), room("2", guests = false)))
        model.onIntent(Intent.Refresh)
        runCurrent()
        assertTrue(model.state.value.offersGuestFilter)
        model.onIntent(Intent.ToggleGuests)
        assertEquals(listOf("Room 1"), model.names())
    }

    @Test
    fun `an empty list offers games to host`() = runTest(dispatcher) {
        val model = loaded()
        assertEquals(
            listOf("a", "b"),
            model.state.value.hosts
                .map { it.id },
        )
        assertFalse(model.state.value.showsHostButton)
    }

    @Test
    fun `another login reads the rooms again`() = runTest(dispatcher) {
        val model = loaded()
        val before = rooms.asked.size
        session.state.value = SessionState.Guest
        runCurrent()
        assertEquals(before + 1, rooms.asked.size)
        assertFalse(model.state.value.isMember)
    }

    @Test
    fun `the layout is remembered`() = runTest(dispatcher) {
        loaded().onIntent(Intent.ToggleLayout)
        assertTrue(loaded().state.value.showsRows)
    }
}
