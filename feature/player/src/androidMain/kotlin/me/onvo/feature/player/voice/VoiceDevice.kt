package me.onvo.feature.player.voice

import android.content.Context
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt
import kotlinx.coroutines.CompletableDeferred
import livekit.org.webrtc.audio.JavaAudioDeviceModule
import me.onvo.play.voice.VoiceIssue

/**
 * The microphone and the output of one media room. It is made by the app and not by LiveKit, to
 * hear when the first sound was really captured, when the microphone is refused, and how loud it is.
 */
internal class VoiceDevice(
    context: Context,
    /** The microphone stopped working. On the main thread. */
    private val onFailure: (VoiceIssue) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())

    @Volatile private var firstSound: CompletableDeferred<Unit>? = null

    @Volatile private var isOpen = false

    /** Loudness from 0 to 1, every 80 ms, on the main thread. */
    @Volatile var meter: ((Double) -> Unit)? = null

    // Only the thread that records touches these.
    private var energy = 0.0
    private var frames = 0

    val module: JavaAudioDeviceModule =
        JavaAudioDeviceModule
            .builder(context)
            // The canceller of WebRTC knows the voices of the others whatever output they take. The
            // ones built into phones are tuned for calls, and many hear nothing of other sound.
            .setUseHardwareAcousticEchoCanceler(false)
            .setUseHardwareNoiseSuppressor(false)
            .setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
            .setAudioAttributes(RoomAudio.playback)
            .setSamplesReadyCallback(::heard)
            .setAudioRecordErrorCallback(
                object : JavaAudioDeviceModule.AudioRecordErrorCallback {
                    override fun onWebRtcAudioRecordInitError(message: String?) = failed()

                    override fun onWebRtcAudioRecordStartError(
                        code: JavaAudioDeviceModule.AudioRecordStartErrorCode?,
                        message: String?,
                    ) = failed()

                    override fun onWebRtcAudioRecordError(message: String?) = failed()
                },
            ).createAudioDeviceModule()

    /** The next sound is the first one of a new capture. */
    fun open(): CompletableDeferred<Unit> {
        val sound = CompletableDeferred<Unit>()
        firstSound = sound
        isOpen = true
        module.setMicrophoneMute(false)
        return sound
    }

    /** Silence from this moment on. Letting go of the microphone itself takes a little longer. */
    fun close() {
        isOpen = false
        firstSound?.cancel()
        firstSound = null
        module.setMicrophoneMute(true)
    }

    fun setSilent(isSilent: Boolean) = module.setSpeakerMute(isSilent)

    fun release() = module.release()

    private fun failed() {
        if (!isOpen) return
        firstSound?.completeExceptionally(MicrophoneRefused())
        main.post { if (isOpen) onFailure(VoiceIssue.MicrophoneBusy) }
    }

    class MicrophoneRefused : Exception()

    /** Called every 10 ms, on the thread that records. Nothing of the sound is kept. */
    private fun heard(samples: JavaAudioDeviceModule.AudioSamples) {
        if (!isOpen) return
        firstSound?.complete(Unit)
        val report = meter
        if (report == null) {
            energy = 0.0
            frames = 0
            return
        }
        val sound = ByteBuffer.wrap(samples.data).order(ByteOrder.nativeOrder()).asShortBuffer()
        val count = sound.remaining()
        while (sound.hasRemaining()) {
            val sample = sound.get() / 32_768.0
            energy += sample * sample
        }
        frames += count / samples.channelCount.coerceAtLeast(1)
        if (frames < samples.sampleRate * REPORT_SECONDS) return
        val loudness = sqrt(energy / (frames * samples.channelCount.coerceAtLeast(1)))
        energy = 0.0
        frames = 0
        main.post { if (meter === report) report(loudness) }
    }

    private companion object {
        const val REPORT_SECONDS = 0.08
    }
}
