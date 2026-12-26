package me.onvo.feature.player.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import me.onvo.feature.player.Treehouse
import me.onvo.feature.player.launch.LaunchTips
import me.onvo.feature.player.session.HostReturn
import me.onvo.feature.player.session.PlayFailure
import me.onvo.feature.player.session.PlayNotice
import me.onvo.feature.player.session.PlaySessionState
import me.onvo.feature.player.session.PlayerPanel
import me.onvo.feature.player.session.RoomEnding
import me.onvo.feature.player.session.RoomEntryState
import me.onvo.feature.player.voice.VoiceState
import me.onvo.play.contract.ReleaseNotice
import me.onvo.play.contract.RoomAudience
import me.onvo.play.contract.RoomPolicy
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.contract.RoomVoiceChannel
import me.onvo.play.voice.VoiceIssue
import me.onvo.play.voice.VoiceMachine.Link
import me.onvo.play.voice.VoiceMachine.Mic

class PlayerStateTest {
    private fun voiceRoom(
        canSpeak: Boolean = true,
        status: RoomSnapshot.Status = RoomSnapshot.Status.Connected,
    ) = Treehouse.snapshot(
        audience = RoomAudience(voice = RoomVoiceChannel.Room, canSpeak = canSpeak),
        voice = true,
        voiceAvailable = true,
        status = status,
    )

    private fun policy(
        tier: String,
        voice: Boolean,
    ) = RoomPolicy(voiceIncluded = voice, tier = tier)

    @Test
    fun `the microphone button`() {
        assertEquals(MicState.Plus, MicState.of(null, Mic.Off, offersPlus = true))
        assertEquals(MicState.Hidden, MicState.of(null, Mic.Off, offersPlus = false))
        assertEquals(MicState.Live, MicState.of(voiceRoom(), Mic.Live, false))
        assertEquals(MicState.Opening, MicState.of(voiceRoom(), Mic.Opening, false))
        assertEquals(MicState.ListenOnly, MicState.of(voiceRoom(canSpeak = false), Mic.Off, false))
        assertEquals(MicState.Hidden, MicState.of(Treehouse.snapshot(), Mic.Off, false))
        assertEquals(listOf(0, 0, 1, 2, 4, 4), listOf(0.0, 0.1, 0.2, 0.5, 1.0, 3.0).map(::micLevelStep))
    }

    @Test
    fun `the voice line`() {
        fun status(
            room: RoomSnapshot,
            link: Link,
            mic: Mic = Mic.Off,
            isInterrupted: Boolean = false,
            isPaused: Boolean = false,
        ) = VoiceStatus.of(room, VoiceState(link = link, mic = mic, isInterrupted = isInterrupted, isPaused = isPaused))
        assertEquals(VoiceStatus.Off, status(Treehouse.snapshot(), Link.Connected))
        assertEquals(VoiceStatus.Reconnecting, status(voiceRoom(status = RoomSnapshot.Status.Reconnecting), Link.Connected, Mic.Live))
        assertEquals(VoiceStatus.Failed(VoiceIssue.Media), status(voiceRoom(), Link.Failed(VoiceIssue.Media)))
        assertEquals(VoiceStatus.Live, status(voiceRoom(), Link.Rotating, Mic.Live), "a new channel is not worth a word")
        assertEquals(VoiceStatus.ListenOnly, status(voiceRoom(canSpeak = false), Link.Connected))
        assertEquals(VoiceStatus.Connecting, status(voiceRoom(), Link.Connecting))
        assertEquals(VoiceStatus.Interrupted, status(voiceRoom(), Link.Connected, isInterrupted = true, isPaused = true))
        assertEquals(VoiceStatus.Paused, status(voiceRoom(), Link.Connected, isPaused = true))
    }

    @Test
    fun `Plus is offered only where it helps`() {
        val free = policy("free", voice = false)
        assertTrue(PlusOffer.applies(null, isOnline = true, hasInvite = false))
        assertFalse(PlusOffer.applies(null, isOnline = true, hasInvite = true))
        assertFalse(PlusOffer.applies(null, isOnline = false, hasInvite = false))
        assertTrue(PlusOffer.applies(Treehouse.snapshot(policy = free), isOnline = true, hasInvite = false))
        assertFalse(PlusOffer.applies(Treehouse.snapshot(voiceAvailable = true, policy = free), isOnline = true, hasInvite = false))
        assertFalse(PlusOffer.applies(Treehouse.snapshot(), isOnline = true, hasInvite = false))
    }

    private val release = ReleaseNotice(version = 4)
    private val away = HostReturn("room", deadline = 0, isMine = false)
    private val ending = RoomEnding("room", "Treehouse", "reconnect_failed")

    @Test
    fun `the most urgent banner wins`() {
        assertEquals(PlayerBanner.Release(release), PlayerBanner.of(release, away, ending))
        assertEquals(PlayerBanner.HostAway(away), PlayerBanner.of(hostReturn = away, ending = ending))
        assertEquals(PlayerBanner.Ending(ending), PlayerBanner.of(ending = ending, entry = RoomEntryState.Entering(creating = false)))
        assertNull(PlayerBanner.of())
        val word = PlayNotice("A player left")
        val way = PlayNotice("The room is open", action = PlayNotice.Action("Join") {})
        assertEquals(PlayerBanner.HostAway(away), PlayerBanner.of(hostReturn = away, notice = word))
        assertEquals(PlayerBanner.Notice(way), PlayerBanner.of(hostReturn = away, ending = ending, notice = way))
        assertEquals(PlayerBanner.Release(release), PlayerBanner.of(release, notice = way))
    }

    @Test
    fun `the open sheet says its own things itself`() {
        val lost = PlaySessionState(ending = ending)
        assertEquals(PlayerBanner.Ending(ending), PlayerBanner.of(lost, dismissed = null))
        assertNull(PlayerBanner.of(lost, dismissed = ending), "it was put away")
        assertNull(PlayerBanner.of(lost.copy(panel = PlayerPanel.Room), dismissed = null))
        val waiting = PlaySessionState(entry = RoomEntryState.Entering(creating = true))
        assertIs<PlayerBanner.Waiting>(PlayerBanner.of(waiting, null))
        assertNull(PlayerBanner.of(waiting.copy(panel = PlayerPanel.Room), null))
        assertIs<PlayerBanner.Release>(PlayerBanner.of(PlaySessionState(release = release, panel = PlayerPanel.Chat), null))
    }

    @Test
    fun countdowns() {
        assertEquals(60, Countdown.seconds(deadlineMillis = 159_200, nowMillis = 100_000))
        assertEquals(0, Countdown.seconds(95_000, 100_000))
        assertEquals(listOf("1:00", "0:59", "0:09", "0:00"), listOf(60, 59, 9, 0).map(Countdown::text))
        assertEquals(listOf(60, 30, 10), (0..90).filter(Countdown::isSpoken).sortedDescending())
    }

    @Test
    fun `failures lead somewhere`() {
        assertEquals(FailureAction.Reload, FailureAction.of(PlayFailure.Stopped))
        assertEquals(FailureAction.Retry, FailureAction.of(PlayFailure.Offline))
        assertEquals(FailureAction.Retry, FailureAction.of(PlayFailure.StorageFull))
        assertEquals(FailureAction.SignIn, FailureAction.of(PlayFailure.SignIn))
        assertNull(FailureAction.of(PlayFailure.Region))
    }

    @Test
    fun `a profile leads back to where it was opened`() {
        val ben = PlayerPanel.Profile("ben")
        assertEquals(PlayerPanel.Room, PanelTrail.back(PlayerPanel.Room, ben, null))
        assertEquals(PlayerPanel.Chat, PanelTrail.back(PlayerPanel.Chat, ben, null))
        assertEquals(PlayerPanel.Chat, PanelTrail.back(ben, PlayerPanel.Profile("cleo"), PlayerPanel.Chat))
        assertNull(PanelTrail.back(null, PlayerPanel.Plus, PlayerPanel.Room), "the game opened it")
        assertNull(PanelTrail.back(ben, PlayerPanel.Room, PlayerPanel.Chat))
        assertNull(PanelTrail.back(ben, null, PlayerPanel.Chat))
    }

    @Test
    fun `tips fit the game and none is lost`() {
        assertTrue(LaunchTips.of(isOnline = false, seed = 1).none { it == "rooms" || it == "voice" })
        for (seed in listOf(-7, 0, 3, Int.MIN_VALUE)) {
            val tips = LaunchTips.of(isOnline = true, seed)
            assertEquals(5, tips.toSet().size)
        }
    }
}
