package me.onvo.feature.player.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.TimeZone
import me.onvo.core.text.Strings
import me.onvo.feature.player.Clockwork
import me.onvo.feature.player.SilentHaptics
import me.onvo.feature.player.TestRoom
import me.onvo.feature.player.playTest
import me.onvo.play.contract.RoomJoinRequest
import me.onvo.play.contract.RoomPolicy
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.json.RawJSON

class RoomStatusTest {
    private val notices = mutableListOf<String>()

    private fun status(clock: Clockwork) = RoomStatus(clock.scope, clock.time, SilentHaptics).apply { notify = { notices += it.text } }

    private fun entered(
        clock: Clockwork,
        room: RoomSnapshot = TestRoom.snapshot(),
    ) = status(clock).apply { enter(room, created = true) }

    @Test
    fun onlyJoiningSomebodyElsesRoomIsAnnounced() = playTest { clock ->
        val status = entered(clock)
        assertEquals(emptyList(), notices)
        status.enter(TestRoom.snapshot(), created = false)
        assertEquals(listOf(Strings.text("player.toast.joined", "room" to "Treehouse")), notices)
    }

    @Test
    fun theGamesOwnWorldIsNoChange() = playTest { clock ->
        val next = TestRoom.snapshot().copy(state = RawJSON.trusted("""{"x":1}"""), version = 7)
        assertFalse(entered(clock).update(next))
        assertEquals(emptyList(), notices)
    }

    @Test
    fun connectionAndPlayers() = playTest { clock ->
        val status = entered(clock)
        assertTrue(status.update(TestRoom.snapshot(status = RoomSnapshot.Status.Reconnecting)))
        assertTrue(status.update(TestRoom.snapshot()))
        assertTrue(status.update(TestRoom.snapshot(members = TestRoom.people.dropLast(1))))
        assertTrue(status.update(TestRoom.snapshot()))
        val keys =
            listOf(
                "player.presence.reconnecting",
                "player.presence.connected",
                "player.toast.playerLeft",
                "player.toast.playerJoined",
            )
        assertEquals(keys.map { Strings.text(it) }, notices)
    }

    @Test
    fun aRequestIsAnnouncedOnceAndNotAboveTheList() = playTest { clock ->
        val status = entered(clock)
        val asked = mutableListOf<String>()
        status.onRequest = { asked += it.member }
        val room = TestRoom.snapshot().copy(requests = listOf(RoomJoinRequest(id = "a", member = "dora", expiresAt = 0.0)))
        status.update(room)
        status.update(room.copy(listing = room.listing.copy(occupied = 4)))
        assertEquals(listOf(Strings.text("player.room.newRequest")), notices)
        status.isRoomVisible = { true }
        status.update(room.copy(requests = room.requests + RoomJoinRequest(id = "b", member = "emil", expiresAt = 0.0)))
        assertEquals(1, notices.size)
        assertEquals(listOf("dora", "emil"), asked, "Outside the app every request counts")
    }

    @Test
    fun theHostGoesAndComesBack() = playTest { clock ->
        val status = entered(clock, TestRoom.snapshot(me = "ben"))
        status.update(TestRoom.snapshot(me = "ben").copy(hostReturnAt = clock.inSeconds(60)))
        assertEquals(
            false,
            status.state.value.hostReturn
                ?.isMine,
        )
        status.update(TestRoom.snapshot(me = "ben"))
        assertNull(status.state.value.hostReturn)
        assertEquals(listOf(Strings.text("player.host.back")), notices)
    }

    @Test
    fun myOwnRoomWaitsUntilItsDeadline() = playTest { clock ->
        val status = entered(clock)
        status.leave(reason = null)
        assertNull(status.state.value.ending)
        val listing = TestRoom.listing().copy(hostReturnAt = clock.inSeconds(60))
        status.holdOwnRoom(listing)
        assertNull(status.state.value.hostReturn, "The room of another login")
        status.holdOwnRoom(listing.copy(claimOwner = true))
        assertEquals(
            true,
            status.state.value.hostReturn
                ?.isMine,
        )
        clock.pass(61)
        assertNull(status.state.value.hostReturn)
    }

    @Test
    fun theWarningBeforeTheRoomExpires() = playTest { clock ->
        val policy = RoomPolicy(voiceIncluded = false, tier = "free", expiresAt = clock.inSeconds(1000), warningSeconds = 300.0)
        val status = entered(clock, TestRoom.snapshot(policy = policy))
        clock.pass(699)
        assertEquals(emptyList(), notices)
        clock.pass(2)
        assertEquals(1, notices.size)
        assertNotNull(status.room)
    }

    @Test
    fun aLostSeatOffersTheWayBackAndARemovalDoesNotStay() = playTest { clock ->
        val lost = entered(clock)
        lost.leave(reason = "reconnect_failed")
        clock.pass(3600)
        assertEquals(RoomEnding("room", "Treehouse", "reconnect_failed"), lost.state.value.ending)
        val kicked = entered(clock)
        kicked.leave(reason = "kicked")
        assertNotNull(kicked.state.value.ending)
        clock.pass(7)
        assertNull(kicked.state.value.ending)
    }

    @Test
    fun theClockHasTwoDigitsForMinutes() {
        assertEquals("0:05", RoomStatus.clock(5 * 60_000L, TimeZone.UTC))
    }
}
