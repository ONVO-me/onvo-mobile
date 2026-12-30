package me.onvo.feature.games.list

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import me.onvo.core.paging.PagedPhase
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.ErrorState
import me.onvo.design.components.LoadMoreFooter
import me.onvo.design.components.SkeletonGameCard
import me.onvo.design.components.skeleton
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.OnvoButton
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.feature.games.state.GameListIntent
import me.onvo.feature.games.state.GameListState
import me.onvo.feature.games.state.StoreLayout
import me.onvo.shared.cards.game.GameGridCard

/** Something as wide as the grid. */
internal fun LazyGridScope.wide(
    key: String,
    content: @Composable () -> Unit,
) = item(key, { GridItemSpan(maxLineSpan) }, key) { content() }

/**
 * The games of a list with everything that can stand in their place: skeletons, an error, no
 * match, and what [empty] says about a list that has nothing at all.
 */
internal fun LazyGridScope.gameGrid(
    list: GameListState,
    place: String,
    layout: StoreLayout,
    onIntent: (GameListIntent) -> Unit,
    empty: @Composable () -> Unit,
    skeleton: @Composable () -> Unit = { SkeletonGameCard(Modifier.skeleton()) },
    card: @Composable (Game) -> Unit = { GameGridCard(it, place) },
) {
    val rows = list.rows
    val phase = rows.phase
    when {
        rows.items.isEmpty() && phase is PagedPhase.Failed ->
            wide("$place.failed") {
                ErrorState(phase.error, Modifier.padding(vertical = OnvoSpacing.xl), onRetry = { onIntent(GameListIntent.Retry) })
            }

        rows.items.isEmpty() && (phase != PagedPhase.Loaded || list.isChanging) ->
            items(layout.columns * SKELETON_LINES, key = { "$place.skeleton.$it" }, contentType = { "skeleton" }) { skeleton() }

        list.games.isEmpty() && !rows.hasMore ->
            wide("$place.empty") { if (list.isNarrowed || list.query.text != list.base.text) NoMatches(list, onIntent) else empty() }

        else -> {
            items(list.games, key = { "$place.${it.id}" }, contentType = { "game" }) { game ->
                val alphaState = animateFloatAsState(if (list.isChanging) 0.45f else 1f, OnvoTheme.motion.fade(), label = "changing")
                LaunchedEffect(game.id, rows.items.size) { onIntent(GameListIntent.Reached(game)) }
                Box(Modifier.animateItem().graphicsLayer { alpha = alphaState.value }) { card(game) }
            }
            wide("$place.end") { End(list, onIntent) }
        }
    }
}

@Composable
private fun NoMatches(
    list: GameListState,
    onIntent: (GameListIntent) -> Unit,
) = EmptyState(
    tr("games.none.title"),
    Modifier.padding(vertical = OnvoSpacing.xl),
    art = EmptyArt.Search,
    message = tr("games.none.body"),
    action =
        if (list.isNarrowed) {
            { OnvoButton(tr("games.filters.clear"), { onIntent(GameListIntent.ClearFilters) }, kind = ButtonKind.Secondary) }
        } else {
            null
        },
)

/**
 * The next page is on its way. Wishes are sorted out on the phone, so a page can bring nothing to
 * show. After a few of those the person decides.
 */
@Composable
private fun End(
    list: GameListState,
    onIntent: (GameListIntent) -> Unit,
) {
    val rows = list.rows
    val sifts = list.extras.isActive
    var dry by remember(list.games.size, list.extras, list.query) { mutableIntStateOf(0) }
    val isPaused = sifts && rows.hasMore && !rows.isLoadingMore && dry >= DRY_PAGES
    LaunchedEffect(sifts, rows.items.size, list.games.size) {
        if (sifts && rows.hasMore && rows.moreError == null && dry < DRY_PAGES) {
            dry += 1
            onIntent(GameListIntent.LoadMore)
        }
    }
    Column(Modifier.fillMaxWidth(), Arrangement.Center, Alignment.CenterHorizontally) {
        if (isPaused) {
            OnvoButton(
                tr("games.filters.further"),
                {
                    dry = 0
                    onIntent(GameListIntent.LoadMore)
                },
                Modifier.padding(vertical = OnvoSpacing.lg),
                kind = ButtonKind.Secondary,
            )
        } else {
            LoadMoreFooter(rows, { onIntent(GameListIntent.Retry) })
        }
    }
}

private const val SKELETON_LINES = 4
private const val DRY_PAGES = 4
