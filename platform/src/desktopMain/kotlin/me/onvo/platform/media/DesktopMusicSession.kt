package me.onvo.platform.media

import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** Keeps the queue, but the test bench has no sound. */
internal class DesktopMusicSession : MusicSession {
    override val state = MutableStateFlow(SessionState())
    override val position = MutableStateFlow(0L)

    override fun play(
        tracks: List<SessionTrack>,
        startIndex: Int,
    ) {
        state.value = SessionState(tracks.map { it.id }.toImmutableList(), startIndex, hasFailed = true)
    }

    override fun insert(
        track: SessionTrack,
        index: Int,
    ) = edit { it.add(index, track.id) }

    override fun removeAt(index: Int) = edit { it.removeAt(index) }

    override fun move(
        from: Int,
        to: Int,
    ) = edit { it.add(to, it.removeAt(from)) }

    override fun skipTo(index: Int) = state.update { it.copy(index = index) }

    override fun toggle() = Unit

    override fun pause() = Unit

    override fun next() = state.update { it.copy(index = minOf(it.index + 1, it.ids.lastIndex)) }

    override fun previous() = state.update { it.copy(index = maxOf(it.index - 1, 0)) }

    override fun seekTo(positionMs: Long) {
        position.value = positionMs
    }

    override fun stop() {
        state.value = SessionState()
    }

    private fun edit(change: (MutableList<String>) -> Unit) = state.update {
        it.copy(
            ids =
                it.ids
                    .toMutableList()
                    .apply(change)
                    .toImmutableList(),
        )
    }
}

actual class MusicSessionFactory {
    actual fun create(): MusicSession = DesktopMusicSession()
}
