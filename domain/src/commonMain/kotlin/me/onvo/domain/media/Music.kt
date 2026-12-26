package me.onvo.domain.media

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.StateFlow

/** A song with something to play. */
data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val artworkUrl: String? = null,
    /** What plays here: a part of about half a minute. */
    val previewUrl: String,
    /** The length of the whole song. */
    val fullDurationMs: Long? = null,
    /** Opens the whole song at the music service. */
    val url: String? = null,
)

/** Null when the music service offers no preview of the song. */
val CatalogItem.track: Track?
    get() =
        previewUrl?.takeIf { kind == CatalogKind.Song && it.startsWith("https://") }?.let {
            Track(id, title, artist.orEmpty(), album, picture, it, durationMs, url)
        }

data class MusicState(
    val queue: ImmutableList<Track> = persistentListOf(),
    val index: Int = 0,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val durationMs: Long = 0,
    /** The current track could not be played. */
    val hasFailed: Boolean = false,
) {
    val current: Track? get() = queue.getOrNull(index)
    val hasNext: Boolean get() = index < queue.lastIndex
    val hasPrevious: Boolean get() = index > 0
}

/**
 * The one music player of the app. It goes on in the background and shows in the notification
 * and on the lock screen. Other sound, a call or a game pauses it.
 */
interface MusicPlayer {
    val state: StateFlow<MusicState>

    /** Milliseconds into the current track. A flow of its own, because it changes all the time. */
    val position: StateFlow<Long>

    /** Replaces the queue. */
    fun play(
        tracks: List<Track>,
        startIndex: Int = 0,
    )

    /** Right after the current track. A track that already waits moves there. */
    fun playNext(track: Track)

    /** At the end of the queue. */
    fun add(track: Track)

    fun remove(trackId: String)

    fun move(
        from: Int,
        to: Int,
    )

    fun skipTo(index: Int)

    fun toggle()

    fun pause()

    fun next()

    /** Back to the start of the track, or to the one before when it only just began. */
    fun previous()

    fun seekTo(positionMs: Long)

    /** Ends the music and empties the queue. */
    fun stop()
}
