package me.onvo.feature.player.voice

import android.content.Context
import io.livekit.android.AudioOptions
import io.livekit.android.ConnectOptions
import io.livekit.android.LiveKit
import io.livekit.android.LiveKitOverrides
import io.livekit.android.RoomOptions
import io.livekit.android.audio.NoAudioHandler
import io.livekit.android.events.DisconnectReason
import io.livekit.android.events.RoomEvent
import io.livekit.android.events.collect
import io.livekit.android.room.participant.AudioTrackPublishOptions
import io.livekit.android.room.participant.Participant
import io.livekit.android.room.track.LocalAudioTrack
import io.livekit.android.room.track.LocalAudioTrackOptions
import io.livekit.android.room.track.RemoteAudioTrack
import io.livekit.android.room.track.Track
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import me.onvo.play.voice.VoiceException
import me.onvo.play.voice.VoiceIssue
import me.onvo.play.voice.VoiceTransportEvent

/**
 * One connection to one audio channel. A new channel always gets a new object, so late news from
 * the old one can not be mistaken for the present. It is used on the main thread.
 */
internal class LiveKitRoom(
    context: Context,
    private val id: Int,
    private var volumes: Map<String, Double>,
    private val scope: CoroutineScope,
    private val report: (VoiceTransportEvent) -> Unit,
    onMicrophoneFailure: (VoiceIssue) -> Unit,
) {
    val device = VoiceDevice(context, onMicrophoneFailure)
    private val room =
        LiveKit.create(
            context,
            RoomOptions(adaptiveStream = false, dynacast = false, audioTrackCaptureDefaults = CAPTURE),
            LiveKitOverrides(
                audioOptions =
                    AudioOptions(
                        // The app looks after the audio of the phone by itself.
                        audioHandler = NoAudioHandler(),
                        audioDeviceModule = device.module,
                        disableCommunicationModeWorkaround = true,
                    ),
            ),
        )
    private val voices = mutableMapOf<String, RemoteAudioTrack>()
    private var microphone: LocalAudioTrack? = null
    private var isClosed = false

    /** The service accepted the grant. A failure after that is about the audio network. */
    private var isJoined = false

    private val eventsJob: Job = scope.launch { room.events.collect(::receive) }

    /** An unreachable service gets a second try. Everything later has its own recovery. */
    suspend fun connect(
        url: String,
        token: String,
    ) {
        var isRetry = false
        while (!isClosed) {
            try {
                room.connect(url, token, ConnectOptions(autoSubscribe = true))
                if (isClosed) break
                return sendRoster()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (isClosed) break
                if (isJoined) throw VoiceException(VoiceIssue.Media)
                if (isRetry) throw VoiceException(VoiceIssue.Signal)
                isRetry = true
            }
        }
        throw CancellationException("The channel was closed")
    }

    /** Returns when the connection and its threads are gone. */
    suspend fun close() {
        if (isClosed) return
        isClosed = true
        eventsJob.cancel()
        device.close()
        voices.clear()
        withContext(NonCancellable + Dispatchers.Default) {
            room.disconnect()
            room.release()
            device.release()
        }
    }

    // Microphone

    /** Continuous mono Opus with redundancy, like the browser player. Returns after the first sound. */
    suspend fun publish(bitrate: Int) {
        val local = room.localParticipant
        val sound = device.open()
        val track = local.createAudioTrack(name = "microphone", options = CAPTURE)
        microphone = track
        try {
            val options =
                AudioTrackPublishOptions(
                    name = "microphone",
                    audioBitrate = bitrate,
                    dtx = false,
                    red = true,
                    source = Track.Source.MICROPHONE,
                )
            if (!local.publishAudioTrack(track, options)) throw VoiceException(VoiceIssue.SendFailed)
            withTimeout(FIRST_SOUND) { sound.await() }
        } catch (error: Exception) {
            if (microphone === track) unpublish()
            throw if (error is TimeoutCancellationException) VoiceException(VoiceIssue.MicrophoneFailed) else error
        }
    }

    fun unpublish() {
        device.close()
        val track = microphone ?: return
        microphone = null
        room.localParticipant.unpublishTrack(track, stopOnUnpublish = true)
        track.dispose()
    }

    // Voices

    fun setVolumes(volumes: Map<String, Double>) {
        val old = this.volumes
        this.volumes = volumes
        for ((seat, voice) in voices) if (old[seat] != volumes[seat]) voice.setVolume(volumes[seat] ?: 1.0)
    }

    // Reports

    private fun receive(event: RoomEvent) {
        if (isClosed) return
        when (event) {
            is RoomEvent.Connected -> isJoined = true
            is RoomEvent.Reconnecting -> report(VoiceTransportEvent.Reconnecting(id))
            is RoomEvent.Reconnected -> {
                report(VoiceTransportEvent.Reconnected(id))
                sendRoster()
            }
            is RoomEvent.Disconnected ->
                // A failure of the first connection has its own answer.
                if (isJoined) report(VoiceTransportEvent.Disconnected(id, event.reason == DisconnectReason.ROOM_DELETED))
            is RoomEvent.ActiveSpeakersChanged ->
                report(VoiceTransportEvent.Speaking(id, event.speakers.mapNotNullTo(mutableSetOf(), ::seat)))
            is RoomEvent.TrackSubscribed -> {
                subscribed(event)
                sendRoster()
            }
            is RoomEvent.TrackUnsubscribed -> {
                val seat = seat(event.participant)
                // The seat may already have a newer track.
                if (voices[seat] === event.track) voices.remove(seat)
                sendRoster()
            }
            is RoomEvent.ParticipantConnected, is RoomEvent.ParticipantDisconnected, is RoomEvent.TrackPublished,
            is RoomEvent.TrackUnpublished, is RoomEvent.TrackMuted, is RoomEvent.TrackUnmuted,
            -> sendRoster()
            else -> Unit
        }
    }

    private fun subscribed(event: RoomEvent.TrackSubscribed) {
        val voice = event.track as? RemoteAudioTrack ?: return
        val seat = seat(event.participant) ?: return
        // A room carries microphones and nothing else.
        if (event.publication.source != Track.Source.MICROPHONE) return voice.setVolume(0.0)
        voices[seat] = voice
        voice.setVolume(volumes[seat] ?: 1.0)
    }

    private fun sendRoster() {
        val others = room.remoteParticipants.values
        val openMics = others.filter { it.isMicrophoneEnabled }
        report(
            VoiceTransportEvent.Roster(
                id,
                listeners = others.mapNotNullTo(mutableSetOf(), ::seat),
                openMics = openMics.mapNotNullTo(mutableSetOf(), ::seat),
            ),
        )
    }

    private fun seat(participant: Participant): String? = participant.identity?.value

    private companion object {
        val CAPTURE = LocalAudioTrackOptions(noiseSuppression = true, echoCancellation = true, autoGainControl = true)
        val FIRST_SOUND = 4.seconds
    }
}
