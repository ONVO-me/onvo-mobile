package me.onvo.feature.games.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.collections.immutable.persistentListOf
import me.onvo.core.text.Strings
import me.onvo.design.components.ActionRow
import me.onvo.design.components.Choice
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.OfflineBanner
import me.onvo.design.components.PullToRefresh
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.SkeletonGameCard
import me.onvo.design.components.SkeletonRow
import me.onvo.design.components.SwipeAction
import me.onvo.design.components.SwipeActions
import me.onvo.design.components.SwipeTone
import me.onvo.design.components.UnderlineTabs
import me.onvo.design.components.isLargeText
import me.onvo.design.components.skeleton
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.controls.Toast
import me.onvo.design.controls.rememberTopBarState
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.games.Game
import me.onvo.feature.games.list.ActiveFilters
import me.onvo.feature.games.list.GenreBar
import me.onvo.feature.games.list.PageGrid
import me.onvo.feature.games.list.bleed
import me.onvo.feature.games.list.gameGrid
import me.onvo.feature.games.list.wide
import me.onvo.feature.games.state.GameListIntent
import me.onvo.feature.games.state.GameListOrigin
import me.onvo.feature.games.state.GameListState
import me.onvo.feature.games.state.StoreLayout
import me.onvo.feature.games.store.Announcement
import me.onvo.feature.games.store.GamesHeaderState
import me.onvo.feature.games.store.Rail
import me.onvo.feature.games.store.goToTop
import me.onvo.navigation.AppLink.LibraryShelf
import me.onvo.navigation.AppTab
import me.onvo.navigation.GamesSection
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.navigation.SignInReason
import me.onvo.shared.cards.game.GameGridCard
import me.onvo.shared.cards.game.GameRow
import org.koin.compose.viewmodel.koinViewModel

/** The Library inside the Games tab. */
@Composable
internal fun LibrarySection(
    header: GamesHeaderState,
    padding: PaddingValues,
) {
    val navigator = LocalNavigator.current
    val shelf by navigator.libraryShelf.collectAsStateWithLifecycle()
    val isMember by navigator.isMember.collectAsStateWithLifecycle()
    val now by rememberUpdatedState(shelf)
    DisposableEffect(header, isMember) {
        header.below = if (isMember) ({ ShelfTabs(now) { navigator.show(it) } }) else null
        onDispose {}
    }
    val grids = LibraryShelf.entries.associateWith { rememberLazyGridState() }
    DisposableEffect(header) {
        header.isCovering = { grids.getValue(now).canScrollBackward }
        onDispose {}
    }
    Library(shelf, padding, grids, showsStore = { navigator.show(GamesSection.Store) })
}

/** The Library as a page of its own. */
@Composable
fun LibraryRoot(first: LibraryShelf) {
    val navigator = LocalNavigator.current
    val isMember by navigator.isMember.collectAsStateWithLifecycle()
    var shelf by rememberSaveable { mutableStateOf(first) }
    val grids = LibraryShelf.entries.associateWith { rememberLazyGridState() }
    OnvoPage(
        topBar = {
            OnvoTopBar(
                tr("games.section.library"),
                onBack = navigator::back,
                state = rememberTopBarState(grids.getValue(shelf)),
                actions = {
                    if (isMember) {
                        IconButton(OnvoIcon.Search, tr("games.search.open"), { navigator.open(Route.GameSearch(shelf)) })
                    }
                },
            )
        },
    ) { padding ->
        Library(shelf, padding, grids, showsStore = { navigator.open(null, AppTab.Games) }) {
            if (isMember) ShelfTabs(shelf) { shelf = it }
        }
    }
}

@Composable
private fun ShelfTabs(
    shelf: LibraryShelf,
    onShelf: (LibraryShelf) -> Unit,
) {
    val saved = tr("games.library.saved")
    val played = tr("games.library.played")
    UnderlineTabs(
        shelf,
        remember(saved, played) { persistentListOf(Choice(LibraryShelf.Saved, saved), Choice(LibraryShelf.Played, played)) },
        onShelf,
        Modifier.fillMaxWidth(),
    )
}

@Composable
private fun Library(
    shelf: LibraryShelf,
    padding: PaddingValues,
    grids: Map<LibraryShelf, LazyGridState>,
    showsStore: () -> Unit,
    tabs: @Composable () -> Unit = {},
) {
    val navigator = LocalNavigator.current
    val isMember by navigator.isMember.collectAsStateWithLifecycle()
    if (!isMember) {
        LibrarySignIn(padding) { navigator.asMember(SignInReason.Library) {} }
        return
    }
    val viewModel = koinViewModel<LibraryViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val toasts = LocalToasts.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle, shelf) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { viewModel.watch(shelf) } }
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is LibraryEffect.Removed ->
                    toasts.success(
                        Strings.text("games.unsave.done"),
                        Toast.Action(Strings.text("games.undo")) { viewModel.onIntent(LibraryIntent.Restore(effect.game)) },
                    )

                is LibraryEffect.Failed -> toasts.error(effect.message)
            }
        }
    }
    val current by rememberUpdatedState(shelf)
    LaunchedEffect(viewModel) {
        navigator.retaps(AppTab.Games).collect {
            grids.getValue(current).goToTop()
            viewModel.onIntent(LibraryIntent.Refresh(current))
        }
    }
    LibraryScreen(
        state,
        shelf,
        viewModel::onIntent,
        padding,
        grids.getValue(shelf),
        onBrowse = showsStore,
        onPosts = { navigator.open(Route.Bookmarks) },
        tabs = tabs,
    )
}

@Composable
internal fun LibrarySignIn(
    padding: PaddingValues,
    onSignIn: () -> Unit,
) = Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding), Alignment.Center) {
    EmptyState(
        tr("games.library.signIn"),
        Modifier.padding(vertical = OnvoSpacing.xxl),
        art = EmptyArt.Bookmarks,
        message = tr("games.library.signIn.body"),
    ) { OnvoButton(tr("shell.guest.signIn"), onSignIn) }
}

@Composable
internal fun LibraryScreen(
    state: LibraryState,
    shelf: LibraryShelf,
    onIntent: (LibraryIntent) -> Unit,
    padding: PaddingValues,
    grid: LazyGridState = rememberLazyGridState(),
    onBrowse: () -> Unit = {},
    onPosts: () -> Unit = {},
    tabs: @Composable () -> Unit = {},
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val hasLargeText = isLargeText()
    val layout = remember(maxWidth, hasLargeText) { StoreLayout(maxWidth, hasLargeText) }
    val list = state.list(shelf)
    val onGrid: (GameListIntent) -> Unit = { onIntent(LibraryIntent.List(shelf, it)) }
    val margin = layout.margin
    PullToRefresh(state.isRefreshing, { onIntent(LibraryIntent.Refresh(shelf)) }, topInset = padding.calculateTopPadding()) {
        PageGrid(
            layout,
            padding,
            grid,
            columns = if (layout.isWide) layout.columns else 1,
            spacing = if (layout.isWide) OnvoSpacing.xl else OnvoSpacing.xs,
        ) {
            wide("tabs") {
                Column(Modifier.bleed(margin), Arrangement.spacedBy(OnvoSpacing.md)) {
                    tabs()
                    if (list.rows.items.isNotEmpty()) {
                        OfflineBanner(Modifier.padding(horizontal = margin).padding(top = OnvoSpacing.sm), tr("games.offline.saved"))
                    }
                    if (list.showsFilters) {
                        GenreBar(list, onGrid, margin, Modifier.padding(vertical = OnvoSpacing.sm))
                        if (list.isFiltered) ActiveFilters(list, onGrid, margin, Modifier.padding(bottom = OnvoSpacing.sm))
                    }
                    Announcement(list.changes)
                }
            }
            gameGrid(
                list,
                place = "library-${shelf.name.lowercase()}",
                layout = layout,
                onIntent = onGrid,
                empty = { EmptyShelf(state, list, layout, onBrowse) },
                skeleton = { if (layout.isWide) SkeletonGameCard(Modifier.skeleton()) else RowSkeleton() },
            ) { game ->
                if (layout.isWide) {
                    GameGridCard(game, "library")
                } else {
                    ShelfRow(game, isRemovable = shelf == LibraryShelf.Saved) { onIntent(LibraryIntent.Remove(game)) }
                }
            }
            if (shelf == LibraryShelf.Saved) {
                wide("posts") {
                    ActionRow(
                        tr("games.library.posts"),
                        onPosts,
                        Modifier.bleed(margin).padding(top = OnvoSpacing.md),
                        icon = OnvoIcon.Bookmark,
                        accessory = RowAccessory.Chevron,
                    )
                }
            }
        }
    }
}

@Composable
private fun RowSkeleton() = SkeletonRow(Modifier.skeleton(), avatar = 72.dp, margin = 0.dp)

/** A swipe takes the game off the shelf. The message that follows can bring it back. */
@Composable
private fun ShelfRow(
    game: Game,
    isRemovable: Boolean,
    onRemove: () -> Unit,
) {
    if (!isRemovable) return GameRow(game, "library")
    val action = SwipeAction(tr("games.unsave"), OnvoIcon.Trash, SwipeTone.Danger, onRemove)
    SwipeActions(end = persistentListOf(action), allowsFullSwipe = true) { GameRow(game, "library") }
}

@Composable
private fun EmptyShelf(
    state: LibraryState,
    list: GameListState,
    layout: StoreLayout,
    onBrowse: () -> Unit,
) {
    val name = if (list.origin == GameListOrigin.Saved) "saved" else "played"
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.xl)) {
        EmptyState(
            tr("games.library.$name.empty.title"),
            Modifier.padding(top = OnvoSpacing.xl),
            art = if (list.origin == GameListOrigin.Saved) EmptyArt.Bookmarks else EmptyArt.Games,
            message = tr("games.library.$name.empty.body"),
        ) { OnvoButton(tr("games.library.browse"), onBrowse) }
        if (list.origin == GameListOrigin.Saved && state.suggestions.isNotEmpty()) {
            Rail(tr("games.library.saved.empty.try"), layout.margin, Modifier.bleed(layout.margin)) {
                items(state.suggestions, key = { it.id }) { GameGridCard(it, "try", Modifier.width(layout.railCard)) }
            }
        }
    }
}
