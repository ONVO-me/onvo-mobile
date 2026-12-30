package me.onvo.design.glass

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.setValue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** Something that draws the scene again. */
internal interface GlassViewer {
    fun redraw()

    /** Releases any held offscreen GPU backdrop layer while the scene is occluded. */
    fun releaseLayer() = Unit
}

/** Connects the sources of a scene with its glass. */
internal class GlassState(
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {
    val sources = mutableStateListOf<GlassSourceNode>()

    /** A source only records its content while somebody looks at it. */
    var glassCount by mutableIntStateOf(0)
        private set

    /** True while the entire scene is covered by an opaque full-screen layer (e.g. gameplay). */
    var isOccluded: Boolean = false

    private val glasses = ArrayList<GlassViewer>()
    private var lastDrawMark: TimeMark? = null
    private var lastRedrawMark: TimeMark? = null

    fun add(glass: GlassViewer) {
        glasses += glass
        glassCount = glasses.size
    }

    fun remove(glass: GlassViewer) {
        glasses -= glass
        glassCount = glasses.size
        if (glassCount == 0) {
            for (index in sources.indices) sources[index].releaseLayer()
        }
    }

    /**
     * Notifies all glass viewers that the source has changed.
     *
     * When [force] is `false` (continuous scroll frames on `layersAreCopies` platforms such as iOS),
     * rapid back-to-back draws (`< 22 ms` apart, i.e. fast fling) are paced to ~30 Hz (`>= 32 ms`
     * between backdrop re-recordings) while slow drags and single updates redraw at full rate.
     * Returns `true` if viewers were invalidated immediately, or `false` if throttled so the caller
     * can schedule a coalesced trailing settle flush.
     */
    fun redrawGlass(force: Boolean = true): Boolean {
        if (isOccluded || glasses.isEmpty()) return true
        val now = timeSource.markNow()
        if (!force) {
            val prevDraw = lastDrawMark
            val prevRedraw = lastRedrawMark
            lastDrawMark = now
            val isFastFling = prevDraw != null && prevDraw.elapsedNow() < FAST_FLING_GAP
            if (isFastFling && prevRedraw != null && prevRedraw.elapsedNow() < FLING_REDRAW_INTERVAL) {
                return false
            }
        } else {
            lastDrawMark = now
        }
        lastRedrawMark = now
        for (index in glasses.indices) glasses[index].redraw()
        return true
    }

    /**
     * Releases all offscreen GPU layers owned by sources and glass backdrops when the entire scene
     * is occluded (e.g. behind full-screen WebGL gameplay). Layers are lazily recreated on the next
     * draw frame when the scene becomes visible again.
     */
    fun releaseLayers() {
        for (index in sources.indices) sources[index].releaseLayer()
        for (index in glasses.indices) glasses[index].releaseLayer()
    }

    companion object {
        internal val FAST_FLING_GAP: Duration = 22.milliseconds
        internal val FLING_REDRAW_INTERVAL: Duration = 32.milliseconds
    }
}
