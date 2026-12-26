package me.onvo.design.controls

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource

/**
 * Makes the tab bar small while somebody reads down a page, and full again on the way up.
 * The shell puts [nestedScroll] on the content under the bar.
 */
@Stable
class TabBarState(
    private val threshold: Float = 48f,
) {
    var isMinimized by mutableStateOf(false)
        private set

    private var travelled = 0f

    /** For a change of the tab, which starts with the full bar. */
    fun expand() {
        travelled = 0f
        isMinimized = false
    }

    val nestedScroll =
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                val delta = consumed.y
                // A turn starts counting again, so that small corrections do nothing.
                travelled = if (travelled * delta < 0f) delta else travelled + delta
                if (travelled < -threshold) isMinimized = true
                // Up again, or at the top of the page.
                if (travelled > threshold || available.y > 0f) isMinimized = false
                return Offset.Zero
            }
        }
}

@Composable
fun rememberTabBarState(): TabBarState = remember { TabBarState() }
