package me.onvo.feature.compose.story

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import me.onvo.platform.media.VideoPlayer
import me.onvo.platform.media.VideoPlayerFactory

/** A local video in the story composer and its chosen `[start, end]` trim range in seconds. */
@Immutable
data class StoryClipDraft(
    val file: String,
    val width: Int,
    val height: Int,
    val duration: Double,
    val start: Double = 0.0,
    val end: Double = duration,
) {
    val length: Double get() = (end - start).coerceAtLeast(0.0)
    val isCut: Boolean get() = start > 0.05 || end < duration - 0.05

    companion object {
        const val SHORTEST = 1.0
    }
}

/** Loops the selected trim range of a story video inside the composer preview. */
@Stable
internal class StoryClipLoop {
    val player: VideoPlayer = VideoPlayerFactory().create()

    private var shown: StoryClipDraft? = null
    private var isInFront = true

    private val muted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = muted.asStateFlow()

    fun setActive(active: Boolean) {
        if (isInFront == active) return
        isInFront = active
        if (active && shown != null) player.play() else player.pause()
    }

    fun toggleMuted() {
        val next = !muted.value
        muted.value = next
        player.setMuted(next)
    }

    fun show(clip: StoryClipDraft?) {
        if (clip == shown) return
        shown = clip
        if (clip == null) {
            player.pause()
            return
        }
        val url = if (clip.file.startsWith("file:") || clip.file.startsWith("content:")) clip.file else "file://${clip.file}"
        val startMs = (clip.start * 1000.0).toLong().coerceAtLeast(0L)
        val endMs = if (clip.end < clip.duration - 0.05) (clip.end * 1000.0).toLong().coerceAtLeast(startMs + 500L) else null
        player.setMuted(muted.value)
        player.loadRange(url, startMs = startMs, endMs = endMs, loops = true)
        if (isInFront) player.play()
    }

    /** Freezes on one exact frame while a trim handle is dragged. */
    fun look(seconds: Double) {
        player.pause()
        player.seekExact((seconds * 1000.0).toLong().coerceAtLeast(0L))
    }

    fun restart() {
        val clip = shown ?: return
        player.seekExact((clip.start * 1000.0).toLong().coerceAtLeast(0L))
        if (isInFront) player.play()
    }

    fun release() {
        shown = null
        player.release()
    }
}
