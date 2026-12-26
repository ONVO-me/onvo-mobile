package me.onvo.design.glass

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.setValue

/** Something that draws the scene again. */
internal interface GlassViewer {
    fun redraw()
}

/** Connects the sources of a scene with its glass. */
internal class GlassState {
    val sources = mutableStateListOf<GlassSourceNode>()

    /** A source only records its content while somebody looks at it. */
    var glassCount by mutableIntStateOf(0)
        private set

    private val glasses = ArrayList<GlassViewer>()

    fun add(glass: GlassViewer) {
        glasses += glass
        glassCount = glasses.size
    }

    fun remove(glass: GlassViewer) {
        glasses -= glass
        glassCount = glasses.size
    }

    /** The source has moved, or has drawn again on a platform where a layer does not follow by itself. */
    fun redrawGlass() {
        for (index in glasses.indices) glasses[index].redraw()
    }
}
