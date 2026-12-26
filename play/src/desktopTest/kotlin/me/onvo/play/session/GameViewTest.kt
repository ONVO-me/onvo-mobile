package me.onvo.play.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import me.onvo.play.contract.RoomGroup
import me.onvo.play.contract.RoomJoinRequest
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.json.JSONSlices
import me.onvo.play.json.JSONValue
import me.onvo.play.json.RawJSON
import me.onvo.play.room.roomSnapshot

class GameViewTest {
    /** What the browser player's session tells a game, recorded from the web SDK. */
    @Test
    fun `views match the browser player`() {
        val text = assertNotNull(javaClass.getResourceAsStream("/vectors/views.json")).use { it.readBytes().decodeToString() }
        val samples = assertNotNull(JSONValue.parse(text).array)
        assertTrue(samples.any { "\"soloProfile\":true" in it["view"]?.string.orEmpty() })
        assertTrue(samples.any { "\"names\":{\"id-1\":" in it["view"]?.string.orEmpty() })
        // What the player keeps from the last room.
        var isOpen = false
        var nickname: String? = null
        for ((index, sample) in samples.withIndex()) {
            val name = "$index ${sample["name"]?.string}"
            val hasAccount = sample["account"]?.bool == true
            val expected = assertNotNull(sample["view"]?.string)
            val session = assertNotNull(JSONSlices(expected).string("session"))

            fun solo(
                isEntering: Boolean = false,
                leaveReason: String? = null,
            ) = GameView.json(GameView.Solo(session, "id-1", isEntering, isOpen, nickname, leaveReason, null, 0))
            val view =
                when (sample["name"]?.string) {
                    "solo" -> {
                        isOpen = hasAccount
                        nickname = null
                        solo()
                    }
                    "entering" -> solo(isEntering = true)
                    "left" -> solo(leaveReason = "kicked")
                    else -> {
                        val wire = RawJSON.trusted(assertNotNull(sample["room"]?.string))
                        val room = assertNotNull(roomSnapshot(wire, sample["selfId"]?.string.orEmpty()))
                        val me = assertNotNull(room.me)
                        isOpen = hasAccount && !me.guest && me.anonymous != true
                        nickname = me.nickname
                        GameView.json(room, session)
                    }
                }
            assertEquals(expected, view.text, name)
        }
    }

    @Test
    fun `only changes that matter reach the game`() {
        val old = roomFixture()

        fun isNews(edit: RoomSnapshot.() -> RoomSnapshot) = GameView.isNews(old.edit(), old)
        assertFalse(isNews { copy() })
        assertFalse(isNews { copy(requests = listOf(RoomJoinRequest(id = "r", member = "m", expiresAt = 1.0))) })
        assertFalse(isNews { withOther { it.copy(muted = true) } })
        assertFalse(isNews { withOther { it.copy(ready = true) } })
        assertFalse(isNews { copy(listing = listing.copy(locked = true)) })
        assertFalse(isNews { copy(chat = false) })
        assertFalse(isNews { copy(voiceRevision = 5) })
        assertFalse(isNews { copy(audience = audience.copy(canChat = false)) })

        assertTrue(isNews { copy(version = 1) })
        assertTrue(isNews { copy(status = RoomSnapshot.Status.Reconnecting) })
        assertTrue(isNews { copy(hostID = "other") })
        assertTrue(isNews { copy(hostReturnAt = 5.0) })
        assertTrue(isNews { copy(members = members.dropLast(1)) })
        assertTrue(isNews { withOther { it.copy(connected = false) } })
        assertTrue(isNews { withOther { it.copy(spectator = true) } })
        assertTrue(isNews { withOther { it.copy(country = "EG") } })
        assertTrue(isNews { copy(members = members.reversed()) })
        assertTrue(isNews { copy(listing = listing.copy(allowedCountries = listOf("EG"))) })
        assertTrue(isNews { withScope("s") })
        assertTrue(isNews { copy(audience = audience.copy(group = RoomGroup("g", "G"))) })
        assertTrue(isNews { copy(audience = audience.copy(rulesOnly = true)) })
        assertTrue(isNews { copy(channels = channels.copy(range = 9.0)) })
    }
}
