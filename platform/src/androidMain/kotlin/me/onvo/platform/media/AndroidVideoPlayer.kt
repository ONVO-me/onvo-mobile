package me.onvo.platform.media

import android.os.Handler
import android.os.Looper
import android.view.TextureView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import me.onvo.platform.AppContextHolder

internal class AndroidVideoPlayer : VideoPlayer {
    override val state = MutableStateFlow(VideoState())
    override val position = MutableStateFlow(0L)

    private val main = Handler(Looper.getMainLooper())
    private var player: ExoPlayer? = null
    private var surface: TextureView? = null
    private var isMuted = true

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
                state.update {
                    it.copy(
                        isLoading = playbackState == Player.STATE_BUFFERING,
                        hasEnded = playbackState == Player.STATE_ENDED,
                        durationMs = player?.duration?.takeIf { ms -> ms != C.TIME_UNSET } ?: it.durationMs,
                    )
                }
            }

            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.width > 0 && size.height > 0) {
                    state.update { it.copy(aspect = size.width * size.pixelWidthHeightRatio / size.height) }
                }
            }

            override fun onRenderedFirstFrame() = state.update { it.copy(hasFrame = true) }

            override fun onPlayerError(error: PlaybackException) {
                state.update { it.copy(isPlaying = false, isLoading = false, hasFailed = true) }
            }
        }

    override fun load(
        url: String,
        loops: Boolean,
    ) = loadRange(url, 0L, null, loops)

    override fun loadRange(
        url: String,
        startMs: Long,
        endMs: Long?,
        loops: Boolean,
    ) {
        val player =
            player ?: ExoPlayer.Builder(AppContextHolder.require()).build().also {
                it.addListener(listener)
                player = it
            }
        state.value = VideoState(isLoading = true)
        position.value = 0
        player.repeatMode = if (loops) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        val builder = MediaItem.Builder().setUri(url)
        if (startMs > 0L || endMs != null) {
            val clip = MediaItem.ClippingConfiguration.Builder().setStartPositionMs(startMs.coerceAtLeast(0L))
            if (endMs != null && endMs > startMs) clip.setEndPositionMs(endMs)
            builder.setClippingConfiguration(clip.build())
        }
        player.setMediaItem(builder.build())
        surface?.let(player::setVideoTextureView)
        applySound(player)
        player.prepare()
    }

    override fun play() {
        val player = player ?: return
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
        if (player.playerError != null) {
            state.update { it.copy(hasFailed = false) }
            player.prepare()
        }
        player.play()
    }

    override fun pause() {
        player?.pause()
    }

    override fun seekTo(positionMs: Long) {
        player?.seekTo(positionMs)
        position.value = positionMs
    }

    override fun seekExact(positionMs: Long) {
        val p = player ?: return
        p.setSeekParameters(SeekParameters.EXACT)
        p.seekTo(positionMs)
        position.value = positionMs
    }

    override fun currentPositionMs(): Long = player?.currentPosition?.takeIf { it >= 0L } ?: position.value

    override fun setMuted(isMuted: Boolean) {
        if (this.isMuted == isMuted) return
        this.isMuted = isMuted
        player?.let(::applySound)
    }

    private fun applySound(player: ExoPlayer) {
        val movie =
            AudioAttributes
                .Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build()
        player.volume = if (isMuted) 0f else 1f
        player.setAudioAttributes(movie, !isMuted)
        player.setHandleAudioBecomingNoisy(!isMuted)
    }

    override fun attach(surface: Any?) {
        val view = surface as? TextureView
        val old = this.surface
        this.surface = view
        val player = player ?: return
        if (view != null) player.setVideoTextureView(view) else player.clearVideoTextureView(old)
    }

    override fun release() {
        main.removeCallbacks(tick)
        player?.removeListener(listener)
        player?.release()
        player = null
        surface = null
        state.value = VideoState()
    }

    private companion object {
        const val TICK_MS = 100L
    }
}

actual class VideoPlayerFactory {
    actual fun create(): VideoPlayer = AndroidVideoPlayer()
}
