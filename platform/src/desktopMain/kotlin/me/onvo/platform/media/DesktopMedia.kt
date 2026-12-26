package me.onvo.platform.media

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Desktop audio playback. Currently a transparent stub — see TODO below.
 *
 * Why this is still a stub:
 *  - Android uses Media3 ExoPlayer; iOS uses AVPlayer. Both ship with the
 *    platform SDK. JDK has no equivalent — playing MP3/AAC/Opus (the codecs
 *    YouTube Music returns) requires one of:
 *      a) JavaFX `javafx.scene.media.MediaPlayer` — not on `compose.desktop.currentOs`'s
 *         classpath by default. Adding it means a new dependency (`org.openjfx:javafx-media`
 *         + the platform classifier) which needs user approval per the task brief.
 *      b) VLCJ (`uk.co.caprica:vlcj`) — also new + requires a VLC binary at runtime.
 *      c) `javax.sound.sampled` is in the JDK but only decodes PCM (WAV/AU/AIFF);
 *         MP3/AAC need an SPI like JLayer or aac-decoder. Same approval gate.
 *  - The current `YouTubeMusicMetadataProvider.getTrack()` is also deferred,
 *    so `MediaTrack.streamUrl` is currently a YouTube watch URL (HTML page),
 *    not a direct audio URL. Wiring a real player here without also resolving
 *    the stream URL would buy us nothing on Desktop.
 *
 * TODO(desktop-audio): when the user approves a media dep, replace the no-ops:
 *  1. `load` → instantiate `javafx.scene.media.MediaPlayer(Media(item.sourceUrl))`,
 *     hook `setOnReady`, `setOnEndOfMedia`, `setOnError` to update [state].
 *  2. `play / pause / stop / seekTo` → forward to the JavaFX MediaPlayer.
 *  3. Drive [pos] from a `Timeline` updating every 250 ms while playing
 *     (mirrors Android's `positionTick` cadence in AndroidMediaPlayers.kt).
 *  4. `setOnEndOfMedia` → flip `isPlaying=false` AND set `positionMs >= durationMs`
 *     so the auto-advance observer in LocalAudioMusicRepository fires.
 *
 * Until then the stub emits a non-buffering, non-playing state so the music
 * UI doesn't sit in a permanent loading spinner on Desktop.
 */
class DesktopAudioPlayer : AudioPlayer {
    private val state = MutableStateFlow(PlaybackState(false, false, 0, 0, null))
    private val pos = MutableStateFlow(0L)

    override suspend fun load(item: AudioItem) {
        // Reset to a stable "not playing, no buffer, zero duration" state so
        // the UI knows there's nothing to wait on.
        state.value =
            PlaybackState(
                isPlaying = false,
                isBuffering = false,
                durationMs = item.durationMs ?: 0L,
                positionMs = 0L,
                error = "Desktop audio playback not implemented (TODO desktop-audio)",
            )
        pos.value = 0L
    }

    override fun play() = Unit

    override fun pause() = Unit

    override fun stop() {
        state.value = state.value.copy(isPlaying = false, positionMs = 0L)
        pos.value = 0L
    }

    override suspend fun seekTo(positionMs: Long) {
        pos.value = positionMs
    }

    override fun release() = Unit

    override fun state(): Flow<PlaybackState> = state.asStateFlow()

    override fun position(): Flow<Long> = pos.asStateFlow()
}

/** The desktop is our test bench and shows the poster only. */
internal class DesktopVideoPlayer : VideoPlayer {
    override val state = MutableStateFlow(VideoState())
    override val position = MutableStateFlow(0L)

    override fun load(
        url: String,
        loops: Boolean,
    ) = Unit

    override fun play() = Unit

    override fun pause() = Unit

    override fun seekTo(positionMs: Long) = Unit

    override fun setMuted(isMuted: Boolean) = Unit

    override fun attach(surface: Any?) = Unit

    override fun release() = Unit
}

actual class AudioPlayerFactory {
    actual fun create(): AudioPlayer = DesktopAudioPlayer()
}

actual class VideoPlayerFactory {
    actual fun create(): VideoPlayer = DesktopVideoPlayer()
}
