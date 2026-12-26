package me.onvo.play.voice

import kotlin.time.Duration

/**
 * The part of voice that makes sound: the media service, the microphone and the device's audio.
 * Everything that touches an SDK or the system is behind it.
 *
 * All calls and all events happen on the thread of the [VoiceDriver], which is the main thread.
 * [connect] and [openMicrophone] may be overtaken by [disconnect] and [closeMicrophone] with the
 * same number. They end soon after that, with any result.
 */
interface VoiceTransport {
    var onEvent: ((VoiceTransportEvent) -> Unit)?

    /** Takes the device's audio for a room, before the first connection. */
    fun startAudio()

    /** Gives it back once the last connection is closed. */
    fun stopAudio()

    /** @throws VoiceException with [VoiceIssue.Signal] or [VoiceIssue.Media]. Anything else counts as `Media`. */
    suspend fun connect(
        connection: Int,
        url: String,
        token: String,
    )

    fun disconnect(connection: Int)

    /**
     * Asks for permission when needed.
     * @throws VoiceException about the microphone. Anything else counts as [VoiceIssue.MicrophoneFailed].
     */
    suspend fun openMicrophone(capture: Int)

    /** The microphone is off when this returns or a moment later, whatever the network does. */
    fun closeMicrophone(capture: Int)

    suspend fun publish(
        capture: Int,
        connection: Int,
        bitrate: Int,
    )

    suspend fun unpublish(connection: Int)

    /** Loudness by seat, 0 to 2, where 1 is as it was sent. A seat that is not listed plays at 1. */
    fun setVolumes(volumes: Map<String, Double>)

    /** Reports the energy of the own microphone every 80 ms while it is open. Null stops it. */
    fun setMeter(report: ((Double) -> Unit)?)
}

sealed interface VoiceTransportEvent {
    /** The media connection broke and is being repaired. */
    data class Reconnecting(
        val connection: Int,
    ) : VoiceTransportEvent

    data class Reconnected(
        val connection: Int,
    ) : VoiceTransportEvent

    data class Disconnected(
        val connection: Int,
        val channelDeleted: Boolean,
    ) : VoiceTransportEvent

    /** Other seats in the channel, and those with an open microphone. */
    data class Roster(
        val connection: Int,
        val listeners: Set<String>,
        val openMics: Set<String>,
    ) : VoiceTransportEvent

    data class Speaking(
        val connection: Int,
        val seats: Set<String>,
    ) : VoiceTransportEvent

    /**
     * A call, an assistant or an alarm has the audio. Nothing is captured before [Resumed], and
     * then only if the microphone was not closed in answer to it.
     */
    data object Interrupted : VoiceTransportEvent

    /** @property asAsked the system gave the audio back by itself, so it is right to go on. */
    data class Resumed(
        val after: Duration,
        val asAsked: Boolean,
    ) : VoiceTransportEvent

    data class MicrophoneLost(
        val issue: VoiceIssue,
    ) : VoiceTransportEvent

    /** Name of the current output, such as the name of a headset. */
    data class Output(
        val name: String?,
    ) : VoiceTransportEvent
}
