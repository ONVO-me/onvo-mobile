package me.onvo.platform.media

import kotlinx.coroutines.flow.StateFlow

/** What the [SoundPlayer] does. [id] is the sound that was started last. */
data class SoundState(
    val id: String? = null,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val durationMs: Long = 0,
    val hasFailed: Boolean = false,
)

/**
 * Plays one short sound at a time: a voice note, the preview of a song. Starting another one ends
 * the first. It pauses for calls and for other apps, and other sound of the app pauses for it.
 * It stops with the screen, so it needs no notification. Call it on the main thread.
 */
interface SoundPlayer {
    val state: StateFlow<SoundState>

    /** Milliseconds into the sound, while it plays. */
    val position: StateFlow<Long>

    /**
     * Plays, pauses or goes on. [id] is any name that is unique on the screen.
     * [source] is an https address or the path of a file.
     */
    fun toggle(
        id: String,
        source: String,
    )

    fun pause()

    fun seekTo(positionMs: Long)

    /** Ends the sound and gives the decoder back. */
    fun stop()
}

expect class SoundPlayerFactory() {
    fun create(): SoundPlayer
}
