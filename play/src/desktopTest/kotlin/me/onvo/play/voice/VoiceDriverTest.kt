package me.onvo.play.voice

import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.contract.RoomSnapshot.Status
import me.onvo.play.contract.RoomVoiceAccess
import me.onvo.play.voice.VoiceMachine.Link
import me.onvo.play.voice.VoiceMachine.Mic

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceDriverTest {
    /** Records what voice asks for. Answers come at once unless a call is held. */
    private class FakeTransport : VoiceTransport {
        override var onEvent: ((VoiceTransportEvent) -> Unit)? = null
        private val log = mutableListOf<String>()
        var volumes: Map<String, Double> = emptyMap()
            private set
        var volumeUpdates = 0
        var meter: ((Double) -> Unit)? = null
            private set
        var connectFailure: Exception? = null
        var microphoneFailure: Exception? = null
        var publishFails = false
        var heldPublish: CompletableDeferred<Unit>? = null

        fun takeLog() = log.toList().also { log.clear() }

        fun say(event: VoiceTransportEvent) = assertNotNull(onEvent)(event)

        override fun startAudio() {
            log += "audio on"
        }

        override fun stopAudio() {
            log += "audio off"
        }

        override suspend fun connect(
            connection: Int,
            url: String,
            token: String,
        ) {
            log += "connect $connection"
            connectFailure?.let { throw it }
        }

        override fun disconnect(connection: Int) {
            log += "disconnect $connection"
        }

        override suspend fun openMicrophone(capture: Int) {
            log += "open $capture"
            microphoneFailure?.let { throw it }
        }

        override fun closeMicrophone(capture: Int) {
            log += "close $capture"
        }

        override suspend fun publish(
            capture: Int,
            connection: Int,
            bitrate: Int,
        ) {
            log += "publish $capture on $connection"
            heldPublish?.await()
            if (publishFails) throw PlayError("timeout")
            log += "published $capture"
        }

        override suspend fun unpublish(connection: Int) {
            log += "unpublish $connection"
        }

        override fun setVolumes(volumes: Map<String, Double>) {
            this.volumes = volumes
            volumeUpdates += 1
        }

        override fun setMeter(report: ((Double) -> Unit)?) {
            meter = report
        }
    }

    private val transport = FakeTransport()
    private val grants = mutableListOf<RoomVoiceAccess>()

    /** What the service has now. A grant carries it. */
    private var revision = 1
    private var grantError: PlayError? = null

    /** Starts new work in place and only a yield goes to the end of the queue, like `Dispatchers.Main.immediate`. */
    private class ImmediateDispatcher(
        private val queue: CoroutineDispatcher,
    ) : CoroutineDispatcher() {
        override fun isDispatchNeeded(context: CoroutineContext) = false

        override fun dispatch(
            context: CoroutineContext,
            block: Runnable,
        ) = queue.dispatch(context, block)
    }

    private fun TestScope.makeDriver(): VoiceDriver {
        val queue = StandardTestDispatcher(testScheduler)
        return VoiceDriver(
            transport = transport,
            scope = CoroutineScope(SupervisorJob() + ImmediateDispatcher(queue)),
            access = {
                grantError?.let { throw it }
                grant(revision = revision).also { grants += it }
            },
            wait = { withContext(queue) { delay(it) } },
        )
    }

    private fun moveChannel(driver: VoiceDriver) {
        revision += 1
        driver.update(voiceRoom(revision = revision))
    }

    private fun TestScope.listening(room: RoomSnapshot = voiceRoom()): VoiceDriver {
        val driver = makeDriver()
        driver.update(room)
        runCurrent()
        transport.takeLog()
        return driver
    }

    private fun TestScope.speaking(): VoiceDriver {
        val driver = listening()
        driver.toggleMic()
        runCurrent()
        assertEquals(Mic.Live, driver.mic)
        return driver
    }

    // Connecting

    @Test
    fun `audio is taken first and given back last`() = runTest {
        val driver = makeDriver()
        driver.update(voiceRoom())
        runCurrent()
        assertEquals(listOf("audio on", "connect 1"), transport.takeLog())
        assertEquals(Link.Connected, driver.link)
        assertTrue(driver.isActive)

        driver.update(null)
        assertEquals(listOf("disconnect 1", "audio off"), transport.takeLog())
        assertEquals(Link.Off, driver.link)
        assertFalse(driver.isActive)
    }

    @Test
    fun `audio is held while the room reconnects`() = runTest {
        val driver = listening()
        driver.update(voiceRoom(status = Status.Reconnecting))
        assertEquals(listOf("disconnect 1"), transport.takeLog())
        assertEquals(Link.Reconnecting, driver.link)
        assertTrue(driver.isActive)
    }

    @Test
    fun `every connection asks for its own grant`() = runTest {
        val driver = listening()
        moveChannel(driver)
        runCurrent()
        assertEquals(listOf(1, 2), grants.map { it.revision })
        assertEquals(listOf("disconnect 1", "connect 2"), transport.takeLog())
    }

    @Test
    fun `a connection given up before it starts is never made`() = runTest {
        val driver = makeDriver()
        var hasLeft = false
        // The first news after the grant: the connection is ordered and has not started yet.
        driver.onChange = {
            if (grants.isNotEmpty() && !hasLeft) {
                hasLeft = true
                driver.update(null)
            }
        }
        driver.update(voiceRoom())
        runCurrent()
        assertTrue(hasLeft)
        assertEquals(listOf("audio on", "disconnect 1", "audio off"), transport.takeLog())
    }

    @Test
    fun `failures reach the screen`() = runTest {
        grantError = PlayError("voice_unavailable")
        val driver = makeDriver()
        driver.update(voiceRoom())
        runCurrent()
        assertEquals(Link.Failed(VoiceIssue.Access), driver.link)

        grantError = null
        for ((failure, issue) in listOf(
            VoiceException(VoiceIssue.Signal) to VoiceIssue.Signal,
            IllegalStateException("odd") to VoiceIssue.Media,
            CancellationException("cancelled by itself") to VoiceIssue.Media,
        )) {
            transport.connectFailure = failure
            driver.retry()
            runCurrent()
            assertEquals(Link.Failed(issue), driver.link)
        }

        transport.connectFailure = null
        driver.setOnline(true)
        runCurrent()
        assertEquals(Link.Connected, driver.link)
    }

    // Microphone

    @Test
    fun `speaking and muting`() = runTest {
        val driver = speaking()
        assertEquals(listOf("open 2", "publish 2 on 1", "published 2"), transport.takeLog())
        assertEquals(setOf("me"), driver.openMics)

        driver.toggleMic()
        assertEquals("close 2", transport.takeLog().first(), "the device closes in the same turn")
        assertEquals(Mic.Off, driver.mic)
        runCurrent()
        driver.toggleMic()
        runCurrent()
        assertEquals(Mic.Live, driver.mic)
    }

    @Test
    fun `a tap taken back at once never touches the device`() = runTest {
        val driver = listening()
        driver.toggleMic()
        driver.toggleMic()
        runCurrent()
        assertEquals(listOf("close 2"), transport.takeLog())
        assertEquals(Mic.Off, driver.mic)
    }

    @Test
    fun `press and release of a talk button`() = runTest {
        val driver = listening()
        repeat(3) {
            driver.setMicOpen(true)
            driver.setMicOpen(true)
            runCurrent()
            assertEquals(Mic.Live, driver.mic)
            driver.setMicOpen(false)
            driver.setMicOpen(false)
            runCurrent()
            assertEquals(Mic.Off, driver.mic)
        }
        val opened = transport.takeLog().filter { it.startsWith("open") }
        assertEquals(3, opened.size)
    }

    @Test
    fun `publications keep the order of the taps`() = runTest {
        val held = CompletableDeferred<Unit>()
        transport.heldPublish = held
        val driver = listening()
        driver.toggleMic()
        runCurrent()
        driver.toggleMic()
        driver.toggleMic()
        runCurrent()
        assertEquals(listOf("open 2", "publish 2 on 1", "close 2", "open 3"), transport.takeLog())
        held.complete(Unit)
        runCurrent()
        assertEquals(listOf("published 2", "unpublish 1", "publish 3 on 1", "published 3"), transport.takeLog())
        assertEquals(Mic.Live, driver.mic)
    }

    @Test
    fun `a publication that lost its reason is skipped`() = runTest {
        val held = CompletableDeferred<Unit>()
        transport.heldPublish = held
        val driver = listening()
        repeat(3) {
            driver.toggleMic()
            runCurrent()
        }
        driver.toggleMic()
        held.complete(Unit)
        runCurrent()
        assertFalse("publish 3 on 1" in transport.takeLog())
        assertEquals(Mic.Off, driver.mic)
    }

    @Test
    fun `microphone failures reach the screen`() = runTest {
        transport.microphoneFailure = VoiceException(VoiceIssue.MicrophoneDenied)
        val driver = listening()
        driver.toggleMic()
        runCurrent()
        assertEquals(VoiceIssue.MicrophoneDenied, driver.micIssue)

        transport.microphoneFailure = null
        transport.publishFails = true
        driver.toggleMic()
        runCurrent()
        assertEquals(VoiceIssue.SendFailed, driver.micIssue)
        assertEquals(Mic.Off, driver.mic)
    }

    @Test
    fun `a rotation moves the open microphone`() = runTest {
        val driver = speaking()
        transport.takeLog()
        transport.say(VoiceTransportEvent.Disconnected(1, channelDeleted = true))
        assertEquals(Link.Rotating, driver.link)
        moveChannel(driver)
        runCurrent()
        assertEquals(listOf("disconnect 1", "connect 3", "publish 2 on 3", "published 2"), transport.takeLog())
        assertEquals(Mic.Live, driver.mic)
    }

    @Test
    fun `a rotation ends when the room stays silent`() = runTest {
        val driver = listening()
        transport.say(VoiceTransportEvent.Disconnected(1, channelDeleted = true))
        advanceTimeBy(1200)
        assertEquals(Link.Rotating, driver.link)
        runCurrent()
        assertEquals(Link.Failed(VoiceIssue.Ended), driver.link)
    }

    @Test
    fun `a room that is away for long closes the microphone`() = runTest {
        val driver = speaking()
        driver.update(voiceRoom(status = Status.Reconnecting))
        advanceTimeBy(15.seconds)
        assertEquals(Mic.Opening, driver.mic)
        runCurrent()
        assertEquals(Mic.Off, driver.mic)
        assertEquals(VoiceIssue.MicrophoneInterrupted, driver.micIssue)
    }

    // Others

    @Test
    fun `the roster belongs to the current connection`() = runTest {
        val driver = listening()
        transport.say(VoiceTransportEvent.Roster(1, listeners = setOf("ana", "bo"), openMics = setOf("ana")))
        transport.say(VoiceTransportEvent.Speaking(1, setOf("ana")))
        assertEquals(setOf("me", "ana", "bo"), driver.listeners)
        assertEquals(setOf("ana"), driver.openMics)
        assertEquals(setOf("ana"), driver.speaking)

        moveChannel(driver)
        assertEquals(emptySet(), driver.speaking)
        transport.say(VoiceTransportEvent.Roster(1, listeners = setOf("ana"), openMics = setOf("ana")))
        assertEquals(emptySet(), driver.openMics)
        assertFalse("ana" in driver.listeners)
    }

    @Test
    fun `silence is local and forgotten with the room`() = runTest {
        val driver = listening()
        transport.say(VoiceTransportEvent.Roster(1, listeners = setOf("ana", "bo"), openMics = emptySet()))
        driver.toggleSilence("ana")
        assertEquals(mapOf("ana" to 0.0, "bo" to 1.0), transport.volumes)
        transport.say(VoiceTransportEvent.Roster(1, listeners = emptySet(), openMics = emptySet()))
        assertEquals(mapOf("ana" to 0.0), transport.volumes, "still silent when it returns")
        moveChannel(driver)
        assertEquals(setOf("ana"), driver.silenced)
        driver.toggleSilence("ana")
        assertEquals(emptyMap(), transport.volumes)
        driver.toggleSilence("ana")
        driver.update(null)
        assertEquals(emptySet(), driver.silenced)
    }

    @Test
    fun `a chosen volume adds to distance and silence`() = runTest {
        val driver = listening(voiceRoom(range = 10.0))
        transport.say(VoiceTransportEvent.Roster(1, listeners = setOf("ana", "bo"), openMics = emptySet()))
        driver.move(mapOf("me" to listOf(0.0, 0.0), "ana" to listOf(5.0, 0.0), "bo" to listOf(0.0, 0.0)))
        driver.setVolume(1.5, "ana")
        assertEquals(mapOf("ana" to 0.75, "bo" to 1.0), transport.volumes)
        driver.setVolume(7.0, "bo")
        driver.setVolume(Double.NaN, "bo")
        assertEquals(mapOf("ana" to 0.75, "bo" to 2.0), transport.volumes)
        driver.toggleSilence("ana")
        assertEquals(0.0, transport.volumes["ana"])
        driver.toggleSilence("ana")
        assertEquals(0.75, transport.volumes["ana"])
        driver.setVolume(1.0, "ana")
        assertEquals(mapOf("bo" to 2.0), driver.volumes)
        driver.update(voiceRoom(id = "other"))
        assertEquals(emptyMap(), driver.volumes, "seats are new in every room")
    }

    /** The room changes its channel often, and a voice can sound before the new roster is here. */
    @Test
    fun `a quiet seat stays quiet while the channel changes`() = runTest {
        val driver = listening()
        transport.say(VoiceTransportEvent.Roster(1, listeners = setOf("ana", "bo"), openMics = emptySet()))
        driver.setVolume(0.25, "ana")
        moveChannel(driver)
        assertEquals(mapOf("ana" to 0.25), transport.volumes)
        driver.setPaused(true)
        driver.setVolume(1.0, "ana")
        assertEquals(mapOf("ana" to 0.0), transport.volumes, "nobody is heard during a pause")
    }

    @Test
    fun `voices fade with distance and only changes are sent`() = runTest {
        val driver = listening(voiceRoom(range = 10.0))
        transport.say(VoiceTransportEvent.Roster(1, listeners = setOf("ana", "bo"), openMics = emptySet()))
        driver.move(mapOf("me" to listOf(0.0, 0.0), "ana" to listOf(5.0, 0.0)))
        assertEquals(mapOf("ana" to 0.5, "bo" to 0.0), transport.volumes)
        val updates = transport.volumeUpdates
        driver.move(mapOf("me" to listOf(0.0, 0.0), "ana" to listOf(5.001, 0.0)))
        driver.move(mapOf("ana" to listOf(9.0, 0.0)))
        assertEquals(updates, transport.volumeUpdates)
        driver.update(voiceRoom())
        assertEquals(mapOf("ana" to 1.0, "bo" to 1.0), transport.volumes)
    }

    // Pause, meter, device

    @Test
    fun `a pause is quiet in both directions`() = runTest {
        val driver = speaking()
        transport.say(VoiceTransportEvent.Roster(1, listeners = setOf("ana"), openMics = emptySet()))
        driver.setPaused(true)
        assertEquals(Mic.Off, driver.mic)
        assertEquals(Link.Connected, driver.link)
        assertEquals(mapOf("ana" to 0.0), transport.volumes)
        driver.setPaused(false)
        assertEquals(mapOf("ana" to 1.0), transport.volumes)
        assertEquals(Mic.Off, driver.mic)

        driver.setPaused(true)
        driver.toggleMic()
        assertFalse(driver.isPaused)
    }

    @Test
    fun `the meter runs only while it is seen and live`() = runTest {
        val driver = listening()
        driver.setMeterVisible(true)
        assertNull(transport.meter)
        driver.toggleMic()
        runCurrent()
        assertNotNull(transport.meter)(0.14)
        assertEquals(1.0, driver.level)
        transport.say(VoiceTransportEvent.Interrupted)
        assertNull(transport.meter)
        transport.say(VoiceTransportEvent.Resumed(2.seconds, asAsked = true))
        assertNotNull(transport.meter)
        driver.setMeterVisible(false)
        assertNull(transport.meter)
        assertEquals(0.0, driver.level)
    }

    @Test
    fun `device news reaches the screen`() = runTest {
        val driver = speaking()
        transport.say(VoiceTransportEvent.Output("Headset"))
        assertEquals("Headset", driver.output)
        transport.say(VoiceTransportEvent.Interrupted)
        assertTrue(driver.isInterrupted)
        transport.say(VoiceTransportEvent.Resumed(90.seconds, asAsked = true))
        assertEquals(VoiceIssue.MicrophoneInterrupted, driver.micIssue)
        transport.say(VoiceTransportEvent.Reconnecting(1))
        assertEquals(Link.Reconnecting, driver.link)
        transport.say(VoiceTransportEvent.Reconnected(1))
        assertEquals(Link.Connected, driver.link)
    }
}
