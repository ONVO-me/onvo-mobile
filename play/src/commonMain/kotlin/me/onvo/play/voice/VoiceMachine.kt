package me.onvo.play.voice

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import me.onvo.play.contract.RoomVoiceAccess

/**
 * The rules of room voice, without sound, clock or network. Events go in, effects come out.
 *
 * Listening starts by itself. The microphone opens only after a tap, and everything that ends it
 * takes effect at once. Every connection and every capture has a number, so an answer that comes
 * too late is recognized and dropped.
 */
class VoiceMachine {
    sealed interface Link {
        data object Off : Link

        data object Connecting : Link

        data object Connected : Link

        data object Reconnecting : Link

        /** The room moved its voice to a new channel. The microphone choice is kept. */
        data object Rotating : Link

        data class Failed(
            val issue: VoiceIssue,
        ) : Link
    }

    enum class Mic { Off, Opening, Live }

    internal sealed interface Event {
        data class Seat(
            val seat: VoiceSeat?,
        ) : Event

        data object ToggleMic : Event

        /** Opens the microphone, and changes nothing when it is already open or opening. */
        data object OpenMic : Event

        data object CloseMic : Event

        data object Retry : Event

        data class Online(
            val isOnline: Boolean,
        ) : Event

        data class Granted(
            val connection: Int,
            val access: RoomVoiceAccess,
        ) : Event

        data class Connected(
            val connection: Int,
        ) : Event

        data class ConnectFailed(
            val connection: Int,
            val issue: VoiceIssue,
        ) : Event

        data class Reconnecting(
            val connection: Int,
        ) : Event

        data class Disconnected(
            val connection: Int,
            val channelDeleted: Boolean,
        ) : Event

        data class RotationExpired(
            val connection: Int,
        ) : Event

        data class WishExpired(
            val wish: Int,
        ) : Event

        data class Captured(
            val capture: Int,
        ) : Event

        data class CaptureFailed(
            val capture: Int,
            val issue: VoiceIssue,
        ) : Event

        data class Published(
            val connection: Int,
            val capture: Int,
        ) : Event

        data class PublishFailed(
            val connection: Int,
            val capture: Int,
        ) : Event

        data object Interrupted : Event

        data class Resumed(
            val after: Duration,
            val asAsked: Boolean,
        ) : Event

        data class MicrophoneLost(
            val issue: VoiceIssue,
        ) : Event
    }

    internal sealed interface Effect {
        data class RequestAccess(
            val connection: Int,
        ) : Effect

        data class Connect(
            val connection: Int,
            val url: String,
            val token: String,
        ) : Effect

        data class Disconnect(
            val connection: Int,
        ) : Effect

        data class StartRotationTimer(
            val connection: Int,
        ) : Effect

        data class StartWishTimer(
            val wish: Int,
        ) : Effect

        data class OpenMicrophone(
            val capture: Int,
        ) : Effect

        data class CloseMicrophone(
            val capture: Int,
        ) : Effect

        data class Publish(
            val connection: Int,
            val capture: Int,
            val bitrate: Int,
        ) : Effect

        data class Unpublish(
            val connection: Int,
        ) : Effect
    }

    private data class Connection(
        val id: Int,
        val seat: VoiceSeat,
        val state: Link = Link.Connecting,
        val access: RoomVoiceAccess? = null,
        /** The capture that was handed to the publisher, and whether it arrived. */
        val outgoing: Int? = null,
        val isPublished: Boolean = false,
    ) {
        val hasFailed get() = state is Link.Failed

        fun withoutCapture() = copy(outgoing = null, isPublished = false)
    }

    /** One wish to speak, from the tap to its end. It outlives a change of the channel. */
    private data class Capture(
        val id: Int,
        val isRequested: Boolean = false,
        val isOpen: Boolean = false,
    )

    internal var micIssue: VoiceIssue? = null
        private set
    internal var isInterrupted = false
        private set
    private var seat: VoiceSeat? = null
    private var connection: Connection? = null
    private var capture: Capture? = null

    /** The microphone was on when the room lost its connection. It opens again with the room. */
    private var wish: Int? = null
    private var isOnline = true
    private var lastID = 0
    private var effects = mutableListOf<Effect>()

    // Reading

    internal val link: Link
        get() {
            val seat = seat ?: return Link.Off
            if (!seat.isConnected) return Link.Reconnecting
            return connection?.state ?: Link.Off
        }

    internal val mic: Mic
        get() {
            val capture = capture ?: return if (wish == null) Mic.Off else Mic.Opening
            val current = connection ?: return Mic.Opening
            val isLive = current.state == Link.Connected && current.isPublished && current.outgoing == capture.id
            return if (isLive) Mic.Live else Mic.Opening
        }

    internal val canSpeak: Boolean get() = seat?.maySpeak == true

    /**
     * The device's audio is needed. It is held while the room reconnects or the phone is offline:
     * without it the system would stop the app in the background, and the room would be lost.
     */
    internal val needsAudio: Boolean
        get() {
            if (seat == null) return false
            val state = connection?.state
            return state !is Link.Failed || state.issue == VoiceIssue.Offline
        }

    /** Asked before the device opens: the tap may already be taken back. */
    internal fun mayOpen(capture: Int) = this.capture?.id == capture && canSpeak

    /** Asked when the turn of a publication comes: much can have happened while it waited. */
    internal fun mayPublish(
        connection: Int,
        capture: Int,
    ) = this.connection?.id == connection && mayOpen(capture)

    // Events

    internal fun handle(event: Event): List<Effect> {
        effects = mutableListOf()
        when (event) {
            is Event.Seat -> follow(event.seat)
            Event.ToggleMic -> if (capture != null || wish != null) closeMic() else openMic()
            Event.OpenMic -> if (capture == null && wish == null) openMic()
            Event.CloseMic -> closeMic()
            Event.Retry -> retry()
            is Event.Online -> {
                isOnline = event.isOnline
                if (isOnline) retry()
            }

            is Event.Granted -> receive(event.access, event.connection)
            is Event.Connected -> connected(event.connection)
            is Event.ConnectFailed -> fail(event.connection, event.issue)
            is Event.Reconnecting ->
                change(event.connection) { if (it.state == Link.Connected) it.copy(state = Link.Reconnecting) else it }
            is Event.Disconnected -> lose(event.connection, event.channelDeleted)
            is Event.RotationExpired -> if (connection?.state == Link.Rotating) fail(event.connection, VoiceIssue.Ended)
            is Event.WishExpired -> if (wish == event.wish) failMicrophone(VoiceIssue.MicrophoneInterrupted)

            is Event.Captured -> captured(event.capture)
            is Event.CaptureFailed -> if (capture?.id == event.capture) failMicrophone(event.issue)
            is Event.Published ->
                if (capture?.id == event.capture) change(event.connection) { it.copy(isPublished = true) }
            is Event.PublishFailed -> publishFailed(event.connection, event.capture)

            Event.Interrupted -> {
                isInterrupted = true
                if (wish != null) failMicrophone(VoiceIssue.MicrophoneInterrupted)
            }
            is Event.Resumed -> {
                isInterrupted = false
                val isOver = !event.asAsked || event.after > InterruptionPatience
                if (capture != null && isOver) failMicrophone(VoiceIssue.MicrophoneInterrupted)
            }
            is Event.MicrophoneLost -> if (capture != null) failMicrophone(event.issue)
        }
        // The end of an interruption is only told to those who hold the audio.
        if (!needsAudio) isInterrupted = false
        return effects
    }

    private inline fun change(
        id: Int,
        edit: (Connection) -> Connection,
    ) {
        connection?.let { if (it.id == id) connection = edit(it) }
    }

    // Following the room

    private fun follow(next: VoiceSeat?) {
        val previous = seat
        seat = next
        if (next == null || !next.isConnected) return pause(isSameSeat = next != null && previous?.isSame(next) == true)
        val isNewSeat = previous != null && !next.isSame(previous)
        val channel = connection?.seat?.channel ?: previous?.channel
        if (isNewSeat || !next.maySpeak || (channel != null && channel != next.channel)) release()
        // A failed attempt stays failed through changes of the roster. Only a new channel, a tap
        // or the return of the network starts another one.
        val current = connection
        if (current != null && current.seat.isSame(next) && current.seat.revision == next.revision) return
        connect()
    }

    /** Without the room there is no voice. In the same seat a microphone that was on comes back. */
    private fun pause(isSameSeat: Boolean) {
        val kept = wish
        val wasAsked = capture != null
        release()
        disconnect()
        micIssue = null
        if (!isSameSeat) return
        if (kept != null) {
            wish = kept
        } else if (wasAsked) {
            lastID += 1
            wish = lastID
            effects += Effect.StartWishTimer(lastID)
        }
    }

    // Connection

    private fun connect() {
        val seat = seat ?: return
        if (!seat.isConnected) return
        disconnect()
        micIssue = null
        lastID += 1
        connection = Connection(lastID, seat)
        effects += Effect.RequestAccess(lastID)
    }

    private fun disconnect() {
        val old = connection ?: return
        connection = null
        if (!old.hasFailed) effects += Effect.Disconnect(old.id)
    }

    private fun retry() {
        if (connection?.hasFailed == true) connect()
    }

    private fun receive(
        access: RoomVoiceAccess,
        id: Int,
    ) {
        val current = connection ?: return
        if (current.id != id) return
        if (access.revision != current.seat.revision) return fail(id, VoiceIssue.Access)
        connection = current.copy(access = access)
        effects += Effect.Connect(id, access.url, access.token)
    }

    private fun connected(id: Int) {
        val current = connection ?: return
        // A repair can be reported as finished after its connection was given up.
        if (current.id != id || (current.state != Link.Connecting && current.state != Link.Reconnecting)) return
        connection = current.copy(state = Link.Connected)
        if (wish != null) ask()
        speak()
    }

    private fun lose(
        id: Int,
        channelDeleted: Boolean,
    ) {
        val current = connection ?: return
        if (current.id != id) return
        // A moderator's action can close the channel just before the room announces the next one.
        // Wait for that, and open nothing new meanwhile.
        if (channelDeleted && (current.state == Link.Connected || current.state == Link.Reconnecting)) {
            connection = current.withoutCapture().copy(state = Link.Rotating)
            effects += Effect.StartRotationTimer(id)
        } else if (current.state != Link.Rotating) {
            fail(id, VoiceIssue.Ended)
        }
    }

    private fun fail(
        id: Int,
        issue: VoiceIssue,
    ) {
        val current = connection ?: return
        if (current.id != id) return
        // Without a network nothing else can be expected, and the wish has its own end.
        val kept = if (isOnline) null else wish
        release()
        wish = kept
        disconnect()
        connection = current.withoutCapture().copy(state = Link.Failed(if (isOnline) issue else VoiceIssue.Offline))
    }

    // Microphone

    private fun openMic() {
        if (!canSpeak) return
        micIssue = null
        ask()
        retry()
        speak()
    }

    private fun closeMic() {
        release()
        micIssue = null
    }

    private fun ask() {
        wish = null
        lastID += 1
        capture = Capture(lastID)
    }

    /**
     * Opens or publishes the microphone as soon as there is a connection to carry it. The system's
     * question for permission therefore only appears when an answer is of use.
     */
    private fun speak() {
        val capture = capture ?: return
        val current = connection ?: return
        if (current.state != Link.Connected || !canSpeak) return
        val access = current.access
        if (access == null || !access.publish) return failMicrophone(VoiceIssue.ListenOnly)
        if (capture.isOpen) {
            if (current.outgoing != null) return
            connection = current.copy(outgoing = capture.id)
            effects += Effect.Publish(current.id, capture.id, bitrate(access.audioBitrate))
        } else if (!capture.isRequested) {
            this.capture = capture.copy(isRequested = true)
            effects += Effect.OpenMicrophone(capture.id)
        }
    }

    private fun captured(id: Int) {
        val current = capture
        if (current?.id != id) {
            effects += Effect.CloseMicrophone(id)
            return
        }
        capture = current.copy(isOpen = true)
        speak()
    }

    private fun publishFailed(
        connectionID: Int,
        captureID: Int,
    ) {
        val current = connection ?: return
        // During a rotation the old channel is gone and the capture waits for the next one.
        if (current.id != connectionID || capture?.id != captureID || current.state == Link.Rotating) return
        failMicrophone(VoiceIssue.SendFailed)
    }

    /** Closes the device first and never waits for a server. */
    private fun release() {
        wish = null
        val old = capture ?: return
        capture = null
        effects += Effect.CloseMicrophone(old.id)
        val current = connection ?: return
        if (current.outgoing == null) return
        connection = current.withoutCapture()
        effects += Effect.Unpublish(current.id)
    }

    private fun failMicrophone(issue: VoiceIssue) {
        release()
        micIssue = issue
    }

    companion object {
        /** How long a deleted channel may wait for the room to announce the next one. */
        internal val RotationPatience = 1200.milliseconds

        /**
         * How long the room may be away before a microphone that was on stays off. Walking out of
         * the Wi-Fi takes less, and somebody with the phone in a pocket would talk to nobody.
         */
        internal val WishPatience = 15.seconds

        /**
         * After an assistant or an alarm people go on talking. After a real call they may have
         * forgotten that the room was listening.
         */
        internal val InterruptionPatience = 30.seconds

        private const val DefaultBitrate = 40_000

        private fun bitrate(granted: Int?) = granted?.takeIf { it in 16_000..128_000 } ?: DefaultBitrate
    }
}
