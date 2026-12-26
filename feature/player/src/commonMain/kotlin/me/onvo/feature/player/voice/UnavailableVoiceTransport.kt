package me.onvo.feature.player.voice

import me.onvo.play.voice.VoiceException
import me.onvo.play.voice.VoiceIssue
import me.onvo.play.voice.VoiceTransport
import me.onvo.play.voice.VoiceTransportEvent

/** For systems without voice, such as the desktop. Rooms work, and voice says that it failed. */
class UnavailableVoiceTransport : VoiceTransport {
    override var onEvent: ((VoiceTransportEvent) -> Unit)? = null

    override fun startAudio() = Unit

    override fun stopAudio() = Unit

    override suspend fun connect(
        connection: Int,
        url: String,
        token: String,
    ): Unit = throw VoiceException(VoiceIssue.Media)

    override fun disconnect(connection: Int) = Unit

    override suspend fun openMicrophone(capture: Int): Unit = throw VoiceException(VoiceIssue.MicrophoneMissing)

    override fun closeMicrophone(capture: Int) = Unit

    override suspend fun publish(
        capture: Int,
        connection: Int,
        bitrate: Int,
    ): Unit = throw VoiceException(VoiceIssue.SendFailed)

    override suspend fun unpublish(connection: Int) = Unit

    override fun setVolumes(volumes: Map<String, Double>) = Unit

    override fun setMeter(report: ((Double) -> Unit)?) = Unit
}
