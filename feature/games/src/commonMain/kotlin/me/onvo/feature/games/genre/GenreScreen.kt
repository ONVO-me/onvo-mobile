package me.onvo.feature.games.genre

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.controls.TopBarState
import me.onvo.design.media.ImagePlaceholder
import me.onvo.design.media.OnvoGradient
import me.onvo.design.media.RemoteImage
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
import me.onvo.feature.games.state.StoreLayout
import me.onvo.navigation.LocalNavigator
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** @param category the name of the genre in an address. An unknown one shows the games of "other". */
@Composable
fun GenreRoot(category: String) {
    val genre = GameCategory.entries.firstOrNull { it.wire == category } ?: GameCategory.Other
    val viewModel = koinViewModel<GenreViewModel>(key = "genre/${genre.wire}") { parametersOf(genre) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { viewModel.watch() } }
    GenreScreen(state, viewModel::onIntent, navigator::back)
}

@Composable
internal fun GenreScreen(
    state: GenreState,
    onIntent: (GenreIntent) -> Unit,
    onBack: () -> Unit,
) {
    val grid = rememberLazyGridState()
    val onGrid: (GameListIntent) -> Unit = { onIntent(GenreIntent.Results(it)) }
    val title = tr(state.genre.titleKey)
    val banner = with(LocalDensity.current) { BANNER.toPx() }
    val isScrolled by remember(grid) {
        derivedStateOf { grid.firstVisibleItemIndex > 0 || grid.firstVisibleItemScrollOffset > banner * 0.5f }
    }
    // The bar gets its surface when the large name has left.
    val bar = remember(grid) { TopBarState { if (isScrolled) Float.MAX_VALUE else 0f } }
    OnvoPage(
        topBar = {
            OnvoTopBar(
                title,
                onBack = onBack,
                isOverArt = !isScrolled,
                state = bar,
                titleContent = {
                    if (isScrolled) Text(title, style = OnvoTheme.type.headline, maxLines = 1)
                },
            ) { FilterButton(state.list, onGrid, surface = IconButtonSurface.Plain) }
        },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val hasLargeText = isLargeText()
            val layout = remember(maxWidth, hasLargeText) { StoreLayout(maxWidth, hasLargeText) }
            PullToRefresh(state.isRefreshing, { onIntent(GenreIntent.Refresh) }, topInset = padding.calculateTopPadding()) {
                PageGrid(layout, padding, grid, top = 0.dp) {
                    wide("banner") {
                        Banner(
                            title,
                            state.list.games.firstOrNull { it.cover != null },
                            Modifier.bleed(layout.margin),
                            layout,
                        ) { grid.firstVisibleItemScrollOffset.toFloat() }
                    }
                    val isOffline =
                        !state.isOnline &&
                            state.list.rows.items
                                .isNotEmpty()
                    if (state.list.isFiltered || isOffline) {
                        wide("filters") {
                            Column(Modifier.bleed(layout.margin), Arrangement.spacedBy(OnvoSpacing.md)) {
                                OfflineBanner(Modifier.padding(horizontal = layout.margin), tr("games.offline.saved"))
                                if (state.list.isFiltered) ActiveFilters(state.list, onGrid, layout.margin)
                            }
                        }
                    }
                    gameGrid(state.list, "genre", layout, onGrid, empty = {
                        EmptyState(
                            tr("games.none.title"),
                            Modifier.padding(vertical = OnvoSpacing.xl),
                            art = EmptyArt.Games,
                            message = tr("games.none.body"),
                        ) { OnvoButton(tr("games.library.browse"), onBack) }
                    })
                }
            }
        }
    }
}

/** The art of the first game behind the name of the genre. */
@Composable
private fun Banner(
    title: String,
    game: Game?,
    modifier: Modifier,
    layout: StoreLayout,
    scrolled: () -> Float,
) = Box(modifier.fillMaxWidth()) {
    Box(Modifier.matchParentSize().graphicsLayer { translationY = scrolled() * 0.4f }) {
        RemoteImage(game?.cover, null, Modifier.matchParentSize(), placeholder = ImagePlaceholder.Tone(title, showsInitial = false))
    }
    Box(Modifier.matchParentSize().background(OnvoGradient.artTo(OnvoTheme.colors.canvas)))
    Column {
        Spacer(Modifier.height(BANNER - 60.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = layout.margin), verticalAlignment = Alignment.Bottom) {
            Text(
                title,
                Modifier.weight(1f).padding(bottom = OnvoSpacing.xs).semantics { heading() },
                style = OnvoTheme.type.display,
            )
        }
    }
}

private val BANNER = 264.dp
