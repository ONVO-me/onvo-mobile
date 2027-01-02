package me.onvo.feature.rooms.directory

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.distinctUntilChanged
import me.onvo.core.error.isOffline
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.ErrorState
import me.onvo.design.components.FactPill
import me.onvo.design.components.OfflineBanner
import me.onvo.design.components.PillSurface
import me.onvo.design.components.PullToRefresh
import me.onvo.design.components.SearchField
import me.onvo.design.components.isLargeText
import me.onvo.design.components.skeleton
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.Spinner
import me.onvo.design.glass.glass
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalBottomInset
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.feature.rooms.directory.DirectoryContract.Intent
import me.onvo.feature.rooms.directory.DirectoryContract.Phase
import me.onvo.feature.rooms.directory.DirectoryContract.State
import me.onvo.navigation.LocalRoomsSearch
import me.onvo.shared.cards.rooms.RoomCard
import me.onvo.shared.cards.rooms.RoomCardSkeleton
import me.onvo.shared.cards.rooms.RoomRow
import me.onvo.shared.cards.rooms.RoomRowSkeleton

/**
 * Public rooms: find a seat in seconds, or open a room.
 *
 * @param onHost opens the form for a new room. Null starts with choosing a game.
 */
@Composable
internal fun DirectoryScreen(
    state: State,
    onIntent: (Intent) -> Unit,
    onHost: (Game?) -> Unit,
    onIdeas: () -> Unit,
    modifier: Modifier = Modifier,
    grid: LazyGridState = rememberLazyGridState(),
) {
    val roomsSearch = LocalRoomsSearch.current
    val isEmbedded = roomsSearch != null
    val isSearching = roomsSearch?.value == true
    LaunchedEffect(isEmbedded, isSearching) {
        if (isEmbedded && !isSearching && state.filter.text.isNotEmpty()) {
            onIntent(Intent.Search(""))
        }
    }
    BoxWithConstraints(modifier.fillMaxSize().background(OnvoTheme.colors.canvas)) {
        // Wide windows keep the cards at a size that is nice to look at.
        val margin = maxOf(OnvoSpacing.page, (maxWidth - OnvoSize.wide) / 2)
        val available = maxWidth - margin * 2
        val showsRows = state.showsRows && !isLargeText()
        val bottom = LocalBottomInset.current
        Column(Modifier.fillMaxSize()) {
            AnimatedVisibility(isEmbedded && isSearching) {
                Box(Modifier.fillMaxWidth().padding(start = margin, end = margin, top = OnvoSpacing.sm, bottom = OnvoSpacing.xs)) {
                    SearchRow(state, roomsSearch, onIntent)
                }
            }
            PullToRefresh(
                state.isRefreshing,
                { onIntent(Intent.Refresh) },
                Modifier.weight(1f),
                enabled = state.phase != Phase.Loading,
            ) {
                LazyVerticalGrid(
                    GridCells.Adaptive(columnWidth(showsRows, available)),
                    Modifier.fillMaxSize(),
                    grid,
                    PaddingValues(margin, if (isEmbedded && !isSearching) OnvoSpacing.lg else 0.dp, margin, bottom + OnvoSpacing.xl),
                    verticalArrangement = Arrangement.spacedBy(if (showsRows) OnvoSpacing.xs else OnvoSpacing.xl),
                    horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
                ) {
                    if (!isEmbedded) {
                        item("search", { GridItemSpan(maxLineSpan) }) { SearchRow(state, roomsSearch, onIntent) }
                    }
                    stickyHeader("filters") { FilterBar(state, onIntent, margin, Modifier.bleed(margin)) }
                    rooms(state, showsRows, margin, onIntent, onHost, onIdeas)
                }
            }
        }
        GridReports(state, grid, onIntent)
        NewsPill(state, onIntent, Modifier.align(Alignment.TopCenter), grid)
    }
}

@Composable
internal fun hostTitle(state: State): String = tr(if (state.isMember) "rooms.create" else "rooms.signInToHost")

@Composable
private fun columnWidth(
    showsRows: Boolean,
    available: Dp,
): Dp = when {
    // Large text needs the whole width for each card.
    isLargeText() -> available
    showsRows -> minOf(340.dp, available)
    else -> minOf(300.dp, available)
}

@Composable
private fun SearchRow(
    state: State,
    roomsSearch: MutableState<Boolean>?,
    onIntent: (Intent) -> Unit,
) {
    val isEmbedded = roomsSearch != null
    val focus = LocalFocusManager.current
    Row(
        Modifier.fillMaxWidth().padding(top = if (isEmbedded) 0.dp else OnvoSpacing.sm),
        Arrangement.spacedBy(OnvoSpacing.xs),
        Alignment.CenterVertically,
    ) {
        SearchField(
            state.filter.text,
            { onIntent(Intent.Search(it)) },
            tr("rooms.search"),
            Modifier.weight(1f),
            isLoading = state.isLoadingMore && state.filter.text.isNotEmpty(),
            onSearch = { focus.clearFocus() },
        )
        if (roomsSearch != null) {
            IconButton(
                OnvoIcon.Close,
                tr("common.cancel"),
                {
                    onIntent(Intent.Search(""))
                    roomsSearch.value = false
                },
                surface = IconButtonSurface.Fill,
            )
        } else {
            IconButton(OnvoIcon.Link, tr("rooms.link.title"), { onIntent(Intent.JoinByLink(true)) }, surface = IconButtonSurface.Fill)
        }
    }
}

private fun LazyGridScope.rooms(
    state: State,
    showsRows: Boolean,
    margin: Dp,
    onIntent: (Intent) -> Unit,
    onHost: (Game?) -> Unit,
    onIdeas: () -> Unit,
) {
    fun wide(
        key: String,
        content: @Composable () -> Unit,
    ) = item(key, { GridItemSpan(maxLineSpan) }, key) { content() }

    val phase = state.phase
    val offline = phase is Phase.Failed && phase.error.isOffline
    when {
        state.rooms.isNotEmpty() -> {
            if (!state.isOnline) {
                wide("banner") { OfflineBanner(Modifier.bleed(margin), tr("rooms.offline.body")) }
            }
            items(state.rooms, { it.id }, contentType = { showsRows }) { room ->
                if (showsRows) RoomRow(room, Modifier.animateItem()) else RoomCard(room, Modifier.animateItem())
            }
            if (state.isLoadingMore) {
                wide("more") { Box(Modifier.fillMaxWidth().padding(OnvoSpacing.md), Alignment.Center) { Spinner() } }
            }
        }
        !state.isOnline || offline ->
            wide("offline") {
                EmptyState(
                    tr("rooms.offline.title"),
                    Modifier.padding(top = OnvoSpacing.xxl),
                    EmptyArt.Offline,
                    message = tr("rooms.offline.body"),
                ) { OnvoButton(tr("rooms.retry"), { onIntent(Intent.Refresh) }, kind = ButtonKind.Secondary) }
            }
        phase is Phase.Failed ->
            wide("error") {
                ErrorState(phase.error, onRetry = { onIntent(Intent.Refresh) }, message = tr("rooms.error"))
            }
        phase == Phase.Loading || state.isLoadingMore || state.looksFurther -> {
            items(if (showsRows) 8 else 6, { "skeleton/$it" }, contentType = { "skeleton" }) {
                if (showsRows) RoomRowSkeleton(Modifier.skeleton()) else RoomCardSkeleton(Modifier.skeleton())
            }
        }
        state.filter.isActive && state.found > 0 ->
            wide("none") {
                EmptyState(
                    tr("rooms.none.title"),
                    Modifier.padding(top = OnvoSpacing.xxl),
                    EmptyArt.Search,
                    message = tr("rooms.none.body"),
                ) {
                    val title = tr(if (state.filter.isSearchOnly) "rooms.none.clearSearch" else "rooms.filter.clear")
                    OnvoButton(title, { onIntent(Intent.ClearFilter) }, kind = ButtonKind.Secondary)
                }
            }
        else -> wide("empty") { DirectoryEmpty(state, onIntent, onHost, onIdeas) }
    }
}

/** Tells which games are on screen, for the next refresh, and asks for more rooms near the end. */
@Composable
private fun GridReports(
    state: State,
    grid: LazyGridState,
    onIntent: (Intent) -> Unit,
) {
    val rooms by rememberUpdatedState(state.rooms)
    val send by rememberUpdatedState(onIntent)
    LaunchedEffect(grid) {
        snapshotFlow {
            val games = rooms.associate { it.id to it.game.id }
            val visible = grid.layoutInfo.visibleItemsInfo.mapNotNullTo(HashSet()) { games[it.key] }
            Intent.Visible(visible, grid.isAtTop())
        }.distinctUntilChanged().collect { send(it) }
    }
    // The size is part of it: a page that brought no room is not the last one.
    LaunchedEffect(grid, state.rooms.size, state.isLoadingMore) {
        snapshotFlow {
            val layout = grid.layoutInfo
            layout.totalItemsCount > 0 && (layout.visibleItemsInfo.lastOrNull()?.index ?: 0) >= layout.totalItemsCount - 3
        }.distinctUntilChanged().collect { isNearEnd -> if (isNearEnd && rooms.isNotEmpty()) send(Intent.LoadMore) }
    }
}

private fun LazyGridState.isAtTop() = firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset < 80

/** New rooms wait here, so that no card moves under a finger. */
@Composable
private fun NewsPill(
    state: State,
    onIntent: (Intent) -> Unit,
    modifier: Modifier,
    grid: LazyGridState,
) {
    val news =
        when {
            state.arrivals > 0 -> News.Rooms
            state.isStale && state.isOnline && state.rooms.isNotEmpty() -> News.Stale
            else -> News.None
        }
    val isAway by remember(grid) { derivedStateOf { grid.firstVisibleItemIndex > 0 } }
    val motion = OnvoTheme.motion
    // Below the chips, which stay at the top.
    AnimatedContent(
        news,
        modifier.padding(top = if (isAway) 60.dp else 124.dp).semantics { liveRegion = LiveRegionMode.Polite },
        { fadeIn(motion.fade()) togetherWith fadeOut(motion.fade()) },
    ) { shown ->
        when (shown) {
            News.Rooms ->
                OnvoButton(
                    tr("rooms.newRooms"),
                    { onIntent(Intent.ShowArrivals) },
                    icon = OnvoIcon.ArrowUp,
                    kind = ButtonKind.Glass,
                    size = ButtonSize.Small,
                )
            News.Stale ->
                Box(Modifier.glass(shape = OnvoShape.pill).padding(horizontal = 12.dp, vertical = 8.dp)) {
                    FactPill(tr("rooms.stale"), icon = OnvoIcon.Alert, surface = PillSurface.Plain)
                }
            News.None -> Spacer(Modifier)
        }
    }
}

private enum class News { None, Rooms, Stale }

/** Draws into the side margin of the grid, up to the edge of the screen. */
private fun Modifier.bleed(margin: Dp): Modifier = layout { measurable, constraints ->
    val extra = margin.roundToPx()
    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = constraints.maxWidth + 2 * extra))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra, 0) }
}
