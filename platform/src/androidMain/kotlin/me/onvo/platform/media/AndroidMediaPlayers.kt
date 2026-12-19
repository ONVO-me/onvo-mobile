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
                        cont.resume(Unit) {}
                    } catch (t: Throwable) {
                        cont.cancel(t)
                    }
                }
            }
        }
    }
}

/**
 * Real Android video playback control backed by Media3 ExoPlayer (the same engine as audio).
 * [player] is exposed so an Android rendering surface (a `PlayerView` hosted via `AndroidView`)
 * can attach to it — that surface + the feed/story UI wiring is the remaining feature work; this
 * class makes the control real (load/play/pause/release) instead of a no-op.
 *
 * iOS (AVPlayer) and Desktop (VLCJ) video controls remain stubs, mirroring their audio status.
 */
class AndroidVideoPlayer : VideoPlayer {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var exoPlayer: ExoPlayer? = null

    /** The underlying player, for an Android rendering surface to bind (null until first load). */
    val player: ExoPlayer? get() = exoPlayer

    private fun ensurePlayer(): ExoPlayer = exoPlayer ?: ExoPlayer.Builder(AppContextHolder.require()).build().also { exoPlayer = it }

    override suspend fun load(sourceUrl: String) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            ensurePlayer().apply {
                setMediaItem(MediaItem.fromUri(sourceUrl))
                prepare()
            }
        } else {
            kotlinx.coroutines.suspendCancellableCoroutine<Unit> { cont ->
                mainHandler.post {
                    runCatching {
                        ensurePlayer().apply {
                            setMediaItem(MediaItem.fromUri(sourceUrl))
                            prepare()
                        }
                    }.fold({ cont.resume(Unit) {} }, { cont.cancel(it) })
                }
            }
        }
    }

    override fun play() = onMain { exoPlayer?.play() }

    override fun pause() = onMain { exoPlayer?.pause() }

    override fun setMuted(muted: Boolean) = onMain {
        exoPlayer?.volume = if (muted) 0f else 1f
    }

    override fun platformHandle(): Any? = exoPlayer

    override fun release() = onMain {
        exoPlayer?.release()
        exoPlayer = null
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post { block() }
    }
}

actual class AudioPlayerFactory {
    actual fun create(): AudioPlayer = AndroidAudioPlayer()
}

actual class VideoPlayerFactory {
    actual fun create(): VideoPlayer = AndroidVideoPlayer()
}
