package me.onvo.design.media

import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/** Decides which video of the app plays. It is never more than one. Used on the main thread. */
@Stable
class VideoStage {
    private val visible = mutableStateListOf<Any>()
    private var holds by mutableIntStateOf(0)

    /** What a tap on the speaker chose, for every video that follows. */
    var isMuted by mutableStateOf(true)

    /** The video that came into view first plays until it leaves. */
    internal val current: Any? by derivedStateOf { if (holds > 0) null else visible.firstOrNull() }

    internal fun enter(video: Any) {
        if (video !in visible) visible.add(video)
    }

    internal fun leave(video: Any) {
        visible.remove(video)
    }

    /** Stops the videos of lists while something else has the screen, such as the viewer or a game. */
    fun hold() {
        holds++
    }

    fun release() {
        holds = (holds - 1).coerceAtLeast(0)
    }
}

private val shared = VideoStage()

/** The app has one stage. Tests bring their own. */
val LocalVideoStage = staticCompositionLocalOf { shared }

/** False when the person or the system asks for less data or less movement. Videos then wait for a tap. */
val LocalVideoAutoplay = staticCompositionLocalOf { true }
