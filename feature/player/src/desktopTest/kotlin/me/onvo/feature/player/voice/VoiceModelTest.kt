package me.onvo.feature.player.voice

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import me.onvo.feature.player.Clockwork
import me.onvo.feature.player.TestRoom
import me.onvo.feature.player.playTest
import me.onvo.feature.player.session.MemoryPreferences
import me.onvo.play.contract.PlayError
import me.onvo.play.voice.VoiceIssue
import me.onvo.play.voice.VoiceMachine

class VoiceModelTest {
    private val preferences = MemoryPreferences()

    /** The room has no voice, so nothing touches the audio of the device. */
    private fun voice(
        clock: Clockwork,
        room: String,
        owner: String? = null,
    ) = VoiceModel(UnavailableVoiceTransport(), clock.scope, VoiceVolumes(preferences)) { throw PlayError("offline") }.apply {
        this.owner = owner
        update(TestRoom.snapshot(listing = TestRoom.listing().copy(id = room)))
    }

    private fun VoiceModel.volume(seat: String) = state.value.volume(seat)

    @Test
    fun aVolumeFollowsTheAccountIntoTheNextRoom() = playTest { clock ->
        val first = voice(clock, "one")
        first.recognize(mapOf("seat-1" to "ben"))
        first.setVolume(1.5, "seat-1")
        assertEquals(1.5, first.volume("seat-1"))
        val second = voice(clock, "two")
        assertEquals(1.0, second.volume("seat-9"))
        second.recognize(mapOf("seat-9" to "ben", "seat-8" to "cleo"))
        assertEquals(1.5, second.volume("seat-9"))
        assertEquals(1.0, second.volume("seat-8"))
        second.setVolume(1.0, "seat-9")
        val third = voice(clock, "three")
        third.recognize(mapOf("seat-3" to "ben"))
        assertEquals(1.0, third.volume("seat-3"), "Reset is forgotten everywhere")
    }

    @Test
    fun aBlockedAccountIsSilentUntilItIsUnblocked() = playTest { clock ->
        val voice = voice(clock, "one")
        voice.setBlocked(setOf("seat-1"))
        voice.setBlocked(setOf("seat-1"))
        assertEquals(
            setOf("seat-1"),
            voice.state.value.silenced
                .toSet(),
        )
        voice.setBlocked(emptySet())
        assertEquals(
            emptySet(),
            voice.state.value.silenced
                .toSet(),
        )
    }

    @Test
    fun aGuestKeepsAVolumeForThisRoomOnly() = playTest { clock ->
        val voice = voice(clock, "one")
        voice.setVolume(0.4, "guest")
        assertEquals(0.4, voice.volume("guest"))
        voice.update(TestRoom.snapshot(listing = TestRoom.listing().copy(id = "two")))
        assertEquals(1.0, voice.volume("guest"))
    }

    @Test
    fun aChoiceBeforeTheNameArrivesIsKept() = playTest { clock ->
        VoiceVolumes(preferences)["ben"] = 0.2
        val voice = voice(clock, "one")
        voice.setVolume(1.8, "seat-1")
        voice.recognize(mapOf("seat-1" to "ben"))
        assertEquals(1.8, voice.volume("seat-1"))
        assertEquals(1.8, VoiceVolumes(preferences)["ben"])
    }

    @Test
    fun peopleWhoShareAPhoneDoNotShareVolumes() = playTest { clock ->
        val mine = voice(clock, "one", owner = "ana")
        mine.recognize(mapOf("seat-1" to "ben"))
        mine.setVolume(0.2, "seat-1")
        val other = voice(clock, "one", owner = "cleo")
        other.recognize(mapOf("seat-1" to "ben"))
        assertEquals(1.0, other.volume("seat-1"))
    }

    @Test
    fun anotherPersonInTheSeatDoesNotInheritTheVolume() = playTest { clock ->
        val voice = voice(clock, "one")
        voice.recognize(mapOf("seat-1" to "ben"))
        voice.setVolume(0.2, "seat-1")
        voice.recognize(mapOf("seat-1" to "cleo"))
        assertEquals(1.0, voice.volume("seat-1"))
        assertNull(VoiceVolumes(preferences)["cleo"])
        assertEquals(0.2, VoiceVolumes(preferences)["ben"])
    }

    @Test
    fun whatIsStillTrueWhenThePlayerComesBack() {
        assertEquals(VoiceIssue.Signal, VoiceIssue.Offline.afterReturn(VoiceMachine.Link.Failed(VoiceIssue.Signal)))
        assertEquals(VoiceIssue.MicrophoneInterrupted, VoiceIssue.Offline.afterReturn(VoiceMachine.Link.Connected))
        assertEquals(VoiceIssue.SendFailed, VoiceIssue.SendFailed.afterReturn(VoiceMachine.Link.Connected))
    }

    @Test
    fun onlyWhatThePlayerMustKnowIsNews() {
        val calm = VoiceState(link = VoiceMachine.Link.Connected)
        val ended = calm.copy(link = VoiceMachine.Link.Failed(VoiceIssue.Ended))
        assertNull(VoiceNews.between(calm, calm))
        val denied = calm.copy(micIssue = VoiceIssue.MicrophoneDenied)
        assertEquals(VoiceNews.Failed(VoiceIssue.MicrophoneDenied), VoiceNews.between(calm, denied))
        assertNull(VoiceNews.between(denied, denied))
        assertEquals(VoiceNews.Failed(VoiceIssue.Ended), VoiceNews.between(calm.copy(mic = VoiceMachine.Mic.Live), ended))
        assertNull(VoiceNews.between(calm, ended), "Somebody who only listens is not interrupted")
        assertEquals(VoiceNews.Paused, VoiceNews.between(calm, calm.copy(isPaused = true)))
    }
}
