package me.onvo.feature.rooms.parts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.core.paging.PagedState
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.ErrorState
import me.onvo.design.components.LoadMoreFooter
import me.onvo.design.components.SkeletonBox
import me.onvo.design.components.SkeletonLine
import me.onvo.design.components.SkeletonList
import me.onvo.design.components.skeleton
import me.onvo.design.media.CoverImage
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.shared.cards.game.GameWords

/** A game in a list to choose from. */
@Composable
fun ChoiceGameRow(
    game: Game,
    modifier: Modifier = Modifier,
    margin: Dp = OnvoSpacing.page,
    accessory: @Composable () -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = margin, vertical = OnvoSpacing.sm),
        Arrangement.spacedBy(OnvoSpacing.md),
        Alignment.CenterVertically,
    ) {
        CoverImage(game.cover, GameWords.title(game), Modifier.width(80.dp), radius = OnvoRadius.md)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(GameWords.title(game), style = OnvoTheme.type.headline, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(GameWords.players(game), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
        }
        accessory()
    }
}

@Composable
fun ChoiceGameRowSkeleton(modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.page),
        Arrangement.spacedBy(OnvoSpacing.md),
        Alignment.CenterVertically,
    ) {
        SkeletonBox(Modifier.size(80.dp, 45.dp), OnvoRadius.md)
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            SkeletonLine(width = 150.dp)
            SkeletonLine(width = 80.dp, height = 10.dp)
        }
    }
}

/** The rows of a search for a multiplayer game with all of its states. Each use brings its own row. */
fun LazyListScope.gameChoices(
    state: PagedState<Game>,
    onRetry: () -> Unit,
    onMore: () -> Unit,
    row: @Composable (Game) -> Unit,
) {
    when {
        state.items.isNotEmpty() -> {
            items(state.items, key = { "game/${it.id}" }, contentType = { "game" }) { row(it) }
            item("more") { LoadMoreFooter(state, onMore) }
        }
        state.isEmpty -> item("none") { EmptyState(tr("rooms.filter.noGames"), art = EmptyArt.Search) }
        state.error != null -> item("error") { ErrorState(state.error, onRetry = onRetry) }
        else -> item("loading") { SkeletonList(7, Modifier.skeleton().padding(top = OnvoSpacing.sm)) { ChoiceGameRowSkeleton() } }
    }
}
