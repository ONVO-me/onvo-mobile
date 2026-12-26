package me.onvo.design.components

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import me.onvo.design.theme.OnvoTheme

/**
 * Brings the chosen option of a sideways strip to the middle: at once when the strip appears or
 * its options arrive, in motion when the choice changes. [place] is the option inside the strip.
 */
@Composable
internal fun KeepInView(
    scroll: ScrollState,
    index: Int,
    count: Int,
    place: () -> Rect?,
) {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val motion = OnvoTheme.motion
    val current by rememberUpdatedState(place)
    var shownCount by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(index, count, isRtl) {
        if (index < 0) return@LaunchedEffect
        snapshotFlow { scroll.viewportSize > 0 && current() != null }.first { it }
        val rect = current() ?: return@LaunchedEffect
        val middle = rect.center.x
        val width = scroll.viewportSize + scroll.maxValue
        // The scroll position counts from the side where reading starts.
        val target = (if (isRtl) width - middle else middle) - scroll.viewportSize / 2f
        val position = target.roundToInt().coerceIn(0, scroll.maxValue)
        if (shownCount == count && !motion.isReduced) scroll.animateScrollTo(position, motion.layout()) else scroll.scrollTo(position)
        shownCount = count
    }
}
