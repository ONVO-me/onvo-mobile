package me.onvo.play.voice

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.contract.RoomSnapshot.Status
import me.onvo.play.contract.RoomVoiceChannel
import me.onvo.play.voice.VoiceMachine.Effect
import me.onvo.play.voice.VoiceMachine.Event

/**
 * The worst thing voice can do is to listen when the player thinks it does not. Long random
 * histories, with answers that come late, twice or in the wrong order, must never get there.
 */
class VoiceMicrophoneSafetyTest {
    @Test
    fun `the device is never open without a reason`() {
        var opened = 0
        for (seed in 1..1000) {
            val world = World(Random(seed))
            for (step in 0 until 200) {
                val event = world.step()
                assertNull(world.violation, "seed $seed, step $step, after $event")
            }
            world.send(Event.Seat(null))
            assertEquals(emptySet(), world.open, "seed $seed")
            opened += world.openings
        }
        assertTrue(opened > 1000, "the histories get far enough to mean something: $opened")
    }

    /** A device and a service that do what the machine says and answer whenever they like. */
    private class World(
        private val random: Random,
    ) {
        val open = mutableSetOf<Int>()
        var openings = 0
        private val machine = VoiceMachine()
        private var room: RoomSnapshot? = null
        private val connections = mutableSetOf<Int>()
        private val opening = mutableSetOf<Int>()
        private var wish = 0
        private val published = mutableListOf<Effect.Publish>()

        val violation: String?
            get() =
                when {
                    open.isEmpty() -> null
                    machine.mic == VoiceMachine.Mic.Off -> "open while the screen shows off"
                    room?.status != Status.Connected || room?.audience?.canSpeak != true -> "open without the right to speak"
                    open.size > 1 -> "two captures"
                    else -> null
                }

        fun step(): Event {
            val event = nextEvent()
            // The device opens first and tells about it afterwards.
            if (event is Event.Captured && opening.remove(event.capture)) {
                open += event.capture
                openings += 1
            }
            send(event)
            return event
        }

        fun send(event: Event) {
            for (effect in machine.handle(event)) {
                when (effect) {
                    is Effect.RequestAccess -> connections += effect.connection
                    is Effect.OpenMicrophone -> opening += effect.capture
                    is Effect.CloseMicrophone -> open -= effect.capture
                    is Effect.Publish -> published += effect
                    is Effect.StartWishTimer -> wish = effect.wish
                    is Effect.Connect, is Effect.Disconnect, is Effect.StartRotationTimer, is Effect.Unpublish -> Unit
                }
            }
        }

        private fun nextEvent(): Event {
            // Mostly the newest one, or few histories would get as far as a live microphone.
            val connection = if (random.nextInt(3) > 0) connections.maxOrNull() ?: 0 else connections.randomOrNull(random) ?: 0
            return when (random.nextInt(23)) {
                0, 1 -> changeRoom()
                2, 3 -> Event.ToggleMic
                4 -> Event.OpenMic
                5 -> Event.Retry
                6 -> Event.Online(random.nextBoolean())
                7, 8 -> Event.Granted(connection, grant(revision = room?.voiceRevision ?: 1, publish = random.nextInt(8) > 0))
                9, 10 -> Event.Connected(connection)
                11 -> Event.ConnectFailed(connection, VoiceIssue.Signal)
                12 -> Event.Reconnecting(connection)
                13 -> Event.Disconnected(connection, channelDeleted = random.nextBoolean())
                14 -> Event.RotationExpired(connection)
                15, 16 -> opening.randomOrNull(random)?.let { Event.Captured(it) } ?: Event.CloseMic
                17 -> {
                    val sent = published.randomOrNull(random) ?: return Event.Interrupted
                    if (random.nextBoolean()) {
                        Event.Published(sent.connection, sent.capture)
                    } else {
                        Event.PublishFailed(sent.connection, sent.capture)
                    }
                }
                18 -> Event.Interrupted
                19 -> Event.WishExpired(wish)
                20 -> Event.MicrophoneLost(VoiceIssue.MicrophoneMissing)
                21 -> Event.CaptureFailed(opening.randomOrNull(random) ?: 0, VoiceIssue.MicrophoneBusy)
                else -> Event.Resumed(random.nextInt(60).seconds, asAsked = random.nextBoolean())
            }
        }

        private fun changeRoom(): Event {
            // Mostly an ordinary room, or nothing else would have time to happen.
            room =
                if (random.nextInt(3) > 0) {
                    voiceRoom(revision = random.nextInt(1, 3))
                } else {
                    listOf(
                        null,
                        voiceRoom(canSpeak = false),
                        voiceRoom(status = Status.Reconnecting),
                        voiceRoom(status = Status.Closed),
                        voiceRoom(isOn = false),
                        voiceRoom(revision = 3, channel = RoomVoiceChannel.Group, scope = "red"),
                        voiceRoom(id = "other"),
                    ).random(random)
                }
            return Event.Seat(VoiceSeat.of(room))
        }
    }
}
