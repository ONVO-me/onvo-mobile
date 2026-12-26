package me.onvo.design.components

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onPlaced
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoTheme

/**
 * The mark that slides from one option to the next: a pill behind it or a line below it. It is
 * read while drawing, so a slide neither recomposes nor lays out anything.
 */
@Stable
internal class SlidingMark<V>(
    selection: V,
) {
    private val places = mutableStateMapOf<V, Rect>()
    private val progress = Animatable(1f)
    private var target by mutableStateOf(selection)
    private var start by mutableStateOf<Rect?>(null)

    /** Where the mark is right now, or null when nothing is chosen. */
    val place: Rect?
        get() {
            val end = places[target] ?: return null
            return start?.let { lerp(it, end, progress.value) } ?: end
        }

    /** Without movement the mark fades in at its new place. */
    val alpha: Float get() = if (start == null) progress.value else 1f

    fun Modifier.markedPlace(value: V): Modifier = onPlaced { places[value] = it.boundsInParent() }

    suspend fun moveTo(
        value: V,
        isReduced: Boolean,
    ) {
        if (value == target) return
        start = if (isReduced) null else place
        target = value
        progress.snapTo(0f)
        progress.animateTo(1f, if (isReduced) OnvoMotion.fade() else OnvoMotion.control())
    }
}

@Composable
internal fun <V> rememberSlidingMark(selection: V): SlidingMark<V> {
    val mark = remember { SlidingMark(selection) }
    val isReduced = OnvoTheme.motion.isReduced
    LaunchedEffect(selection) { mark.moveTo(selection, isReduced) }
    return mark
}
