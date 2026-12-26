package me.onvo.feature.rooms.preview

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.onvo.domain.account.AccountDetails
import me.onvo.domain.play.PlayEntry
import me.onvo.domain.play.PlayStage
import me.onvo.domain.play.RoomJoinOptions
import me.onvo.domain.rooms.RoomAction
import me.onvo.domain.rooms.RoomDetails
import me.onvo.domain.rooms.RoomProblem
import me.onvo.feature.rooms.entrance.RoomEntrance
import me.onvo.feature.rooms.preview.PreviewContract.Effect
import me.onvo.feature.rooms.preview.PreviewContract.Intent
import me.onvo.feature.rooms.support.FakeAccount
import me.onvo.feature.rooms.support.FakeGames
import me.onvo.feature.rooms.support.FakeNetwork
import me.onvo.feature.rooms.support.FakePlayCenter
import me.onvo.feature.rooms.support.FakeRooms
import me.onvo.feature.rooms.support.FakeSession
import me.onvo.feature.rooms.support.RoomSamples.plain
import me.onvo.feature.rooms.support.RoomSamples.room
import me.onvo.feature.rooms.support.ViewModelTest
import me.onvo.feature.rooms.support.missing

class PreviewViewModelTest : ViewModelTest() {
    private val games = FakeGames(plain("a"))
    private val rooms = FakeRooms()
    private val network = FakeNetwork()
    private val play = FakePlayCenter()
    private val account = FakeAccount(AccountDetails(id = "me", username = "nora"))
    private val id = room("1").id

    private object StillClock : Clock {
        override fun now() = Instant.fromEpochSeconds(1_000)
    }

    private fun TestScope.open(
        isMember: Boolean = true,
        game: String = "a",
    ): PreviewViewModel {
        val entrance = RoomEntrance(play, backgroundScope, rooms::remember)
        val model =
            PreviewViewModel(game, id, games, rooms, account, entrance, play, FakeSession(isMember), network, StillClock).kept()
        runCurrent()
        return model
    }

    private fun entry() = (play.requests.last().entry as PlayEntry.Join).options

    @Test
    fun `the facts of the list show at once and the room completes them`() = runTest(dispatcher) {
        rooms.open = mapOf("a" to listOf(room("1", occupied = 2)))
        rooms.details[id] = RoomDetails(room("1", occupied = 5))
        val model = open()
        assertEquals(
            5,
            model.state.value.room
                ?.occupied,
        )
        assertEquals(RoomAction.Join(asGuest = false), model.state.value.action)
        assertEquals(listOf("a"), play.prefetched.distinct())
    }

    @Test
    fun `joining goes in and closes the sheet`() = runTest(dispatcher) {
        rooms.open = mapOf("a" to listOf(room("1")))
        val model = open()
        val effects = effectsOf(model)
        model.onIntent(Intent.Anonymous(true))
        model.onIntent(Intent.WatchOnly(true))
        model.onIntent(Intent.Press)
        runCurrent()
        assertEquals(RoomJoinOptions(spectator = true, anonymous = true), entry())
        assertTrue(model.state.value.entry != null)
        assertFalse(model.state.value.canPress)
        play.seat(id)
        runCurrent()
        assertEquals(listOf<Effect>(Effect.Close), effects)
        assertEquals(PlayStage.FullScreen, play.stage.value)
    }

    @Test
    fun `a room with a code waits for one that can be right`() = runTest(dispatcher) {
        rooms.open = mapOf("a" to listOf(room("1", code = true)))
        val model = open()
        assertTrue(model.state.value.needsCode)
        assertFalse(model.state.value.canPress)
        model.onIntent(Intent.Code("ab"))
        assertFalse(model.state.value.canPress)
        model.onIntent(Intent.Code("abcd "))
        assertTrue(model.state.value.canPress)
        model.onIntent(Intent.Press)
        runCurrent()
        assertEquals("abcd", entry().code)
    }

    @Test
    fun `a wrong code stays in the field until it is changed`() = runTest(dispatcher) {
        rooms.open = mapOf("a" to listOf(room("1", code = true)))
        val model = open()
        val effects = effectsOf(model)
        model.onIntent(Intent.Code("wrong"))
        model.onIntent(Intent.Press)
        runCurrent()
        play.refuse("bad_code")
        runCurrent()
        assertTrue(model.state.value.hasWrongCode)
        assertEquals("wrong", model.state.value.code)
        assertEquals("player.error.bad_code", model.state.value.refusal)
        assertEquals(listOf<Effect>(Effect.FocusCode), effects)
        model.onIntent(Intent.Code("wrong1"))
        assertFalse(model.state.value.hasWrongCode)
        assertNull(model.state.value.refusal)
    }

    @Test
    fun `too many tries wait half a minute`() = runTest(dispatcher) {
        rooms.open = mapOf("a" to listOf(room("1")))
        val model = open()
        model.onIntent(Intent.Press)
        runCurrent()
        play.refuse("try_later")
        runCurrent()
        assertTrue(model.state.value.blockedUntil != null)
        assertNull(model.state.value.refusal)
        assertFalse(model.state.value.canPress)
        advanceTimeBy(31.seconds)
        runCurrent()
        assertTrue(model.state.value.canPress)
    }

    @Test
    fun `a country rule helps only somebody without a country`() = runTest(dispatcher) {
        rooms.open = mapOf("a" to listOf(room("1", allowed = listOf("JO"))))
        val model = open()
        model.onIntent(Intent.Press)
        runCurrent()
        play.refuse("country_restricted")
        runCurrent()
        assertTrue(model.state.value.missesCountry)
    }

    @Test
    fun `a full room says so until a seat is free`() = runTest(dispatcher) {
        rooms.open = mapOf("a" to listOf(room("1", occupied = 7)))
        val model = open()
        model.onIntent(Intent.Press)
        runCurrent()
        rooms.open = mapOf("a" to listOf(room("1", occupied = 8)))
        play.refuse("full")
        runCurrent()
        assertEquals(RoomAction.Full, model.state.value.action)
        assertEquals("player.error.full", model.state.value.refusal)
        rooms.open = mapOf("a" to listOf(room("1", occupied = 6)))
        model.onIntent(Intent.Poll)
        runCurrent()
        assertNull(model.state.value.refusal)
        assertTrue(model.state.value.canPress)
    }

    @Test
    fun `leaving another room needs a yes`() = runTest(dispatcher) {
        rooms.open = mapOf("a" to listOf(room("1")))
        play.playing("b", room = "other")
        val model = open()
        model.onIntent(Intent.Press)
        runCurrent()
        assertTrue(model.state.value.asksToLeave)
        assertTrue(play.requests.isEmpty())
        model.onIntent(Intent.Leave(false))
        assertFalse(model.state.value.asksToLeave)
        model.onIntent(Intent.Press)
        model.onIntent(Intent.Leave(true))
        runCurrent()
        assertEquals("a", play.requests.single().gameId)
    }

    @Test
    fun `the own room leads straight back`() = runTest(dispatcher) {
        rooms.open = mapOf("a" to listOf(room("1", code = true)))
        play.playing("a", room = id)
        val model = open()
        val effects = effectsOf(model)
        assertEquals(RoomAction.Back, model.state.value.action)
        assertFalse(model.state.value.needsCode)
        model.onIntent(Intent.Press)
        runCurrent()
        assertEquals(listOf<Effect>(Effect.Close), effects)
        assertEquals(PlayStage.FullScreen, play.stage.value)
        assertTrue(play.requests.isEmpty())
    }

    @Test
    fun `the host needs neither code nor identity`() = runTest(dispatcher) {
        rooms.details[id] = RoomDetails(room("1", code = true), claimsSeat = true)
        val model = open()
        assertEquals(RoomAction.StartHosting, model.state.value.action)
        assertFalse(model.state.value.choosesIdentity)
        model.onIntent(Intent.Anonymous(true))
        model.onIntent(Intent.Press)
        runCurrent()
        assertEquals(RoomJoinOptions(), entry())
    }

    @Test
    fun `a room that ended offers others with a seat`() = runTest(dispatcher) {
        rooms.open = mapOf("a" to listOf(room("2", occupied = 3), room("3", occupied = 8), room("4", occupied = 6)))
        val model = open()
        assertTrue(model.state.value.isGone)
        assertEquals(RoomAction.Gone, model.state.value.action)
        assertEquals(
            listOf("Room 4", "Room 2"),
            model.state.value.others
                .map { it.room.name },
        )
    }

    @Test
    fun `a lost connection keeps the room on screen`() = runTest(dispatcher) {
        rooms.open = mapOf("a" to listOf(room("1")))
        val model = open()
        rooms.problem = RoomProblem.Offline
        model.onIntent(Intent.Poll)
        runCurrent()
        assertEquals(RoomProblem.Offline, model.state.value.problem)
        assertFalse(model.state.value.isGone)
        assertEquals(
            "Room 1",
            model.state.value.room
                ?.name,
        )
        rooms.problem = null
        model.onIntent(Intent.Refresh)
        runCurrent()
        assertNull(model.state.value.problem)
    }

    @Test
    fun `a game that is gone takes its room along`() = runTest(dispatcher) {
        games.failure = missing
        assertTrue(open(game = "x").state.value.isGone)
    }

    @Test
    fun `a guest learns nothing about a private room of a game for members`() = runTest(dispatcher) {
        val members = plain("m", guests = false)
        games.known.value += "m" to members
        val model = open(isMember = false, game = "m")
        val effects = effectsOf(model)
        assertTrue(model.state.value.needsAccount)
        assertEquals(RoomAction.SignIn, model.state.value.action)
        assertEquals(0, rooms.checks)
        model.onIntent(Intent.Press)
        runCurrent()
        assertEquals(listOf<Effect>(Effect.SignIn), effects)
    }

    @Test
    fun `a guest joins without a profile to hide`() = runTest(dispatcher) {
        rooms.open = mapOf("a" to listOf(room("1")))
        val model = open(isMember = false)
        assertEquals(RoomAction.Join(asGuest = true), model.state.value.action)
        model.onIntent(Intent.Press)
        runCurrent()
        assertEquals(RoomJoinOptions(), entry())
    }

    @Test
    fun `a guest can choose a name for the room`() = runTest(dispatcher) {
        rooms.open = mapOf("a" to listOf(room("1")))
        val model = open(isMember = false)
        assertTrue(model.state.value.asksForNickname)
        model.onIntent(Intent.Nickname("me@home"))
        model.onIntent(Intent.Press)
        runCurrent()
        assertTrue(model.state.value.hasBadNickname)
        assertTrue(play.requests.isEmpty())
        model.onIntent(Intent.Nickname("Mira"))
        model.onIntent(Intent.Press)
        runCurrent()
        assertEquals(RoomJoinOptions(guestName = "Mira"), entry())
    }

    @Test
    fun `a hidden host keeps the reserved name or changes it`() = runTest(dispatcher) {
        rooms.details[id] = RoomDetails(room("1"), claimsSeat = true, claimsAnonymously = true, guestName = "Mira")
        val model = open()
        assertEquals(RoomAction.StartHosting, model.state.value.action)
        assertTrue(model.state.value.asksForNickname)
        assertEquals("Mira", model.state.value.nickname)
        model.onIntent(Intent.Nickname(""))
        model.onIntent(Intent.Poll)
        runCurrent()
        assertEquals("", model.state.value.nickname, "an emptied field stays empty")
        model.onIntent(Intent.Nickname("Mira B"))
        model.onIntent(Intent.Press)
        runCurrent()
        assertEquals(RoomJoinOptions(guestName = "Mira B"), entry())
    }

    @Test
    fun `a host with a profile is not asked for a name`() = runTest(dispatcher) {
        rooms.details[id] = RoomDetails(room("1"), claimsSeat = true)
        val model = open()
        assertFalse(model.state.value.asksForNickname)
        model.onIntent(Intent.Press)
        runCurrent()
        assertEquals(RoomJoinOptions(), entry())
    }

    @Test
    fun `a member with a profile sends no nickname`() = runTest(dispatcher) {
        rooms.open = mapOf("a" to listOf(room("1")))
        val model = open()
        model.onIntent(Intent.Anonymous(true))
        assertTrue(model.state.value.asksForNickname)
        model.onIntent(Intent.Nickname("Mira"))
        model.onIntent(Intent.Anonymous(false))
        model.onIntent(Intent.Press)
        runCurrent()
        assertEquals(RoomJoinOptions(), entry())
    }

    @Test
    fun `offline nobody can join but the own room opens`() = runTest(dispatcher) {
        rooms.open = mapOf("a" to listOf(room("1")))
        val model = open()
        network.isOnline.value = false
        runCurrent()
        assertFalse(model.state.value.canPress)
        play.playing("a", room = id)
        runCurrent()
        assertTrue(model.state.value.canPress)
    }

    @Test
    fun `cancelling brings the choices back`() = runTest(dispatcher) {
        rooms.open = mapOf("a" to listOf(room("1", approval = true)))
        val model = open()
        assertEquals(RoomAction.Request, model.state.value.action)
        model.onIntent(Intent.Press)
        runCurrent()
        model.onIntent(Intent.CancelEntry)
        runCurrent()
        assertNull(model.state.value.entry)
        assertTrue(model.state.value.canPress)
    }
}
