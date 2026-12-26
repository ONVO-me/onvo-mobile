package me.onvo.data.media

import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import me.onvo.domain.media.MusicPlayer
import me.onvo.domain.media.MusicState
import me.onvo.domain.media.Track
import me.onvo.domain.session.SessionScopedCache
import me.onvo.platform.media.MusicSession
import me.onvo.platform.media.SessionState
import me.onvo.platform.media.SessionTrack

/** Knows the songs behind the IDs that the [session] of the system plays. */
class MusicPlayerImpl(
    private val session: MusicSession,
    /** On the main thread, where the player of the system lives. */
    private val scope: CoroutineScope,
) : MusicPlayer,
    SessionScopedCache {
    private var known = emptyMap<String, Track>()

    override val state: StateFlow<MusicState> =
        session.state.map(::read).stateIn(scope, SharingStarted.Eagerly, read(session.state.value))
    override val position: StateFlow<Long> = session.position

    override fun play(
        tracks: List<Track>,
        startIndex: Int,
    ) {
        // Every song once: the queue knows them by their ID.
        val queue = tracks.distinctBy { it.id }
        val first = tracks.getOrNull(startIndex) ?: return
        known = queue.associateBy { it.id }
        session.play(queue.map(::forSession), queue.indexOfFirst { it.id == first.id })
    }

    override fun playNext(track: Track) {
        val now = session.state.value
        val from = now.ids.indexOf(track.id)
        when {
            now.ids.isEmpty() -> play(listOf(track), 0)
            from == now.index -> Unit
            // Taking a song away above the current one moves everything up.
            from >= 0 -> session.move(from, if (from < now.index) now.index else now.index + 1)
            else -> insert(track, now.index + 1)
        }
    }

    override fun add(track: Track) {
        val now = session.state.value
        when {
            now.ids.isEmpty() -> play(listOf(track), 0)
            track.id !in now.ids -> insert(track, now.ids.size)
        }
    }

    override fun remove(trackId: String) {
        val ids = session.state.value.ids
        val index = ids.indexOf(trackId)
        when {
            index < 0 -> Unit
            ids.size == 1 -> stop()
            else -> session.removeAt(index)
        }
    }

    override fun move(
        from: Int,
        to: Int,
    ) {
        val places = session.state.value.ids.indices
        if (from != to && from in places && to in places) session.move(from, to)
    }

    override fun skipTo(index: Int) {
        if (index in session.state.value.ids.indices) session.skipTo(index)
    }

    override fun toggle() = session.toggle()

    override fun pause() = session.pause()

    override fun next() = session.next()

    override fun previous() = session.previous()

    override fun seekTo(positionMs: Long) = session.seekTo(
        positionMs.coerceIn(
            0,
            session.state.value.durationMs
                .coerceAtLeast(0),
        ),
    )

    override fun stop() {
        session.stop()
        known = emptyMap()
    }

    /** The next account does not hear the music of this one. */
    override fun clearSession() {
        scope.launch { stop() }
    }

    private fun insert(
        track: Track,
        index: Int,
    ) {
        known = known + (track.id to track)
        session.insert(forSession(track), index)
    }

    private fun read(now: SessionState): MusicState {
        val queue = now.ids.mapNotNull(known::get).toImmutableList()
        return MusicState(
            queue = queue,
            index = now.index.coerceIn(0, queue.lastIndex.coerceAtLeast(0)),
            isPlaying = now.isPlaying,
            isBuffering = now.isBuffering,
            durationMs = now.durationMs,
            hasFailed = now.hasFailed,
        )
    }

    private fun forSession(track: Track) =
        SessionTrack(track.id, track.title, track.artist, track.album, track.artworkUrl, track.previewUrl)
}
