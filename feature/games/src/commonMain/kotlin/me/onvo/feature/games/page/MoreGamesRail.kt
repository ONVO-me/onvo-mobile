package me.onvo.feature.games.page

import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.design.components.SectionHeader
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.games.Game
import me.onvo.domain.games.MoreGames
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.shared.cards.game.GameGridCard
import me.onvo.shared.cards.game.GameWords

/** Other games of the same person, or of the same kind when there are none. */
@Composable
internal fun MoreGamesRail(
    game: Game,
    more: MoreGames,
    margin: Dp,
    modifier: Modifier = Modifier,
) {
    if (more.games.isEmpty()) return
    val navigator = LocalNavigator.current
    val list = rememberLazyListState()
    val title = if (more.isFromCreator) tr("games.page.moreFrom", "name" to GameWords.creatorName(game)) else tr("games.more")
    Column(modifier, Arrangement.spacedBy(OnvoSpacing.md)) {
        SectionHeader(title, Modifier.padding(horizontal = margin), actionTitle = tr("games.seeAll"), onAction = {
            navigator.open(if (more.isFromCreator) Route.Profile(game.creator) else Route.Genre(game.category.wire))
        })
        LazyRow(
            state = list,
            contentPadding = PaddingValues(horizontal = margin),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            flingBehavior = rememberSnapFlingBehavior(list),
        ) {
            items(more.games, key = { it.id }) { GameGridCard(it, place = "more-${game.id}", Modifier.width(232.dp)) }
        }
    }
}
