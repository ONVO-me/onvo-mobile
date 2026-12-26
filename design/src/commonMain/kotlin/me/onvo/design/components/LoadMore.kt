package me.onvo.design.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.onvo.core.error.AppError
import me.onvo.core.paging.PagedState
import me.onvo.design.controls.Spinner
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoTheme

/**
 * The end of a list that loads page by page: a small wheel while more is coming, a line with a
 * retry when it failed, and nothing at the real end. It keeps its height while there is more, so
 * the list does not jump when rows arrive.
 */
@Composable
fun LoadMoreFooter(
    hasMore: Boolean,
    error: AppError?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when {
        error != null -> InlineErrorState(error, onRetry, modifier)
        hasMore -> {
            val label = tr("ui.more.loading")
            Box(modifier.fillMaxWidth().height(64.dp), Alignment.Center) {
                Spinner(Modifier.semantics { contentDescription = label }, color = OnvoTheme.colors.textSecondary)
            }
        }
    }
}

@Composable
fun LoadMoreFooter(
    state: PagedState<*>,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.items.isNotEmpty()) LoadMoreFooter(state.hasMore, state.moreError, onRetry, modifier)
}

/** Asks for the next page while the reader is still [distance] rows away from the end. */
@Composable
fun LoadMoreEffect(
    list: LazyListState,
    state: PagedState<*>,
    distance: Int = 6,
    onLoadMore: () -> Unit,
) = NearEndEffect(state, distance, list, onLoadMore) {
    val layout = list.layoutInfo
    layout.totalItemsCount to (layout.visibleItemsInfo.lastOrNull()?.index ?: -1)
}

@Composable
fun LoadMoreEffect(
    grid: LazyGridState,
    state: PagedState<*>,
    distance: Int = 8,
    onLoadMore: () -> Unit,
) = NearEndEffect(state, distance, grid, onLoadMore) {
    val layout = grid.layoutInfo
    layout.totalItemsCount to (layout.visibleItemsInfo.lastOrNull()?.index ?: -1)
}

@Composable
private fun NearEndEffect(
    state: PagedState<*>,
    distance: Int,
    owner: Any,
    onLoadMore: () -> Unit,
    totalAndLast: () -> Pair<Int, Int>,
) {
    val load by rememberUpdatedState(onLoadMore)
    val canLoad = state.hasMore && !state.isLoadingMore && state.moreError == null
    // Starts over with every page: a short page may leave the end still in sight.
    LaunchedEffect(owner, canLoad, state.items.size) {
        if (!canLoad) return@LaunchedEffect
        snapshotFlow {
            val (total, last) = totalAndLast()
            total > 0 && last >= total - 1 - distance
        }.collect { isNear -> if (isNear) load() }
    }
}
