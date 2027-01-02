package me.onvo.platform.media

import kotlinx.coroutines.flow.StateFlow

/** @property hasFrame a picture of the video is on the surface, so the poster may go. */
data class VideoState(
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val hasFrame: Boolean = false,
    val hasEnded: Boolean = false,
    val hasFailed: Boolean = false,
    val durationMs: Long = 0,
    /** Width divided by height. Null until the video tells. */
    val aspect: Float? = null,
)

/**
 * One video. A device decodes only a few at a time, so give it back with [release] as soon as the
 * video leaves the screen. Call it on the main thread.
 */
interface VideoPlayer {
    val state: StateFlow<VideoState>

    /** Milliseconds into the video, while it plays. */
    val position: StateFlow<Long>

    /** @param url an https address, or a `file:` or `content:` address of a picked video. */
    fun load(
        url: String,
        loops: Boolean = false,
    )

    /** Loads a clipped range `[startMs, endMs]` (for trimmed story previews). */
    fun loadRange(
        url: String,
        startMs: Long = 0L,
        endMs: Long? = null,
        loops: Boolean = false,
    ) = load(url, loops)

    fun play()

    fun pause()

    fun seekTo(positionMs: Long)

    /** Frame-accurate seek for scrubbing trim handles and syncing story playback. */
    fun seekExact(positionMs: Long) = seekTo(positionMs)

    /** Synchronous read of current playhead in milliseconds. */
    fun currentPositionMs(): Long = position.value

    /** Other apps keep playing while a video is muted. With sound, they pause. */
    fun setMuted(isMuted: Boolean)

    /** Where the video is drawn: a `TextureView` on Android. Null takes it away. */
    fun attach(surface: Any?)

    fun release()
}

expect class VideoPlayerFactory() {
    fun create(): VideoPlayer
}
