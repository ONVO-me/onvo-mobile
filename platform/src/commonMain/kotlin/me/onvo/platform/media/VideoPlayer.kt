package me.onvo.platform.media

/**
 * Video playback abstraction (control + opaque platform player handle for `:ui` surface binding).
 * - Android: Media3 ExoPlayer
 * - iOS: AVPlayer (with lifecycle auto-pause on app resign-active)
 * - Desktop: no-op
 */
interface VideoPlayer {
    suspend fun load(sourceUrl: String)

    fun play()

    fun pause()

    fun release()

    fun setMuted(muted: Boolean) = Unit

    /** Opaque underlying native player (`AVPlayer` on iOS, `ExoPlayer` on Android) for surface binding. */
    fun platformHandle(): Any? = null
}

expect class VideoPlayerFactory() {
    fun create(): VideoPlayer
}
