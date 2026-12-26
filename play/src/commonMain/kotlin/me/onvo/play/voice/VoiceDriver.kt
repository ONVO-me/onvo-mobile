package me.onvo.play.voice

import kotlin.time.Duration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.contract.RoomVoiceAccess
import me.onvo.play.voice.VoiceMachine.Effect
import me.onvo.play.voice.VoiceMachine.Event

/**
 * Runs a [VoiceMachine]: carries out its effects through a [VoiceTransport], brings the answers
 * back, and keeps what the screen shows about the other seats.
 *
 * It belongs to one thread, the one of [scope], and is only used from there. On Android that is
 * the main thread: `CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)`. Call
 * `update(null)` before the scope ends, so that the microphone and the audio are given back.
 *
 * @param access asks the room for a media grant. It is valid for 45 seconds and used once.
 * @param wait sleeps. Tests bring their own time.
 */
class VoiceDriver(
    private val transport: VoiceTransport,
    private val scope: CoroutineScope,
    private val access: suspend () -> RoomVoiceAccess,
    private val wait: suspend (Duration) -> Unit = { delay(it) },
) {
    /** Called after anything readable here may have changed. */
    var onChange: (() -> Unit)? = null

    val link: VoiceMachine.Link get() = machine.link
    val mic: VoiceMachine.Mic get() = machine.mic
    val micIssue: VoiceIssue? get() = machine.micIssue
    val canSpeak: Boolean get() = machine.canSpeak
    val isInterrupted: Boolean get() = machine.isInterrupted

    /** The room has the device's audio, so it can go on in the background. */
    val isActive: Boolean get() = machine.needsAudio

    /** Loudness of the own microphone, 0 to 1, smoothed for display. */
    val level: Double get() = meter.value
    var output: String? = null
        private set
    var speaking: Set<String> = emptySet()
        private set

    /** Seats this player does not want to hear, for this room. */
    val silenced: Set<String> get() = mix.silenced

    /** Seats the player made louder or quieter, for this room. */
    val volumes: Map<String, Double> get() = mix.chosen
    val isPaused: Boolean get() = mix.isPaused

    /** Seats in the audio channel, with the own one once it is connected. */
    val listeners: Set<String>
        get() {
            val self = selfID ?: return emptySet()
            return if (link == VoiceMachine.Link.Connected) others + self else emptySet()
        }

    val openMics: Set<String>
        get() {
            val self = selfID ?: return otherMics
            return if (mic == VoiceMachine.Mic.Live) otherMics + self else otherMics
        }

    private val machine = VoiceMachine()
    private var mix = VoiceMix()
    private val meter = VoiceLevel()
    private var isMeterWanted = false
    private var isMetering = false
    private var hasAudio = false
    private var room: String? = null
    private var selfID: String? = null

    /** Everybody else in the room, with or without a voice connection. */
    private var seats: Set<String> = emptySet()
    private var others: Set<String> = emptySet()
    private var otherMics: Set<String> = emptySet()
    private var sentVolumes: Map<String, Double> = emptyMap()

    /** The connection whose reports are shown. */
    private var current: Int? = null

    /** Publishing and unpublishing on one connection, strictly in the order of the taps. */
    private val lanes = mutableMapOf<Int, Job>()

    init {
        transport.onEvent = ::receive
    }

    // Commands

    /** Follows the room: connects, moves to a new channel, releases the microphone, or stops. */
    fun update(snapshot: RoomSnapshot?) {
        if (snapshot?.id != room) {
            room = snapshot?.id
            mix = VoiceMix()
        }
        selfID = snapshot?.selfID
        seats = snapshot?.members.orEmpty().mapNotNullTo(mutableSetOf()) { member -> member.id.takeIf { it != snapshot?.selfID } }
        val range = snapshot?.channels?.range
        if (mix.range != range) mix.range = range
        send(Event.Seat(VoiceSeat.of(snapshot)))
    }

    fun toggleMic() {
        // Nobody wants to talk to people they do not hear.
        if (mic == VoiceMachine.Mic.Off) mix.isPaused = false
        send(Event.ToggleMic)
    }

    /**
     * Opens or closes the microphone, whatever it was before. Press and release of a
     * push-to-talk button are `true` and `false`.
     */
    fun setMicOpen(isOpen: Boolean) {
        if (isOpen) mix.isPaused = false
        send(if (isOpen) Event.OpenMic else Event.CloseMic)
    }

    /** Another attempt after a failure, and the end of a pause. */
    fun retry() {
        mix.isPaused = false
        send(Event.Retry)
    }

    /**
     * Quiet in both directions, for the pause button outside the app. The seat in the channel
     * stays, and only a tap in the app opens the microphone again.
     */
    fun setPaused(isPaused: Boolean) {
        mix.isPaused = isPaused
        if (isPaused) send(Event.CloseMic) else finish()
    }

    fun setOnline(isOnline: Boolean) = send(Event.Online(isOnline))

    fun toggleSilence(seat: String) {
        mix.toggleSilence(seat)
        finish()
    }

    /** 1 is how loud the person sends. Values outside of [volumeRange] are cut. */
    fun setVolume(
        volume: Double,
        seat: String,
    ) {
        mix.setVolume(volume, seat)
        finish()
    }

    /** Seat positions from the game, for rooms where voice fades with distance. */
    fun move(positions: Map<String, List<Double>>) {
        val self = selfID ?: return
        if (mix.range == null) return
        mix.move(positions, self, others)
        sendVolumes()
    }

    /** The meter runs only while somebody looks at it and the microphone is live. */
    fun setMeterVisible(isVisible: Boolean) {
        isMeterWanted = isVisible
        finish()
    }

    // Events

    private fun receive(event: VoiceTransportEvent) {
        when (event) {
            is VoiceTransportEvent.Reconnecting -> send(Event.Reconnecting(event.connection))
            is VoiceTransportEvent.Reconnected -> send(Event.Connected(event.connection))
            is VoiceTransportEvent.Disconnected -> {
                if (event.connection == current) forgetOthers()
                send(Event.Disconnected(event.connection, event.channelDeleted))
            }
            is VoiceTransportEvent.Roster -> {
                if (event.connection != current) return
                others = event.listeners
                otherMics = event.openMics
                finish()
            }
            is VoiceTransportEvent.Speaking -> {
                if (event.connection != current || speaking == event.seats) return
                speaking = event.seats
                finish()
            }
            VoiceTransportEvent.Interrupted -> send(Event.Interrupted)
            is VoiceTransportEvent.Resumed -> send(Event.Resumed(event.after, event.asAsked))
            is VoiceTransportEvent.MicrophoneLost -> send(Event.MicrophoneLost(event.issue))
            is VoiceTransportEvent.Output -> {
                output = event.name
                finish()
            }
        }
    }

    private fun send(event: Event) {
        val effects = machine.handle(event)
        if (machine.needsAudio && !hasAudio) {
            hasAudio = true
            transport.startAudio()
        }
        effects.forEach(::run)
        if (!machine.needsAudio && hasAudio) {
            hasAudio = false
            transport.stopAudio()
        }
        finish()
    }

    private fun finish() {
        sendVolumes()
        syncMeter()
        onChange?.invoke()
    }

    // Effects

    private fun run(effect: Effect) {
        when (effect) {
            is Effect.RequestAccess -> requestAccess(effect.connection)
            is Effect.Connect -> connect(effect)
            is Effect.Disconnect -> {
                if (effect.connection == current) current = null
                forgetOthers()
                lanes.remove(effect.connection)
                transport.disconnect(effect.connection)
            }
            is Effect.StartRotationTimer ->
                scope.launch {
                    wait(VoiceMachine.RotationPatience)
                    send(Event.RotationExpired(effect.connection))
                }
            is Effect.StartWishTimer ->
                scope.launch {
                    wait(VoiceMachine.WishPatience)
                    send(Event.WishExpired(effect.wish))
                }
            is Effect.OpenMicrophone -> openMicrophone(effect.capture)
            is Effect.CloseMicrophone -> transport.closeMicrophone(effect.capture)
            is Effect.Publish -> publish(effect)
            is Effect.Unpublish ->
                queue(effect.connection) { attempt { transport.unpublish(effect.connection) } }
        }
    }

    private fun requestAccess(id: Int) {
        current = id
        later {
            var grant: RoomVoiceAccess? = null
            val failure = attempt { grant = access() }
            val granted = grant
            send(if (failure == null && granted != null) Event.Granted(id, granted) else Event.ConnectFailed(id, VoiceIssue.Access))
        }
    }

    private fun connect(effect: Effect.Connect) {
        val id = effect.connection
        later {
            // The seat can be gone before this starts. Nobody would close that connection.
            if (current != id) return@later
            val failure = attempt { transport.connect(id, effect.url, effect.token) }
            send(if (failure == null) Event.Connected(id) else Event.ConnectFailed(id, failure.issue ?: VoiceIssue.Media))
        }
    }

    private fun openMicrophone(id: Int) {
        later {
            if (!machine.mayOpen(id)) return@later
            val failure = attempt { transport.openMicrophone(id) }
            send(if (failure == null) Event.Captured(id) else Event.CaptureFailed(id, failure.issue ?: VoiceIssue.MicrophoneFailed))
        }
    }

    private fun publish(effect: Effect.Publish) {
        val (connection, capture, bitrate) = effect
        queue(connection) {
            if (!machine.mayPublish(connection, capture)) return@queue
            val failure = attempt { transport.publish(capture, connection, bitrate) }
            send(if (failure == null) Event.Published(connection, capture) else Event.PublishFailed(connection, capture))
        }
    }

    private fun queue(
        connection: Int,
        work: suspend () -> Unit,
    ) {
        val previous = lanes[connection]
        lanes[connection] =
            later {
                previous?.join()
                work()
            }
    }

    private class Failure(
        val issue: VoiceIssue?,
    )

    /** A task of its own turn, also when the scope would run it in place. */
    private fun later(work: suspend () -> Unit): Job = scope.launch {
        yield()
        work()
    }

    /** Null when it worked. */
    private suspend fun attempt(work: suspend () -> Unit): Failure? = try {
        work()
        null
    } catch (cancelled: CancellationException) {
        // The end of this scope ends everything. A call that was cancelled by itself has failed.
        if (!currentCoroutineContext().isActive) throw cancelled
        Failure(null)
    } catch (error: Exception) {
        Failure((error as? VoiceException)?.issue)
    }

    // Others

    private fun forgetOthers() {
        others = emptySet()
        otherMics = emptySet()
        speaking = emptySet()
        sentVolumes = emptyMap()
    }

    private fun sendVolumes() {
        // A voice can sound before the roster names it, after every change of the channel. A
        // silenced or quiet seat must not be loud for that moment, nor anybody during a pause.
        val volumes = mix.volumes(others + mix.special + if (mix.isPaused) seats else emptySet())
        if (volumes == sentVolumes) return
        sentVolumes = volumes
        transport.setVolumes(volumes)
    }

    private fun syncMeter() {
        val isNeeded = isMeterWanted && mic == VoiceMachine.Mic.Live && !isInterrupted
        if (isNeeded == isMetering) return
        isMetering = isNeeded
        meter.reset()
        if (!isNeeded) return transport.setMeter(null)
        transport.setMeter { energy ->
            if (!isMetering) return@setMeter
            val before = meter.value
            meter.hear(energy)
            if (meter.value != before) onChange?.invoke()
        }
    }

    companion object {
        /** 1 is how loud the person sends. Twice that is the most a voice takes without distortion. */
        val volumeRange: ClosedFloatingPointRange<Double> = 0.0..2.0
    }
}
