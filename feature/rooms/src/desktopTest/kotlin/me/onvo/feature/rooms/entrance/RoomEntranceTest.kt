package me.onvo.feature.rooms.entrance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import me.onvo.domain.play.PlayEntry
import me.onvo.domain.play.PlayStage
import me.onvo.domain.play.RoomEntryStatus
import me.onvo.domain.play.RoomOptions
import me.onvo.domain.rooms.OpenedRoom
import me.onvo.feature.rooms.entrance.RoomEntrance.Goal
import me.onvo.feature.rooms.entrance.RoomEntrance.Outcome
import me.onvo.feature.rooms.support.FakePlayCenter
import me.onvo.feature.rooms.support.FakeRooms
import me.onvo.feature.rooms.support.broken

@OptIn(ExperimentalCoroutinesApi::class)
class RoomEntranceTest {
    private val play = FakePlayCenter()
    private val opened = mutableListOf<OpenedRoom>()
    private val sheet = RoomEntrance.Watcher()
    private val goal = Goal("mosslight", "a")
    private val new = Goal("mosslight", null)

    private fun test(body: suspend TestScope.(RoomEntrance) -> Unit) = runTest(UnconfinedTestDispatcher()) {
        body(RoomEntrance(play, backgroundScope, opened::add))
    }

    private fun RoomEntrance.join(room: String = "a") = join(PlayEntry.Join(room), "mosslight")

    @Test
    fun `the sheet stays in front until there is a seat`() = test { entrance ->
        entrance.watch(sheet, goal)
        entrance.join()
        assertEquals(PlayStage.Minimized, play.stage.value)
        assertEquals(RoomEntryStatus.Entering(creating = false), entrance.state.value.statusFor(goal))
        val wait = RoomEntryStatus.AwaitingApproval(Instant.fromEpochSeconds(60))
        play.roomEntry.value = wait
        assertEquals(wait, entrance.state.value.statusFor(goal))
        assertNull(entrance.state.value.statusFor(Goal("mosslight", "b")), "another sheet has nothing to show")
        play.seat("a")
        assertEquals(Outcome.Arrived(goal, "a"), entrance.state.value.outcomeFor(goal))
        assertNull(entrance.state.value.goal)
        assertTrue(opened.isEmpty(), "a room of somebody else is not remembered")
    }

    @Test
    fun `a new room is remembered under its name`() = test { entrance ->
        entrance.watch(sheet, new)
        entrance.create(RoomOptions(name = "Crew"), "mosslight")
        play.seat("fresh", isHost = true)
        assertEquals(Outcome.Arrived(new, "fresh"), entrance.state.value.outcomeFor(new))
        assertEquals(listOf("fresh" to "mosslight"), opened.map { it.id to it.game })
    }

    @Test
    fun `the room that was left is not the new one`() = test { entrance ->
        play.playing("mosslight", room = "old")
        entrance.watch(sheet, new)
        assertTrue(entrance.leavesAnotherRoom(new))
        assertFalse(entrance.leavesAnotherRoom(Goal("mosslight", "old")))
        entrance.create(RoomOptions(name = "Crew"), "mosslight")
        runCurrent()
        assertNull(entrance.state.value.outcome, "the old seat is still there for a moment")
        play.seat("fresh")
        assertIs<Outcome.Arrived>(entrance.state.value.outcome)
    }

    @Test
    fun `a last game that is still named does not end the way`() = test { entrance ->
        play.playing("other", room = "x")
        entrance.watch(sheet, goal)
        play.pendingSwitch.value = null
        entrance.join()
        play.playing("other", room = null)
        runCurrent()
        assertEquals(goal, entrance.state.value.goal)
        play.seat("a")
        assertIs<Outcome.Arrived>(entrance.state.value.outcome)
    }

    @Test
    fun `a refusal reaches the sheet and the next try starts clean`() = test { entrance ->
        entrance.watch(sheet, goal)
        entrance.join()
        play.refuse("bad_code")
        assertEquals("bad_code", assertIs<Outcome.Refused>(entrance.state.value.outcomeFor(goal)).code)
        assertEquals(PlayStage.Minimized, play.stage.value, "the game waits for the next try")
        entrance.join()
        assertNull(entrance.state.value.outcome)
        play.seat("a")
        assertIs<Outcome.Arrived>(entrance.state.value.outcome)
    }

    @Test
    fun `an old release is closed so that the next try gets the live one`() = test { entrance ->
        entrance.watch(sheet, goal)
        entrance.join()
        play.refuse("conflict")
        assertEquals(PlayStage.None, play.stage.value)
        assertEquals("conflict", assertIs<Outcome.Refused>(entrance.state.value.outcome).code)
    }

    @Test
    fun `closing the sheet keeps the request and says later how it went`() = test { entrance ->
        entrance.watch(sheet, goal)
        entrance.join()
        entrance.unwatch(sheet)
        assertEquals(goal, entrance.state.value.goal)
        play.seat("a")
        assertNull(entrance.state.value.outcome)
        assertEquals(RoomEntrance.News.Arrived("a", isNew = false), entrance.news.first())
    }

    @Test
    fun `nobody hears twice about a room that is on screen`() = test { entrance ->
        entrance.watch(sheet, goal)
        entrance.join()
        entrance.unwatch(sheet)
        play.expand()
        play.seat("a")
        assertNull(withTimeoutOrNull(1.seconds) { entrance.news.first() })
    }

    @Test
    fun `a game that was started for nothing ends with the sheet`() = test { entrance ->
        entrance.watch(sheet, goal)
        entrance.join()
        play.refuse("declined")
        assertEquals(PlayStage.Minimized, play.stage.value)
        entrance.unwatch(sheet)
        assertEquals(PlayStage.None, play.stage.value)
    }

    @Test
    fun `a game that ran before stays`() = test { entrance ->
        play.playing("mosslight")
        entrance.watch(sheet, goal)
        entrance.join()
        entrance.cancel()
        entrance.unwatch(sheet)
        assertEquals(PlayStage.Minimized, play.stage.value)
    }

    @Test
    fun `cancelling in the sheet ends the request`() = test { entrance ->
        entrance.watch(sheet, goal)
        entrance.join()
        entrance.cancel()
        assertNull(entrance.state.value.goal)
        assertEquals(RoomEntryStatus.Idle, play.roomEntry.value)
        assertEquals(PlayStage.Minimized, play.stage.value, "the sheet may try again")
    }

    @Test
    fun `cancelling in the player ends the way after a moment`() = test { entrance ->
        entrance.watch(sheet, goal)
        entrance.join()
        play.roomEntry.value = RoomEntryStatus.Idle
        assertEquals(goal, entrance.state.value.goal, "the seat may be there before its room")
        advanceTimeBy(2.seconds)
        assertNull(entrance.state.value.goal)
        assertNull(entrance.state.value.outcome)
    }

    @Test
    fun `closing the game ends the way at once`() = test { entrance ->
        entrance.watch(sheet, goal)
        entrance.join()
        play.close()
        assertNull(entrance.state.value.goal)
        assertNull(entrance.state.value.outcome)
    }

    @Test
    fun `an outcome is told once and only to its own sheet`() = test { entrance ->
        entrance.watch(sheet, goal)
        entrance.join()
        play.refuse("full")
        val outcome = assertIs<Outcome.Refused>(entrance.state.value.outcome)
        assertNull(entrance.state.value.outcomeFor(new))
        entrance.consume(outcome)
        assertNull(entrance.state.value.outcome)
    }

    private val hosted = OpenedRoom("old", "mosslight", "Old room", Instant.fromEpochSeconds(0))

    @Test
    fun `the service ends a room without its host`() = test { entrance ->
        val rooms = FakeRooms().also { it.remember(hosted) }
        assertTrue(entrance.end(hosted, rooms))
        assertEquals(listOf("old"), rooms.ended)
        assertTrue(rooms.opened.value.isEmpty())
        assertTrue(play.requests.isEmpty())
    }

    @Test
    fun `otherwise this device takes the seat of the host for a moment`() = test { entrance ->
        val rooms = FakeRooms().also { it.endFailure = broken }
        val end = async { entrance.end(hosted, rooms) }
        assertEquals(PlayStage.Minimized, play.stage.value)
        play.seat("old", isHost = true)
        assertTrue(end.await())
        assertEquals(PlayStage.None, play.stage.value, "nobody asked for the game itself")
    }

    @Test
    fun `somebody else's seat ends nothing and is left again`() = test { entrance ->
        val rooms = FakeRooms().also { it.endFailure = broken }
        val end = async { entrance.end(hosted, rooms) }
        play.seat("old", isHost = false)
        assertFalse(end.await())
        assertNull(play.nowPlaying.value?.roomId)
    }

    @Test
    fun `a room somebody plays in is never given up for it`() = test { entrance ->
        play.playing("other", room = "x")
        val rooms = FakeRooms().also { it.endFailure = broken }
        assertFalse(entrance.end(hosted, rooms))
        assertTrue(play.requests.isEmpty())
        assertEquals("x", play.nowPlaying.value?.roomId)
    }
}
