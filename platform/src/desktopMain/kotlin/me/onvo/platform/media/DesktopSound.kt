package me.onvo.platform.media

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** The JDK has no decoder for MP3 or AAC, so sound on the desktop says that it cannot play. */
private class SilentSoundPlayer : SoundPlayer {
    override val state = MutableStateFlow(SoundState())
    override val position: StateFlow<Long> = MutableStateFlow(0L)

    override fun toggle(
        id: String,
        source: String,
    ) {
        state.value = SoundState(id = id, hasFailed = true)
    }

    override fun pause() = Unit

    override fun seekTo(positionMs: Long) = Unit

    override fun stop() {
        state.value = SoundState()
    }
}

private class NoVoiceCapture : VoiceCapture {
    override val level: StateFlow<Float> = MutableStateFlow(0f)
    override val elapsedMs: StateFlow<Long> = MutableStateFlow(0L)

    override suspend fun start() = false

    override suspend fun stop(): VoiceFile? = null

    override fun cancel() = Unit
}

actual class SoundPlayerFactory {
    actual fun create(): SoundPlayer = SilentSoundPlayer()
}

actual class VoiceCaptureFactory {
    actual fun create(): VoiceCapture = NoVoiceCapture()
}
