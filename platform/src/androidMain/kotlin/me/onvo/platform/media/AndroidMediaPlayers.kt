@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package me.onvo.platform.media

import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import me.onvo.platform.AppContextHolder

/**
 * Real Android audio playback backed by Media3 ExoPlayer.
 *
 * Lives on the main thread (ExoPlayer requirement); state/position flows are updated
 * via Media3 listener callbacks + a 250-ms position poll while playing.
 */
class AndroidAudioPlayer : AudioPlayer {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val state = MutableStateFlow(PlaybackState(false, false, 0, 0, null))
    private val position = MutableStateFlow(0L)
    private var exoPlayer: ExoPlayer? = null
    private val positionTick =
        object : Runnable {
            override fun run() {
                val p = exoPlayer ?: return
                position.value = p.currentPosition
                if (p.isPlaying) mainHandler.postDelayed(this, 250)
            }
        }

    private val listener =
        object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                update(state.value.copy(isPlaying = isPlaying))
                if (isPlaying) mainHandler.post(positionTick) else mainHandler.removeCallbacks(positionTick)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val p = exoPlayer ?: return
                update(
                    state.value.copy(
                        isBuffering = playbackState == Player.STATE_BUFFERING,
                        durationMs = p.duration.coerceAtLeast(0L),
                    ),
                )
            }

            override fun onPlayerError(error: PlaybackException) {
                update(state.value.copy(error = error.message))
            }
        }

    private fun update(next: PlaybackState) {
        state.value = next
    }

    private fun ensurePlayer(): ExoPlayer {
        exoPlayer?.let { return it }
        val context = AppContextHolder.require()
        val created = ExoPlayer.Builder(context).build()
        created.addListener(listener)
        exoPlayer = created
        return created
    }

    override suspend fun load(item: AudioItem) = withMainSync {
        val player = ensurePlayer()
        val media =
            MediaItem
                .Builder()
                .setUri(item.sourceUrl)
                .setMediaId(item.id)
                .setMediaMetadata(
                    MediaMetadata
                        .Builder()
                        .setTitle(item.title)
                        .setArtist(item.artist)
                        .setArtworkUri(item.artworkUrl?.let { android.net.Uri.parse(it) })
                        .build(),
                ).build()
        player.setMediaItem(media)
        player.prepare()
        state.value =
            PlaybackState(
                isPlaying = false,
                isBuffering = true,
                durationMs = item.durationMs ?: 0L,
                positionMs = 0L,
                error = null,
            )
        position.value = 0L
    }

    override fun play() = onMain { exoPlayer?.play() }

    override fun pause() = onMain { exoPlayer?.pause() }

    override fun stop() = onMain { exoPlayer?.stop() }

    override suspend fun seekTo(positionMs: Long) = withMainSync {
        exoPlayer?.seekTo(positionMs)
        position.value = positionMs
    }

    override fun release() = onMain {
        mainHandler.removeCallbacks(positionTick)
        exoPlayer?.removeListener(listener)
        exoPlayer?.release()
        exoPlayer = null
    }

    override fun state(): Flow<PlaybackState> = state.asStateFlow()

    override fun position(): Flow<Long> = position.asStateFlow()

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post { block() }
        }
    }

    private suspend fun withMainSync(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            kotlinx.coroutines.suspendCancellableCoroutine<Unit> { cont ->
                mainHandler.post {
                    try {
                        block()
                        if (cont.isActive) cont.resume(Unit) {}
                    } catch (t: Throwable) {
                        if (cont.isActive) cont.cancel(t)
                    }
                }
            }
        }
    }
}

actual class AudioPlayerFactory {
    actual fun create(): AudioPlayer = AndroidAudioPlayer()
}
