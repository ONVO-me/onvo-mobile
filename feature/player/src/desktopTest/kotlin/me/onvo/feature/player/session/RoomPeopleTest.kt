package me.onvo.feature.player.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import me.onvo.core.text.Strings
import me.onvo.feature.player.Clockwork
import me.onvo.feature.player.TestRoom
import me.onvo.feature.player.playTest
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.RoomMember
import me.onvo.play.contract.RoomPerson
import me.onvo.play.contract.RoomSeatProfile
import me.onvo.play.contract.RoomSnapshot

class RoomPeopleTest {
    private val asked = mutableListOf<String>()
    private var fails = false
    private val answer =
        listOf(
            RoomSeatProfile("ana", RoomPerson(id = "1", username = "ana", displayName = "Ana")),
            RoomSeatProfile("ben", RoomPerson(id = "2", username = "ben")),
            RoomSeatProfile("cleo", RoomPerson(id = "3", username = "cleo")),
        )

    private fun people(clock: Clockwork) = RoomPeople(clock.scope) { room ->
        asked += room
        if (fails) throw PlayError("offline")
        answer
    }

    @Test
    fun oneLookupPerChangeOfMembership() = playTest { clock ->
        val people = people(clock)
        people.follow(TestRoom.snapshot())
        assertEquals(3, people.bySeat.value.size)
        people.follow(TestRoom.snapshot(status = RoomSnapshot.Status.Reconnecting))
        assertEquals(listOf("room"), asked)
        people.follow(TestRoom.snapshot(members = TestRoom.people.take(2)))
        assertEquals(setOf("ana", "ben"), people.bySeat.value.keys)
        assertEquals(2, asked.size)
    }

    @Test
    fun aFailedLookupIsRepeatedWithTheNextChange() = playTest { clock ->
        val people = people(clock)
        fails = true
        people.follow(TestRoom.snapshot())
        fails = false
        people.follow(TestRoom.snapshot())
        assertEquals(3, people.bySeat.value.size)
    }

    @Test
    fun namesAsInTheBrowser() = playTest { clock ->
        val members =
            listOf(
                RoomMember("ana"),
                RoomMember("ben"),
                RoomMember("seat-4f2a", guest = true),
                RoomMember("cleo", anonymous = true),
                RoomMember("dora", guest = true, guestName = "Dora"),
                RoomMember("emil", guestName = "Somebody else"),
            )
        val room = TestRoom.snapshot(members = members)
        val people = people(clock)
        assertEquals(Strings.text("player.member.player", "code" to "ANA"), people.name("ana", room))
        people.follow(room)
        assertEquals("Ana", people.name("ana", room))
        assertEquals("@ben", people.name("ben", room))
        assertEquals(Strings.text("player.member.guest", "code" to "4F2A"), people.name("seat-4f2a", room))
        assertNull(people.bySeat.value["cleo"], "Whatever the service says")
        assertEquals(Strings.text("player.member.anonymous", "code" to "CLEO"), people.name("cleo", room))
        assertEquals("Dora", people.name("dora", room))
        assertEquals(Strings.text("player.member.player", "code" to "EMIL"), people.name("emil", room), "Only without a profile")
    }

    @Test
    fun aRoomOfGuestsNeedsNoLookup() = playTest { clock ->
        people(clock).follow(TestRoom.snapshot(members = listOf(RoomMember("x", guest = true))))
        assertEquals(emptyList(), asked)
    }
}
