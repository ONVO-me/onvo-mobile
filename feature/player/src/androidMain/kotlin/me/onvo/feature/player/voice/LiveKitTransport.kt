package me.onvo.feature.player.voice

import android.content.Context
import android.content.pm.PackageManager
import io.livekit.android.LiveKit
import io.livekit.android.util.LoggingLevel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.core.text.Strings
import me.onvo.play.voice.VoiceException
import me.onvo.play.voice.VoiceIssue
import me.onvo.play.voice.VoiceTransport
import me.onvo.play.voice.VoiceTransportEvent

/** Asks for the microphone where the player is, once. */
fun interface MicrophonePermission {
    suspend fun request(): Boolean
}

/**
 * Room voice through LiveKit. It owns one microphone, the media rooms and the order in which they
 * and the audio of the phone come and go.
 *
 * @param scope of the running game, on the main thread.
 * @param farewells outlives it, so that connections can still be closed.
 */
internal class LiveKitTransport(
    private val context: Context,
    private val scope: CoroutineScope,
    private val farewells: CoroutineScope,
    private val permission: MicrophonePermission,
) : VoiceTransport {
    override var onEvent: ((VoiceTransportEvent) -> Unit)? = null

    private val audio = RoomAudio(context, scope, ::receive)

    /** The connection that is wanted now, also while its room does not exist yet. */
    private var current: Int? = null
    private val rooms = mutableMapOf<Int, LiveKitRoom>()

    /** The capture that may use the microphone. */
    private var capture: Int? = null
    private var volumes: Map<String, Double> = emptyMap()
    private var meter: ((Double) -> Unit)? = null
    private var isActive = false

    /** The last room that is closing. The audio can only be released after it. */
    private var closing: Job? = null

    // Audio

    override fun startAudio() {
        isActive = true
        audio.start()
    }

    override fun stopAudio() {
        isActive = false
        val closing = closing
        farewells.launch {
            closing?.join()
            if (!isActive) audio.stop()
        }
    }

    private fun receive(event: RoomAudio.Event) {
        if (!isActive) return
        when (event) {
            RoomAudio.Event.Interrupted -> {
                rooms.values.forEach { it.device.setSilent(true) }
                onEvent?.invoke(VoiceTransportEvent.Interrupted)
            }
            is RoomAudio.Event.Resumed -> {
                // First the decision about the microphone, then the sound: after a long call it
                // must not open even for a moment.
                onEvent?.invoke(VoiceTransportEvent.Resumed(event.after, asAsked = true))
                rooms.values.forEach { it.device.setSilent(false) }
            }
            is RoomAudio.Event.Output -> {
                val name =
                    event.output.name ?: Strings.text(
                        when (event.output.route) {
                            AudioRoute.Bluetooth -> "android.voice.bluetooth"
                            AudioRoute.Headphones -> "android.voice.headphones"
                            AudioRoute.Speaker -> "android.voice.speaker"
                        },
                    )
                onEvent?.invoke(VoiceTransportEvent.Output(name))
            }
        }
    }

    // Rooms

    override suspend fun connect(
        connection: Int,
        url: String,
        token: String,
    ) {
        current = connection
        // Loads the native library the first time, which takes a moment.
        withContext(Dispatchers.Default) {
            // Its details name servers and seats.
            LiveKit.loggingLevel = LoggingLevel.OFF
            LiveKit.init(context)
        }
        if (current != connection) throw CancellationException("Another channel came first")
        val room =
            LiveKitRoom(
                context = context,
                id = connection,
                volumes = volumes,
                scope = scope,
                report = { if (current == connection) onEvent?.invoke(it) },
                onMicrophoneFailure = {
                    if (current == connection && capture != null) onEvent?.invoke(VoiceTransportEvent.MicrophoneLost(it))
                },
            )
        room.device.setSilent(audio.isInterrupted)
        room.device.meter = meter
        rooms[connection] = room
        try {
            room.connect(url, token)
        } catch (error: Throwable) {
            if (rooms[connection] === room) rooms.remove(connection)
            farewells.launch { room.close() }
            throw error
        }
    }

    override fun disconnect(connection: Int) {
        if (current == connection) current = null
        val room = rooms.remove(connection) ?: return
        volumes = emptyMap()
        val before = closing
        closing =
            farewells.launch {
                room.close()
                before?.join()
            }
    }

    override fun setVolumes(volumes: Map<String, Double>) {
        this.volumes = volumes
        rooms.values.forEach { it.setVolumes(volumes) }
    }

    // Microphone

    override suspend fun openMicrophone(capture: Int) {
        this.capture = capture
        try {
            if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)) {
                throw VoiceException(VoiceIssue.MicrophoneMissing)
            }
            if (!permission.request()) throw VoiceException(VoiceIssue.MicrophoneDenied)
            if (this.capture != capture) throw CancellationException("The microphone was closed")
            if (audio.isInterrupted) throw VoiceException(VoiceIssue.MicrophoneBusy)
            audio.setSpeaking(true)
        } catch (error: Exception) {
            closeMicrophone(capture)
            throw error
        }
    }

    override fun closeMicrophone(capture: Int) {
        if (this.capture != capture) return
        this.capture = null
        rooms.values.forEach { it.unpublish() }
        audio.setSpeaking(false)
    }

    override suspend fun publish(
        capture: Int,
        connection: Int,
        bitrate: Int,
    ) {
        val room = rooms[connection]
        if (room == null || this.capture != capture) throw CancellationException("The microphone was closed")
        room.publish(bitrate)
    }

    override suspend fun unpublish(connection: Int) {
        rooms[connection]?.unpublish()
    }

    override fun setMeter(report: ((Double) -> Unit)?) {
        meter = report
        rooms.values.forEach { it.device.meter = report }
    }
}
