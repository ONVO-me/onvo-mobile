package me.onvo.design.controls

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember

/** Tells a bar how far the content has moved under it. */
@Stable
class TopBarState(
    /** Pixels from the start, or a very large number once the first item is gone. */
    private val offset: () -> Float,
) {
    val scrolled: Float get() = offset()
}

/** For a page that does not scroll. */
@Composable
fun rememberTopBarState(): TopBarState = remember { TopBarState { 0f } }

@Composable
fun rememberTopBarState(scroll: ScrollState): TopBarState = remember(scroll) { TopBarState { scroll.value.toFloat() } }

@Composable
fun rememberTopBarState(list: LazyListState): TopBarState =
    remember(list) { TopBarState { scrolled(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset) } }

@Composable
fun rememberTopBarState(grid: LazyGridState): TopBarState =
    remember(grid) { TopBarState { scrolled(grid.firstVisibleItemIndex, grid.firstVisibleItemScrollOffset) } }

@Composable
fun rememberTopBarState(grid: LazyStaggeredGridState): TopBarState =
    remember(grid) { TopBarState { scrolled(grid.firstVisibleItemIndex, grid.firstVisibleItemScrollOffset) } }

private fun scrolled(
    index: Int,
    offset: Int,
): Float = if (index > 0) Float.MAX_VALUE else offset.toFloat()
