package me.onvo.feature.games.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.filter
import me.onvo.design.badges.MemberName
import me.onvo.design.components.Chip
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.FlowLayout
import me.onvo.design.components.OfflineBanner
import me.onvo.design.components.SearchField
import me.onvo.design.components.SectionHeader
import me.onvo.design.components.isLargeText
import me.onvo.design.components.pressableRow
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.controls.rememberTopBarState
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameCategory
import me.onvo.feature.games.list.ActiveFilters
import me.onvo.feature.games.list.FilterButton
import me.onvo.feature.games.list.PageGrid
import me.onvo.feature.games.list.bleed
import me.onvo.feature.games.list.gameGrid
import me.onvo.feature.games.list.wide
import me.onvo.feature.games.state.GameListIntent
import me.onvo.feature.games.state.GameListOrigin
import me.onvo.feature.games.state.StoreLayout
import me.onvo.feature.games.store.Announcement
import me.onvo.navigation.AppLink.LibraryShelf
import me.onvo.navigation.GameFocus
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.shared.cards.game.GameGridCard
import me.onvo.shared.cards.game.GameTaps
import me.onvo.shared.cards.game.GameWords
import me.onvo.shared.cards.game.LocalGameTaps
import me.onvo.shared.cards.game.gameTaps
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** @param shelf searches one shelf of the library instead of the Store. */
@Composable
fun GameSearchRoot(shelf: LibraryShelf?) {
    val origin =
        when (shelf) {
            null -> GameListOrigin.Store
            LibraryShelf.Saved -> GameListOrigin.Saved
            LibraryShelf.Played -> GameListOrigin.Played
        }
    val viewModel = koinViewModel<GameSearchViewModel>(key = "search/$origin") { parametersOf(origin) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val taps = gameTaps()
    // Words that led to a game are worth keeping, also without the search key.
    val noting = remember(taps, viewModel) { NotingTaps(taps) { viewModel.onIntent(GameSearchIntent.Opened) } }
    CompositionLocalProvider(LocalGameTaps provides noting) {
        GameSearchScreen(
            state,
            viewModel::onIntent,
            onBack = navigator::back,
            onGenre = { navigator.open(Route.Genre(it.wire)) },
            onCreator = {
                viewModel.onIntent(GameSearchIntent.Opened)
                navigator.open(Route.Profile(it.creator))
            },
        )
    }
}

private class NotingTaps(
    private val taps: GameTaps,
    private val onOpen: () -> Unit,
) : GameTaps by taps {
    override fun open(
        game: Game,
        cover: String?,
        focus: GameFocus?,
    ) {
        onOpen()
        taps.open(game, cover, focus)
    }

    override fun play(game: Game) {
        onOpen()
        taps.play(game)
    }
}

@Composable
internal fun GameSearchScreen(
    state: GameSearchState,
    onIntent: (GameSearchIntent) -> Unit,
    onBack: () -> Unit,
    onGenre: (GameCategory) -> Unit = {},
    onCreator: (Game) -> Unit = {},
    focuses: Boolean = true,
) {
    val grid = rememberLazyGridState()
    val focus = LocalFocusManager.current
    val onGrid: (GameListIntent) -> Unit = { onIntent(GameSearchIntent.Results(it)) }
    // Only the first time: the way back from a game shows the results, not the keyboard.
    var isFirst by rememberSaveable { mutableStateOf(focuses) }
    val focusesNow = remember { isFirst }
    LaunchedEffect(Unit) { isFirst = false }
    LaunchedEffect(grid) { snapshotFlow { grid.isScrollInProgress }.filter { it }.collect { focus.clearFocus() } }
    LaunchedEffect(state.results.changes) { if (state.results.changes > 0) grid.scrollToItem(0) }
    OnvoPage(
        topBar = {
            OnvoTopBar(
                tr("games.search.open"),
                onBack = onBack,
                state = rememberTopBarState(grid),
                titleContent = {
                    SearchField(
                        state.text,
                        { onIntent(GameSearchIntent.Type(it)) },
                        tr("games.search.placeholder"),
                        Modifier.fillMaxWidth(),
                        isLoading = state.isSearching && state.isOnline,
                        focusesOnAppear = focusesNow,
                        onSearch = {
                            focus.clearFocus()
                            onIntent(GameSearchIntent.Submit(it))
                        },
                    )
                },
            ) { if (state.hasWords) FilterButton(state.results, onGrid) }
        },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().imePadding()) {
            val hasLargeText = isLargeText()
            val layout = remember(maxWidth, hasLargeText) { StoreLayout(maxWidth, hasLargeText) }
            PageGrid(layout, padding, grid) {
                wide("top") {
                    Column(Modifier.bleed(layout.margin)) {
                        OfflineBanner(Modifier.padding(horizontal = layout.margin), tr("games.offline.saved"))
                        Announcement(state.results.changes)
                    }
                }
                if (state.hasWords) {
                    found(state, layout, onGrid, onGenre, onCreator)
                } else {
                    start(state, layout, onIntent, onGenre)
                }
            }
        }
    }
}

/** Before the first letter: what this person looked for lately, and the genres. */
private fun LazyGridScope.start(
    state: GameSearchState,
    layout: StoreLayout,
    onIntent: (GameSearchIntent) -> Unit,
    onGenre: (GameCategory) -> Unit,
) {
    if (state.recent.isNotEmpty()) {
        wide("recent") { Recent(state.recent, onIntent, Modifier.bleed(layout.margin), layout) }
    }
    if (state.origin == GameListOrigin.Store) {
        wide("genres") {
            Column(Modifier.padding(top = OnvoSpacing.xs), Arrangement.spacedBy(OnvoSpacing.md)) {
                SectionHeader(tr("games.store.genres"))
                FlowLayout {
                    for (genre in GameCategory.entries) Chip(tr(genre.titleKey), { onGenre(genre) })
                }
            }
        }
    } else if (state.recent.isEmpty()) {
        wide("hint") {
            EmptyState(
                tr(if (state.origin == GameListOrigin.Saved) "games.library.saved" else "games.library.played"),
                Modifier.padding(vertical = OnvoSpacing.xl),
                art = EmptyArt.Search,
                message = tr("games.search.placeholder"),
            )
        }
    }
}

@Composable
private fun Recent(
    words: ImmutableList<String>,
    onIntent: (GameSearchIntent) -> Unit,
    modifier: Modifier,
    layout: StoreLayout,
) = Column(modifier) {
    SectionHeader(tr("games.search.recent"), Modifier.padding(horizontal = layout.margin), trailing = {
        OnvoButton(
            tr("games.search.recent.clear"),
            { onIntent(GameSearchIntent.ForgetAll) },
            kind = ButtonKind.Plain,
            size = ButtonSize.Small,
        )
    })
    for (word in words) {
        Row(
            Modifier
                .fillMaxWidth()
                .pressableRow { onIntent(GameSearchIntent.Submit(word)) }
                .heightIn(min = 52.dp)
                .padding(start = layout.margin, end = layout.margin - 8.dp),
            Arrangement.spacedBy(OnvoSpacing.md),
            Alignment.CenterVertically,
        ) {
            Icon(OnvoIcon.Clock, null, size = 20.dp, tint = OnvoTheme.colors.textSecondary)
            Text(word, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            IconButton(
                OnvoIcon.Close,
                tr("games.search.recent.remove", "query" to word),
                { onIntent(GameSearchIntent.Forget(word)) },
                size = 36.dp,
                tint = OnvoTheme.colors.textSecondary,
            )
        }
    }
}

private fun LazyGridScope.found(
    state: GameSearchState,
    layout: StoreLayout,
    onGrid: (GameListIntent) -> Unit,
    onGenre: (GameCategory) -> Unit,
    onCreator: (Game) -> Unit,
) {
    if (state.results.isFiltered) {
        wide("filters") { ActiveFilters(state.results, onGrid, layout.margin, Modifier.bleed(layout.margin)) }
    }
    if (state.genres.isNotEmpty()) {
        wide("genres") {
            FlowLayout { for (genre in state.genres) Chip(tr(genre.titleKey), { onGenre(genre) }, icon = OnvoIcon.Games) }
        }
    }
    if (state.creators.isNotEmpty() && !state.isSearching) {
        wide("creators") { Creators(state.creators, onCreator, Modifier.bleed(layout.margin), layout) }
    }
    if (state.isSearching &&
        state.results.rows.items
            .isEmpty() &&
        state.quick.isNotEmpty()
    ) {
        // What the phone knows already bridges the time until the server has answered.
        items(state.quick, key = { "search.${it.id}" }, contentType = { "game" }) { GameGridCard(it, "search") }
    } else {
        gameGrid(state.results, "search", layout, onGrid, empty = {})
    }
}

@Composable
private fun Creators(
    games: ImmutableList<Game>,
    onOpen: (Game) -> Unit,
    modifier: Modifier,
    layout: StoreLayout,
) = Column(modifier) {
    Text(
        tr("games.search.creators"),
        Modifier.padding(horizontal = layout.margin).padding(bottom = OnvoSpacing.xs).semantics { heading() },
        style = OnvoTheme.type.headline,
    )
    for (game in games) {
        val creator = game.creatorProfile
        Row(
            Modifier
                .fillMaxWidth()
                .pressableRow { onOpen(game) }
                .padding(horizontal = layout.margin, vertical = OnvoSpacing.sm),
            Arrangement.spacedBy(OnvoSpacing.md),
            Alignment.CenterVertically,
        ) {
            Avatar(creator.avatarUrl, GameWords.creatorName(game), size = 44.dp)
            Column(Modifier.weight(1f)) {
                MemberName(
                    GameWords.creatorName(game),
                    isVerified = creator.isVerified,
                    membershipBadge = creator.membershipBadge,
                    creatorBadge = creator.creatorBadge,
                    badges = creator.badges,
                )
                Text(GameWords.handle(game.creator), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary, maxLines = 1)
            }
            Box { Icon(OnvoIcon.ChevronRight, null, size = 18.dp, tint = OnvoTheme.colors.textTertiary) }
        }
    }
}
