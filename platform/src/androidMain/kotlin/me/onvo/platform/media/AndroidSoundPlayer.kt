package me.onvo.platform.media

import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import me.onvo.platform.AppContextHolder

internal class AndroidSoundPlayer : SoundPlayer {
    override val state = MutableStateFlow(SoundState())
    override val position = MutableStateFlow(0L)

    private val main = Handler(Looper.getMainLooper())
    private var player: ExoPlayer? = null

    private val tick =
        object : Runnable {
            override fun run() {
                val player = player ?: return
                position.value = player.currentPosition
                if (player.isPlaying) main.postDelayed(this, TICK_MS)
            }
        }

    private val listener =
        object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                state.update { it.copy(isPlaying = isPlaying) }
                main.removeCallbacks(tick)
                tick.run()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val player = player ?: return
                state.update {
                    it.copy(
                        isLoading = playbackState == Player.STATE_BUFFERING,
                        durationMs = player.duration.takeIf { ms -> ms != C.TIME_UNSET } ?: it.durationMs,
                    )
                }
                if (playbackState == Player.STATE_ENDED) {
                    // Ready to start over, and the other sound of the phone may go on.
                    player.pause()
                    player.seekTo(0)
                    position.value = 0
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                state.update { SoundState(id = it.id, hasFailed = true) }
                release()
            }
        }

    override fun toggle(
        id: String,
        source: String,
    ) {
        val current = player
        if (current != null && state.value.id == id) {
            if (current.playWhenReady) current.pause() else current.play()
            return
        }
        release()
        position.value = 0
        state.value = SoundState(id = id, isLoading = true)
        player =
            ExoPlayer
                .Builder(AppContextHolder.require())
                // The player asks for the audio focus and gives it back by itself.
                .setAudioAttributes(attributes, true)
                .setHandleAudioBecomingNoisy(true)
                .build()
                .apply {
                    addListener(listener)
                    setMediaItem(MediaItem.fromUri(uri(source)))
                    prepare()
                    play()
                }
    }

    override fun pause() {
        player?.pause()
    }

    override fun seekTo(positionMs: Long) {
        player?.seekTo(positionMs)
        position.value = positionMs
    }

    override fun stop() {
        release()
        state.value = SoundState()
        position.value = 0
    }

    private fun release() {
        main.removeCallbacks(tick)
        player?.removeListener(listener)
        player?.release()
        player = null
    }

    private fun uri(source: String): Uri = if (source.startsWith("https://")) Uri.parse(source) else Uri.fromFile(File(source))

    private companion object {
        const val TICK_MS = 50L
        val attributes: AudioAttributes =
            AudioAttributes
                .Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build()
    }
}

actual class SoundPlayerFactory {
    actual fun create(): SoundPlayer = AndroidSoundPlayer()
}
