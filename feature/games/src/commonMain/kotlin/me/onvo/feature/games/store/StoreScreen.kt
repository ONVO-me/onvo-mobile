package me.onvo.feature.games.store

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.OfflineBanner
import me.onvo.design.components.PullToRefresh
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.GameCategory
import me.onvo.domain.games.GameQuery
import me.onvo.feature.games.list.ActiveFilters
import me.onvo.feature.games.list.GenreBar
import me.onvo.feature.games.list.PageGrid
import me.onvo.feature.games.list.bleed
import me.onvo.feature.games.list.gameGrid
import me.onvo.feature.games.list.wide
import me.onvo.feature.games.state.GameListIntent
import me.onvo.feature.games.state.StoreLayout
import me.onvo.navigation.AppLink
import me.onvo.navigation.AppTab
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.navigation.Slot
import me.onvo.navigation.SlotContent
import me.onvo.shared.cards.rooms.RoomRail
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun StoreRoot(
    header: GamesHeaderState,
    padding: PaddingValues,
    viewModel: StoreViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val grid = rememberLazyGridState()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { viewModel.watch() } }
    LaunchedEffect(viewModel) {
        navigator.retaps(AppTab.Games).collect {
            grid.goToTop()
            viewModel.onIntent(StoreIntent.Refresh)
        }
    }
    StoreScreen(
        state,
        viewModel::onIntent,
        header,
        padding,
        grid,
        onGenre = { navigator.open(Route.Genre(it.wire)) },
        onPlayed = { navigator.open(Route.Library(AppLink.LibraryShelf.Played)) },
        onBuild = { navigator.open(Route.Create) },
    )
}

/** From far away the way back would take too long to watch. */
internal suspend fun LazyGridState.goToTop() {
    if (firstVisibleItemIndex > 12) scrollToItem(12)
    animateScrollToItem(0)
}

@Composable
internal fun StoreScreen(
    state: StoreState,
    onIntent: (StoreIntent) -> Unit,
    header: GamesHeaderState,
    padding: PaddingValues,
    grid: LazyGridState = rememberLazyGridState(),
    onGenre: (GameCategory) -> Unit = {},
    onPlayed: () -> Unit = {},
    onBuild: () -> Unit = {},
    rooms: @Composable (Dp) -> Unit = { RoomRail(margin = it) },
) {
    val onGrid: (GameListIntent) -> Unit = remember(onIntent) { { onIntent(StoreIntent.Grid(it)) } }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val hasLargeText = isLargeText()
        val layout = remember(maxWidth, hasLargeText) { StoreLayout(maxWidth, hasLargeText) }
        val poster = posterHeight(maxWidth, maxHeight, layout.isWide)
        val top = padding.calculateTopPadding()
        val hasPoster = state.showsShelves && (state.featured.isNotEmpty() || state.isLoadingShelves)
        StoreChrome(header, grid, state, onGrid, layout.margin, hasPoster && state.featured.isNotEmpty(), poster, top)
        ToTheTopOfTheGrid(state, grid)
        PullToRefresh(state.isRefreshing, { onIntent(StoreIntent.Refresh) }, topInset = top) {
            PageGrid(layout, padding, grid, top = 0.dp) {
                val margin = layout.margin
                wide("top") {
                    Column(Modifier.bleed(margin)) {
                        if (!hasPoster) Spacer(Modifier.height(top))
                        if (state.showsShelves) {
                            SlotContent(Slot.BuildShortcut)
                        }
                        if (state.showsShelves && state.featured.isNotEmpty()) {
                            FeaturedPager(
                                state.featured,
                                layout,
                                poster,
                                { onIntent(StoreIntent.Settle(it)) },
                                Modifier.padding(top = OnvoSpacing.md),
                            )
                        } else if (hasPoster) {
                            Box(Modifier.padding(top = OnvoSpacing.md)) { StoreSkeleton(layout, poster) }
                        }
                        if (state.grid.rows.items
                                .isNotEmpty()
                        ) {
                            OfflineBanner(Modifier.padding(horizontal = margin).padding(top = OnvoSpacing.md), tr("games.offline.saved"))
                        }
                    }
                }
                if (state.showsShelves) shelves(state, layout, onGrid, onGenre, onPlayed, rooms)
                if (state.grid.showsFilters) {
                    wide(TITLE) {
                        Text(
                            tr(
                                state.grid.query.category
                                    ?.titleKey ?: "games.genre.all",
                            ),
                            Modifier.padding(top = OnvoSpacing.xs).semantics { heading() },
                            style = OnvoTheme.type.title2,
                        )
                    }
                    wide(FILTERS) {
                        Column(Modifier.bleed(margin), Arrangement.spacedBy(OnvoSpacing.md)) {
                            GenreBar(state.grid, onGrid, margin)
                            if (state.grid.isFiltered) ActiveFilters(state.grid, onGrid, margin)
                            Announcement(state.grid.changes)
                        }
                    }
                }
                gameGrid(state.grid, "store", layout, onGrid, empty = {
                    EmptyState(
                        tr("games.empty.title"),
                        Modifier.padding(vertical = OnvoSpacing.xl),
                        art = EmptyArt.Games,
                        message = tr("games.empty.body"),
                    ) { OnvoButton(tr("games.empty.action"), onBuild, icon = OnvoIcon.Hammer) }
                })
            }
        }
    }
}

private fun LazyGridScope.shelves(
    state: StoreState,
    layout: StoreLayout,
    onGrid: (GameListIntent) -> Unit,
    onGenre: (GameCategory) -> Unit,
    onPlayed: () -> Unit,
    rooms: @Composable (Dp) -> Unit,
) {
    val shelf = Modifier.bleed(layout.margin)
    // One place for both, because the rail of rooms is empty while nobody plays.
    wide("rooms") {
        Column(shelf) { rooms(layout.margin) }
    }
    if (state.played.isNotEmpty()) wide("played") { Column(shelf) { ContinueRail(state.played, layout, onPlayed) } }
    if (state.popular.isNotEmpty()) {
        wide("popular") {
            Column(shelf) { PopularRail(state.popular, layout) { onGrid(GameListIntent.Sort(GameQuery.Sort.Popular)) } }
        }
    }
    if (state.topRated.isNotEmpty()) {
        wide("rated") {
            Column(shelf) { TopRatedRail(state.topRated, layout) { onGrid(GameListIntent.Sort(GameQuery.Sort.Rating)) } }
        }
    }
    if (state.genres.isNotEmpty()) wide("genres") { Column(shelf) { GenreRail(state.genres, layout, onGenre) } }
}

/** Says for TalkBack that a choice has changed the games below. */
@Composable
internal fun Announcement(changes: Int) {
    if (changes == 0) return
    // Equal words are not read twice, and a place without a height is not read at all.
    val words = tr("games.search.updated") + if (changes % 2 == 0) "\u200B" else ""
    Spacer(
        Modifier.fillMaxWidth().height(1.dp).semantics {
            liveRegion = LiveRegionMode.Polite
            contentDescription = words
        },
    )
}

/** Tells the header what lies under it, and hands it the genres once they have scrolled there. */
@Composable
private fun StoreChrome(
    header: GamesHeaderState,
    grid: LazyGridState,
    state: StoreState,
    onGrid: (GameListIntent) -> Unit,
    margin: Dp,
    hasArt: Boolean,
    poster: Dp,
    top: Dp,
) {
    val end = with(LocalDensity.current) { (poster - top).toPx() * ART_COVERED }
    val edge = with(LocalDensity.current) { top.roundToPx() }
    val list by rememberUpdatedState(state.grid)
    val isPinned by remember(grid, edge) {
        derivedStateOf {
            val filters = grid.layoutInfo.visibleItemsInfo.firstOrNull { it.key == FILTERS }
            val hasPassed = filters?.let { it.offset.y < edge } ?: (grid.firstVisibleItemIndex > 0 && !grid.sees(TITLE) && grid.isPast())
            hasPassed && list.showsFilters
        }
    }
    DisposableEffect(header, hasArt, end) {
        header.isOnArt = { hasArt }
        header.isCovering = { grid.firstVisibleItemIndex > 0 || grid.firstVisibleItemScrollOffset > if (hasArt) end else 0.5f }
        header.isBelowFloating = true
        onDispose {}
    }
    DisposableEffect(header, isPinned) {
        header.below = if (isPinned) ({ GenreBar(list, onGrid, margin, Modifier.padding(bottom = 10.dp)) }) else null
        onDispose {}
    }
}

private fun LazyGridState.sees(key: String): Boolean = layoutInfo.visibleItemsInfo.any { it.key == key }

/** Only games are in sight, no shelf above them. */
private fun LazyGridState.isPast(): Boolean = layoutInfo.visibleItemsInfo.firstOrNull()?.contentType == "game"

/** Another genre or order starts at its first game, not somewhere in the middle. */
@Composable
private fun ToTheTopOfTheGrid(
    state: StoreState,
    grid: LazyGridState,
) {
    val changes = state.grid.query to state.grid.extras
    val first = remember { mutableListOf(changes) }
    LaunchedEffect(changes) {
        if (first.single() == changes) return@LaunchedEffect
        first[0] = changes
        val title = grid.layoutInfo.visibleItemsInfo.firstOrNull { it.key == TITLE }
        if (!state.showsShelves) {
            grid.scrollToItem(0)
        } else if (title == null && grid.isPast()) {
            grid.scrollToItem(state.shelfCount)
        }
    }
}

/** How many rows lie above the heading of the grid. */
private val StoreState.shelfCount: Int
    get() = 2 + listOf(played, popular, topRated, genres).count { it.isNotEmpty() }

private const val TITLE = "title"
private const val FILTERS = "filters"

/** The header needs a surface before the words of a poster reach it. */
private const val ART_COVERED = 0.45f
