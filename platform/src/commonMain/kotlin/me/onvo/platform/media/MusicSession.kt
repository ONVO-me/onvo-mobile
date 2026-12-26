package me.onvo.platform.media

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.StateFlow

/** A song as the system shows it: in the notification, on the lock screen, on a watch. */
data class SessionTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String?,
    val artworkUrl: String?,
    /** An https address. */
    val source: String,
)

data class SessionState(
    /** The queue. Songs are known by their ID here. */
    val ids: ImmutableList<String> = persistentListOf(),
    val index: Int = 0,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val durationMs: Long = 0,
    val hasFailed: Boolean = false,
)

/**
 * Music that goes on when the app is in the background, with the controls of the system. It pauses
 * for calls, for other apps and when the headphones are pulled out. Call it on the main thread.
 */
interface MusicSession {
    val state: StateFlow<SessionState>

    /** Milliseconds into the current song. */
    val position: StateFlow<Long>

    /** Replaces the queue. */
    fun play(
        tracks: List<SessionTrack>,
        startIndex: Int,
    )

    fun insert(
        track: SessionTrack,
        index: Int,
    )

    fun removeAt(index: Int)

    fun move(
        from: Int,
        to: Int,
    )

    fun skipTo(index: Int)

    /** Pauses or goes on. After a failure it tries again. */
    fun toggle()

    fun pause()

    fun next()

    fun previous()

    fun seekTo(positionMs: Long)

    /** Empties the queue and takes the notification away. */
    fun stop()
}

expect class MusicSessionFactory() {
    fun create(): MusicSession
}
