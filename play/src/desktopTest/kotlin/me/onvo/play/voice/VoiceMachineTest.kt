package me.onvo.play.voice

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.contract.RoomSnapshot.Status
import me.onvo.play.contract.RoomVoiceAccess
import me.onvo.play.contract.RoomVoiceChannel
import me.onvo.play.voice.VoiceMachine.Effect
import me.onvo.play.voice.VoiceMachine.Event
import me.onvo.play.voice.VoiceMachine.Link
import me.onvo.play.voice.VoiceMachine.Mic

class VoiceMachineTest {
    private var machine = VoiceMachine()

    private fun follow(room: RoomSnapshot?) = machine.handle(Event.Seat(VoiceSeat.of(room)))

    /** Connected as connection 1. */
    private fun listen(access: RoomVoiceAccess = grant()) {
        follow(voiceRoom())
        machine.handle(Event.Granted(1, access))
        machine.handle(Event.Connected(1))
    }

    /** Connected as connection 1, live with capture 2. */
    private fun speak() {
        listen()
        machine.handle(Event.ToggleMic)
        machine.handle(Event.Captured(2))
        machine.handle(Event.Published(1, 2))
    }

    private fun failToConnect() {
        follow(voiceRoom())
        machine.handle(Event.ConnectFailed(1, VoiceIssue.Signal))
    }

    private fun assertEffects(
        effects: List<Effect>,
        vararg expected: Effect,
    ) = assertEquals(expected.toList(), effects)

    // Listening

    @Test
    fun `nothing happens without voice`() {
        for (room in listOf(null, voiceRoom(isOn = false), voiceRoom(channel = null), voiceRoom(status = Status.Closed))) {
            assertEffects(follow(room))
            assertEquals(Link.Off, machine.link)
            assertFalse(machine.needsAudio)
            assertEffects(machine.handle(Event.ToggleMic))
            assertEquals(Mic.Off, machine.mic)
        }
    }

    @Test
    fun `listening connects by itself with the microphone off`() {
        assertEffects(follow(voiceRoom()), Effect.RequestAccess(1))
        assertEquals(Link.Connecting, machine.link)
        assertTrue(machine.needsAudio)
        assertEffects(machine.handle(Event.Granted(1, grant())), Effect.Connect(1, "wss://voice.test", "token"))
        assertEffects(machine.handle(Event.Connected(1)))
        assertEquals(Link.Connected, machine.link)
        assertEquals(Mic.Off, machine.mic)
        assertEffects(follow(voiceRoom()))
        assertEquals(Link.Connected, machine.link, "changes of the roster do not reconnect")
    }

    @Test
    fun `a grant for another revision is refused`() {
        follow(voiceRoom(revision = 2))
        assertEffects(machine.handle(Event.Granted(1, grant(revision = 1))), Effect.Disconnect(1))
        assertEquals(Link.Failed(VoiceIssue.Access), machine.link)
        assertEffects(follow(voiceRoom(revision = 3)), Effect.RequestAccess(2))
    }

    @Test
    fun `answers for an older connection are ignored`() {
        follow(voiceRoom(revision = 1))
        assertEffects(follow(voiceRoom(revision = 2)), Effect.Disconnect(1), Effect.RequestAccess(2))
        for (late in listOf(
            Event.Granted(1, grant()),
            Event.Connected(1),
            Event.ConnectFailed(1, VoiceIssue.Media),
            Event.Reconnecting(1),
            Event.Disconnected(1, channelDeleted = true),
            Event.RotationExpired(1),
        )) {
            assertEffects(machine.handle(late))
            assertEquals(Link.Connecting, machine.link)
        }
    }

    // Failure and retry

    @Test
    fun `every stage of a failure has its reason`() {
        for (issue in listOf(VoiceIssue.Access, VoiceIssue.Signal, VoiceIssue.Media)) {
            machine = VoiceMachine()
            follow(voiceRoom())
            assertEffects(machine.handle(Event.ConnectFailed(1, issue)), Effect.Disconnect(1))
            assertEquals(Link.Failed(issue), machine.link)
            assertFalse(machine.needsAudio)
        }
    }

    @Test
    fun `an ended session fails`() {
        listen()
        assertEffects(machine.handle(Event.Disconnected(1, channelDeleted = false)), Effect.Disconnect(1))
        assertEquals(Link.Failed(VoiceIssue.Ended), machine.link)
    }

    @Test
    fun `a failure stays through roster changes until a tap`() {
        failToConnect()
        assertEffects(follow(voiceRoom()))
        assertEquals(Link.Failed(VoiceIssue.Signal), machine.link)
        assertEffects(machine.handle(Event.Retry), Effect.RequestAccess(2))
        assertEquals(Link.Connecting, machine.link)
        assertEffects(machine.handle(Event.Retry))
    }

    @Test
    fun `offline keeps the audio and reconnects with the network`() {
        listen()
        assertEffects(machine.handle(Event.Online(false)))
        assertEquals(Link.Connected, machine.link)
        machine.handle(Event.Disconnected(1, channelDeleted = false))
        assertEquals(Link.Failed(VoiceIssue.Offline), machine.link)
        assertTrue(machine.needsAudio)
        assertEffects(machine.handle(Event.Online(true)), Effect.RequestAccess(2))
    }

    @Test
    fun `the return of the network only restores listening`() {
        speak()
        machine.handle(Event.Online(false))
        assertEffects(
            machine.handle(Event.Disconnected(1, channelDeleted = false)),
            Effect.CloseMicrophone(2),
            Effect.Unpublish(1),
            Effect.Disconnect(1),
        )
        machine.handle(Event.Online(true))
        machine.handle(Event.Granted(3, grant()))
        assertEffects(machine.handle(Event.Connected(3)))
        assertEquals(Mic.Off, machine.mic)
    }

    @Test
    fun `one tap after a failure reconnects and speaks`() {
        failToConnect()
        assertEffects(machine.handle(Event.ToggleMic), Effect.RequestAccess(3))
        assertEquals(Mic.Opening, machine.mic)
        machine.handle(Event.Granted(3, grant()))
        assertEffects(machine.handle(Event.Connected(3)), Effect.OpenMicrophone(2))
    }

    @Test
    fun `a repair keeps the connection and the microphone`() {
        speak()
        assertEffects(machine.handle(Event.Reconnecting(1)))
        assertEquals(Link.Reconnecting, machine.link)
        assertEquals(Mic.Opening, machine.mic)
        assertEffects(machine.handle(Event.Connected(1)))
        assertEquals(Mic.Live, machine.mic)
    }

    @Test
    fun `a repair reported after the end changes nothing`() {
        listen()
        machine.handle(Event.Disconnected(1, channelDeleted = true))
        machine.handle(Event.Connected(1))
        assertEquals(Link.Rotating, machine.link)
        machine.handle(Event.RotationExpired(1))
        machine.handle(Event.Connected(1))
        assertEquals(Link.Failed(VoiceIssue.Ended), machine.link)
    }

    // Microphone

    @Test
    fun `a tap opens, publishes and goes live`() {
        listen()
        assertEffects(machine.handle(Event.ToggleMic), Effect.OpenMicrophone(2))
        assertEquals(Mic.Opening, machine.mic)
        assertEffects(machine.handle(Event.Captured(2)), Effect.Publish(1, 2, 64_000))
        assertTrue(machine.mayPublish(1, 2))
        assertEffects(machine.handle(Event.Published(1, 2)))
        assertEquals(Mic.Live, machine.mic)
    }

    @Test
    fun `muting closes the device before anything else`() {
        speak()
        assertEffects(machine.handle(Event.ToggleMic), Effect.CloseMicrophone(2), Effect.Unpublish(1))
        assertEquals(Mic.Off, machine.mic)
        assertFalse(machine.mayPublish(1, 2))
    }

    @Test
    fun `holding a button to talk opens once and closes on release`() {
        listen()
        assertEffects(machine.handle(Event.OpenMic), Effect.OpenMicrophone(2))
        assertEffects(machine.handle(Event.OpenMic))
        machine.handle(Event.Captured(2))
        machine.handle(Event.Published(1, 2))
        assertEffects(machine.handle(Event.OpenMic))
        assertEquals(Mic.Live, machine.mic)
        assertEffects(machine.handle(Event.CloseMic), Effect.CloseMicrophone(2), Effect.Unpublish(1))
        assertEffects(machine.handle(Event.CloseMic))
        assertEquals(Mic.Off, machine.mic)

        // Without the right to speak a press does nothing.
        follow(voiceRoom(canSpeak = false))
        assertEffects(machine.handle(Event.OpenMic))
        assertEquals(Mic.Off, machine.mic)
    }

    @Test
    fun `a tap while connecting waits for the connection`() {
        follow(voiceRoom())
        assertEffects(machine.handle(Event.ToggleMic))
        assertEquals(Mic.Opening, machine.mic)
        machine.handle(Event.Granted(1, grant()))
        assertEffects(machine.handle(Event.Connected(1)), Effect.OpenMicrophone(2))
        assertEffects(follow(voiceRoom()))
    }

    @Test
    fun `a permission that comes after cancelling stays closed`() {
        listen()
        machine.handle(Event.ToggleMic)
        assertEffects(machine.handle(Event.ToggleMic), Effect.CloseMicrophone(2))
        assertEffects(machine.handle(Event.Captured(2)), Effect.CloseMicrophone(2))
        assertEffects(machine.handle(Event.CaptureFailed(2, VoiceIssue.MicrophoneDenied)))
        assertNull(machine.micIssue)
        assertEquals(Mic.Off, machine.mic)
    }

    @Test
    fun `microphone failures are shown until the next tap`() {
        val issues =
            listOf(VoiceIssue.MicrophoneDenied, VoiceIssue.MicrophoneMissing, VoiceIssue.MicrophoneBusy, VoiceIssue.MicrophoneFailed)
        for (issue in issues) {
            machine = VoiceMachine()
            listen()
            machine.handle(Event.ToggleMic)
            assertEffects(machine.handle(Event.CaptureFailed(2, issue)), Effect.CloseMicrophone(2))
            assertEquals(issue, machine.micIssue)
            assertEquals(Mic.Off, machine.mic)
            assertEquals(Link.Connected, machine.link)
            machine.handle(Event.ToggleMic)
            assertNull(machine.micIssue)
        }
    }

    @Test
    fun `a failed publication releases the microphone`() {
        listen()
        machine.handle(Event.ToggleMic)
        machine.handle(Event.Captured(2))
        assertEffects(machine.handle(Event.PublishFailed(1, 2)), Effect.CloseMicrophone(2), Effect.Unpublish(1))
        assertEquals(VoiceIssue.SendFailed, machine.micIssue)
        assertEffects(machine.handle(Event.Published(1, 2)))
        assertEquals(Mic.Off, machine.mic)
    }

    @Test
    fun `a grant without publishing only listens`() {
        listen(grant(publish = false))
        assertEffects(machine.handle(Event.ToggleMic), Effect.CloseMicrophone(2))
        assertEquals(VoiceIssue.ListenOnly, machine.micIssue)
    }

    @Test
    fun `a bitrate outside the agreed range falls back`() {
        for ((granted, used) in listOf(null to 40_000, 15_999 to 40_000, 16_000 to 16_000, 128_000 to 128_000, 128_001 to 40_000)) {
            machine = VoiceMachine()
            listen(grant(bitrate = granted))
            machine.handle(Event.ToggleMic)
            assertEffects(machine.handle(Event.Captured(2)), Effect.Publish(1, 2, used))
        }
    }

    // Rotation

    @Test
    fun `the same capture survives a rotation`() {
        speak()
        assertEffects(machine.handle(Event.Disconnected(1, channelDeleted = true)), Effect.StartRotationTimer(1))
        assertEquals(Link.Rotating, machine.link)
        assertEquals(Mic.Opening, machine.mic)
        assertEffects(machine.handle(Event.PublishFailed(1, 2)))

        assertEffects(follow(voiceRoom(revision = 2)), Effect.Disconnect(1), Effect.RequestAccess(3))
        machine.handle(Event.Granted(3, grant(revision = 2)))
        assertEffects(machine.handle(Event.Connected(3)), Effect.Publish(3, 2, 64_000))
        assertEffects(machine.handle(Event.RotationExpired(1)))
        machine.handle(Event.Published(3, 2))
        assertEquals(Mic.Live, machine.mic)
    }

    @Test
    fun `a revision that arrives before the deletion keeps the capture too`() {
        speak()
        assertEffects(follow(voiceRoom(revision = 2)), Effect.Disconnect(1), Effect.RequestAccess(3))
        assertEquals(Mic.Opening, machine.mic)
    }

    @Test
    fun `a rotation without a new channel ends`() {
        speak()
        machine.handle(Event.Disconnected(1, channelDeleted = true))
        assertEffects(machine.handle(Event.Disconnected(1, channelDeleted = false)))
        assertEffects(machine.handle(Event.RotationExpired(1)), Effect.CloseMicrophone(2), Effect.Disconnect(1))
        assertEquals(Link.Failed(VoiceIssue.Ended), machine.link)
    }

    @Test
    fun `a channel deleted while connecting is a failure`() {
        follow(voiceRoom())
        machine.handle(Event.Disconnected(1, channelDeleted = true))
        assertEquals(Link.Failed(VoiceIssue.Ended), machine.link)
    }

    // Losing the right to speak

    @Test
    fun `every loss of the right to speak releases at once`() {
        val losses =
            listOf(
                voiceRoom(canSpeak = false),
                voiceRoom(channel = RoomVoiceChannel.Group, scope = "red"),
                voiceRoom(status = Status.Reconnecting),
                voiceRoom(status = Status.Closed),
                // The host's plan ended, or the host turned voice off.
                voiceRoom(isOn = false),
                voiceRoom(channel = null),
                voiceRoom(selfID = "me-again"),
                voiceRoom(id = "other"),
                null,
            )
        for (room in losses) {
            machine = VoiceMachine()
            speak()
            assertEquals(listOf(Effect.CloseMicrophone(2), Effect.Unpublish(1)), follow(room).take(2))
            assertNotEquals(Mic.Live, machine.mic)
        }
    }

    @Test
    fun `getting the right back does not reopen the microphone`() {
        speak()
        follow(voiceRoom(canSpeak = false))
        assertFalse(machine.canSpeak)
        assertEquals(Link.Connected, machine.link)
        assertEffects(follow(voiceRoom()))
        assertTrue(machine.canSpeak)
        assertEquals(Mic.Off, machine.mic)
    }

    @Test
    fun `another scope of the same group is another channel`() {
        follow(voiceRoom(channel = RoomVoiceChannel.Group, scope = "red-1"))
        machine.handle(Event.Granted(1, grant()))
        machine.handle(Event.Connected(1))
        machine.handle(Event.ToggleMic)
        assertEffects(follow(voiceRoom(channel = RoomVoiceChannel.Group, scope = "red-2")), Effect.CloseMicrophone(2))
    }

    @Test
    fun `voice follows the room socket`() {
        listen()
        assertEffects(follow(voiceRoom(status = Status.Reconnecting)), Effect.Disconnect(1))
        assertEquals(Link.Reconnecting, machine.link)
        assertTrue(machine.needsAudio)
        assertEffects(follow(voiceRoom()), Effect.RequestAccess(2))
        assertEffects(follow(null), Effect.Disconnect(2))
        assertFalse(machine.needsAudio)
    }

    // A microphone that comes back with the room

    /** From Wi-Fi to cellular with the phone in a pocket. */
    @Test
    fun `a microphone that was on opens again with the room`() {
        speak()
        assertEffects(
            follow(voiceRoom(status = Status.Reconnecting)),
            Effect.CloseMicrophone(2),
            Effect.Unpublish(1),
            Effect.Disconnect(1),
            Effect.StartWishTimer(3),
        )
        assertEquals(Mic.Opening, machine.mic)
        assertEffects(follow(voiceRoom(status = Status.Reconnecting)))
        assertEffects(follow(voiceRoom()), Effect.RequestAccess(4))
        machine.handle(Event.Granted(4, grant()))
        assertEffects(machine.handle(Event.Connected(4)), Effect.OpenMicrophone(5))
        assertEffects(machine.handle(Event.WishExpired(3)))
        assertEquals(Mic.Opening, machine.mic, "the wish is over with the room's return")
    }

    @Test
    fun `a microphone that waits too long stays off`() {
        speak()
        follow(voiceRoom(status = Status.Reconnecting))
        assertEffects(machine.handle(Event.WishExpired(3)))
        assertEquals(Mic.Off, machine.mic)
        assertEquals(VoiceIssue.MicrophoneInterrupted, machine.micIssue)
        follow(voiceRoom())
        machine.handle(Event.Granted(4, grant()))
        assertEffects(machine.handle(Event.Connected(4)))
    }

    @Test
    fun `a waiting microphone is given up`() {
        val ends =
            mapOf(
                "a tap" to Event.ToggleMic,
                "a release" to Event.CloseMic,
                "a call" to Event.Interrupted,
                "no right to speak" to Event.Seat(VoiceSeat.of(voiceRoom(canSpeak = false))),
                "another channel" to Event.Seat(VoiceSeat.of(voiceRoom(channel = RoomVoiceChannel.Group, scope = "red"))),
                "another room" to Event.Seat(VoiceSeat.of(voiceRoom(id = "other"))),
                "the end of the room" to Event.Seat(null),
            )
        for ((name, end) in ends) {
            machine = VoiceMachine()
            speak()
            follow(voiceRoom(status = Status.Reconnecting))
            machine.handle(end)
            assertEquals(Mic.Off, machine.mic, name)
        }
    }

    // Interruptions

    @Test
    fun `a short interruption keeps the microphone`() {
        speak()
        machine.handle(Event.Interrupted)
        assertTrue(machine.isInterrupted)
        assertEffects(machine.handle(Event.Resumed(30.seconds, asAsked = true)))
        assertFalse(machine.isInterrupted)
        assertEquals(Mic.Live, machine.mic)
    }

    @Test
    fun `a long or final interruption turns the microphone off`() {
        for ((pause, asAsked) in listOf(31 to true, 1 to false)) {
            machine = VoiceMachine()
            speak()
            machine.handle(Event.Interrupted)
            assertEffects(machine.handle(Event.Resumed(pause.seconds, asAsked)), Effect.CloseMicrophone(2), Effect.Unpublish(1))
            assertEquals(VoiceIssue.MicrophoneInterrupted, machine.micIssue)
            assertEquals(Link.Connected, machine.link)
        }
    }

    @Test
    fun `listeners are not told about the microphone after a call`() {
        listen()
        machine.handle(Event.Interrupted)
        assertEffects(machine.handle(Event.Resumed(600.seconds, asAsked = false)))
        assertNull(machine.micIssue)
        assertEffects(machine.handle(Event.MicrophoneLost(VoiceIssue.MicrophoneMissing)))
        assertNull(machine.micIssue)
    }

    @Test
    fun `an interruption lasts through a room reconnect and ends with the audio`() {
        listen()
        machine.handle(Event.Interrupted)
        follow(voiceRoom(status = Status.Reconnecting))
        assertTrue(machine.isInterrupted)
        follow(null)
        assertFalse(machine.isInterrupted)

        machine = VoiceMachine()
        listen()
        machine.handle(Event.Interrupted)
        machine.handle(Event.Disconnected(1, channelDeleted = false))
        assertFalse(machine.needsAudio)
        assertFalse(machine.isInterrupted, "nobody would report its end any more")
    }

    @Test
    fun `a lost device releases the microphone`() {
        speak()
        assertEffects(
            machine.handle(Event.MicrophoneLost(VoiceIssue.MicrophoneMissing)),
            Effect.CloseMicrophone(2),
            Effect.Unpublish(1),
        )
        assertEquals(VoiceIssue.MicrophoneMissing, machine.micIssue)
    }
}
