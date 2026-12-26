package me.onvo.shared.tools.catalog

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import me.onvo.core.state.LoadState
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.ErrorState
import me.onvo.design.components.SkeletonList
import me.onvo.design.components.SkeletonRow
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.domain.media.CatalogItem
import me.onvo.domain.media.CatalogKind

/** What a search found, with every state it can be in. */
@Composable
fun CatalogResults(
    search: CatalogSearch,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    listState: LazyListState = rememberLazyListState(),
    header: LazyListScope.() -> Unit = {},
    start: @Composable () -> Unit = {
        EmptyState(tr("feed.catalog.start"), icon = if (search.kind == CatalogKind.Song) OnvoIcon.Music else OnvoIcon.Film)
    },
    row: @Composable (index: Int, item: CatalogItem) -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(listState.isScrollInProgress) { if (listState.isScrollInProgress) keyboard?.hide() }
    // A new search starts at its best match, not where the last one was left.
    LaunchedEffect((search.results as? LoadState.Loaded)?.content) { listState.scrollToItem(0) }
    LazyColumn(modifier.fillMaxWidth(), listState, contentPadding) {
        header()
        when (val results = search.results) {
            LoadState.Idle -> item("start") { start() }
            LoadState.Loading -> item("loading") { SkeletonList(6) { SkeletonRow(avatar = 52.dp) } }
            is LoadState.Failed -> item("failed") { ErrorState(results.problem, onRetry = onRetry) }
            is LoadState.Loaded ->
                if (results.content.isEmpty()) {
                    item("none") { EmptyState(tr("feed.catalog.none"), art = EmptyArt.Search, message = tr("feed.catalog.noneHint")) }
                } else {
                    itemsIndexed(results.content, key = { _, item -> item.kind.wire + "/" + item.id }) { index, item -> row(index, item) }
                }
        }
    }
}
