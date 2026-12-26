package me.onvo.shared.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import me.onvo.core.paging.Offsets
import me.onvo.core.paging.Page
import me.onvo.core.paging.PageSource
import me.onvo.core.paging.PagedList
import me.onvo.core.paging.PagedPhase
import me.onvo.core.paging.PagedState
import me.onvo.core.result.map
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.ErrorState
import me.onvo.design.components.LoadMoreFooter
import me.onvo.design.components.SearchField
import me.onvo.design.components.SkeletonBox
import me.onvo.design.components.skeleton
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.media.RemoteImage
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.media.Gif
import me.onvo.domain.media.GifRepository
import org.koin.compose.koinInject

/** True when this build can show GIFs. Hide the button otherwise. */
@Composable
fun gifsAvailable(gifs: GifRepository = koinInject()): Boolean = gifs.isAvailable

/** Finds a GIF. `GifRepository.download` gives the file to upload. Content of a tall sheet. */
@Composable
fun GifPicker(
    onPick: (Gif) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    gifs: GifRepository = koinInject(),
) {
    var query by rememberSaveable { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val list = remember(gifs) { PagedList(scope, gifs.pages("")) { it.id } }
    val state by list.state.collectAsStateWithLifecycle()
    var shown by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(query, list) {
        val term = query.trim()
        if (term == shown) return@LaunchedEffect
        if (shown == null && term.isEmpty()) {
            list.load()
        } else {
            delay(TYPING_PAUSE)
            list.change(gifs.pages(term))
        }
        shown = term
    }
    GifSheetContent(state, query, { query = it }, { list.load() }, { list.loadMore() }, onPick, onClose, modifier)
}

private fun GifRepository.pages(term: String): PageSource<Gif> = PageSource { cursor ->
    val offset = Offsets.read(cursor)
    search(term, offset).map { found -> Page(found, if (found.isEmpty()) null else Offsets.cursor(offset + found.size)) }
}

@Composable
internal fun GifSheetContent(
    state: PagedState<Gif>,
    query: String,
    onType: (String) -> Unit,
    onRetry: () -> Unit,
    onMore: () -> Unit,
    onPick: (Gif) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val keyboard = LocalSoftwareKeyboardController.current
    val grid = rememberLazyStaggeredGridState()
    LaunchedEffect(grid.isScrollInProgress) { if (grid.isScrollInProgress) keyboard?.hide() }
    LaunchedEffect(grid, state.items.size) {
        snapshotFlow {
            grid.layoutInfo.visibleItemsInfo
                .lastOrNull()
                ?.index ?: 0
        }.collect { if (it > state.items.size - 9) onMore() }
    }
    Column(modifier.fillMaxSize().imePadding()) {
        SheetHeader(tr("tools.gif.title"), onClose = onClose)
        SearchField(
            query,
            onType,
            tr("tools.gif.search"),
            Modifier.padding(horizontal = OnvoSpacing.page).padding(bottom = OnvoSpacing.md),
            isLoading = state.phase == PagedPhase.Loading && query.isNotBlank(),
        )
        val phase = state.phase
        when {
            state.items.isNotEmpty() ->
                LazyVerticalStaggeredGrid(
                    StaggeredGridCells.Adaptive(150.dp),
                    Modifier.weight(1f),
                    grid,
                    PaddingValues(horizontal = OnvoSpacing.page),
                    verticalItemSpacing = OnvoSpacing.sm,
                    horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                ) {
                    items(state.items, key = { it.id }) { gif ->
                        GifTile(gif) {
                            haptics.success()
                            onPick(gif)
                            onClose()
                        }
                    }
                    item(span = StaggeredGridItemSpan.FullLine) { LoadMoreFooter(state, onMore) }
                }
            phase is PagedPhase.Failed -> ErrorState(phase.error, Modifier.weight(1f), onRetry = onRetry)
            phase == PagedPhase.Loaded ->
                EmptyState(tr("feed.catalog.none"), Modifier.weight(1f), art = EmptyArt.Search, message = tr("tools.gif.noneHint"))
            else -> GifSkeletons(Modifier.weight(1f))
        }
        // The library asks for its name wherever its pictures are shown.
        Text(
            "Powered by GIPHY",
            Modifier.fillMaxWidth().padding(OnvoSpacing.sm),
            style = OnvoTheme.type.caption,
            color = OnvoTheme.colors.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun GifTile(
    gif: Gif,
    onClick: () -> Unit,
) {
    val label = gif.title.ifBlank { tr("tools.gif.unnamed") }
    RemoteImage(
        gif.previewUrl,
        label,
        Modifier
            .pressable(onClick)
            .fillMaxWidth()
            // Very long pictures would hide everything else.
            .aspectRatio((gif.width.toFloat() / gif.height).coerceIn(0.6f, 2.2f))
            .clip(OnvoShape.lg)
            .background(OnvoTheme.colors.fill),
    )
}

@Composable
private fun GifSkeletons(modifier: Modifier) {
    Row(modifier.padding(horizontal = OnvoSpacing.page).skeleton(), horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        for (column in listOf(listOf(120, 170, 110, 150), listOf(160, 110, 150, 130))) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
                for (height in column) SkeletonBox(Modifier.fillMaxWidth().height(height.dp))
            }
        }
    }
}

private const val TYPING_PAUSE = 350L
