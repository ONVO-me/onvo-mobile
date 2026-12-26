package me.onvo.platform.media

import android.content.ComponentName
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.ExecutionException
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import me.onvo.platform.AppContextHolder
import me.onvo.platform.music.MusicService

/** Talks to [MusicService]. The connection opens with the first song and closes with [stop]. */
internal class AndroidMusicSession : MusicSession {
    override val state = MutableStateFlow(SessionState())
    override val position = MutableStateFlow(0L)

    private val main = Handler(Looper.getMainLooper())
    private var connection: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private val waiting = ArrayDeque<(MediaController) -> Unit>()

    private val tick =
        object : Runnable {
            override fun run() {
                val controller = controller ?: return
                position.value = controller.currentPosition
                if (controller.isPlaying) main.postDelayed(this, TICK_MS)
            }
        }

    private val listener =
        object : Player.Listener {
            override fun onEvents(
                player: Player,
                events: Player.Events,
            ) = read(player)

            override fun onPlayerError(error: PlaybackException) {
                controller?.let(::read)
            }
        }

    private fun read(player: Player) {
        val hasFailed = player.playerError != null
        state.value =
            SessionState(
                ids = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }.toImmutableList(),
                index = player.currentMediaItemIndex,
                isPlaying = player.isPlaying,
                isBuffering = !hasFailed && player.playWhenReady && player.playbackState == Player.STATE_BUFFERING,
                durationMs = player.duration.takeIf { it != C.TIME_UNSET } ?: 0,
                hasFailed = hasFailed,
            )
        main.removeCallbacks(tick)
        tick.run()
    }

    override fun play(
        tracks: List<SessionTrack>,
        startIndex: Int,
    ) {
        // The capsule shows at once, while the service still starts.
        state.value = SessionState(tracks.map { it.id }.toImmutableList(), startIndex, isBuffering = true)
        position.value = 0
        connect()
        run {
            it.setMediaItems(tracks.map(::item), startIndex, 0)
            it.prepare()
            it.play()
        }
    }

    override fun insert(
        track: SessionTrack,
        index: Int,
    ) = run { it.addMediaItem(index, item(track)) }

    override fun removeAt(index: Int) = run { it.removeMediaItem(index) }

    override fun move(
        from: Int,
        to: Int,
    ) = run { it.moveMediaItem(from, to) }

    override fun skipTo(index: Int) = run {
        it.seekToDefaultPosition(index)
        resume(it)
    }

    override fun toggle() = run { if (it.isPlaying) it.pause() else resume(it) }

    override fun pause() = run { it.pause() }

    override fun next() = run { it.seekToNextMediaItem() }

    override fun previous() = run { it.seekToPrevious() }

    override fun seekTo(positionMs: Long) {
        position.value = positionMs
        run { it.seekTo(positionMs) }
    }

    override fun stop() {
        waiting.clear()
        controller?.run {
            removeListener(listener)
            stop()
            clearMediaItems()
        }
        connection?.let(MediaController::releaseFuture)
        close()
    }

    private fun resume(player: Player) {
        when (player.playbackState) {
            // Also after a failure.
            Player.STATE_IDLE -> player.prepare()
            Player.STATE_ENDED -> player.seekToDefaultPosition()
        }
        player.play()
    }

    /** Runs [action] now, or as soon as the service answers. Without a queue there is nobody to ask. */
    private fun run(action: (MediaController) -> Unit) {
        val controller = controller
        when {
            controller != null -> action(controller)
            connection != null -> waiting += action
        }
    }

    private fun connect() {
        if (connection != null) return
        val context = AppContextHolder.require()
        val token = SessionToken(context, ComponentName(context, MusicService::class.java))
        val opened = MediaController.Builder(context, token).setListener(Ending()).buildAsync()
        connection = opened
        opened.addListener({ if (connection === opened) onConnected(opened) }, ContextCompat.getMainExecutor(context))
    }

    private fun onConnected(opened: ListenableFuture<MediaController>) {
        val ready =
            try {
                opened.get()
            } catch (_: ExecutionException) {
                fail()
                return
            }
        controller = ready
        ready.addListener(listener)
        while (waiting.isNotEmpty()) waiting.removeFirst()(ready)
    }

    private fun fail() {
        val shown = state.value
        waiting.clear()
        close()
        state.value = shown.copy(isPlaying = false, isBuffering = false, hasFailed = true)
    }

    private fun close() {
        main.removeCallbacks(tick)
        connection = null
        controller = null
        state.value = SessionState()
        position.value = 0
    }

    private fun item(track: SessionTrack): MediaItem {
        val uri = Uri.parse(track.source)
        val words =
            MediaMetadata
                .Builder()
                .setTitle(track.title)
                .setArtist(track.artist)
                .setAlbumTitle(track.album)
                .setArtworkUri(track.artworkUrl?.takeIf { it.startsWith("https://") }?.let(Uri::parse))
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .build()
        return MediaItem
            .Builder()
            .setMediaId(track.id)
            .setUri(uri)
            .setRequestMetadata(
                MediaItem.RequestMetadata
                    .Builder()
                    .setMediaUri(uri)
                    .build(),
            ).setMediaMetadata(words)
            .build()
    }

    /** The system ended the service, for example to get memory back. */
    private inner class Ending : MediaController.Listener {
        override fun onDisconnected(controller: MediaController) {
            if (this@AndroidMusicSession.controller === controller) close()
        }
    }

    private companion object {
        const val TICK_MS = 200L
    }
}

actual class MusicSessionFactory {
    actual fun create(): MusicSession = AndroidMusicSession()
}
