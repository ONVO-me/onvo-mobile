package me.onvo.feature.profile.page

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.design.components.LoadMoreFooter
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.glass.GlassVariant
import me.onvo.design.glass.glass
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoColors
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.games.Game
import me.onvo.feature.profile.page.ProfileContract.GamesList
import me.onvo.shared.cards.game.GameGridCard

/** How many games fit next to each other. */
internal fun gameColumns(
    width: Dp,
    fontScale: Float,
): Int = if (fontScale >= 1.5f) 1 else ((minOf(width, OnvoSize.wide) - OnvoSpacing.page) / (158.dp + OnvoSpacing.lg)).toInt().coerceIn(1, 6)

/** The games of this person, the pinned one first. They share the list with the header, so they come in rows. */
internal fun LazyListScope.gameRows(
    games: ProfileGames,
    list: GamesList,
    columns: Int,
    isSelf: Boolean,
    onShown: (String) -> Unit,
    onMore: () -> Unit,
    onPin: (Game, Boolean) -> Unit,
) {
    val rows = games.shown.chunked(columns)
    items(rows.size, key = { "games/${rows[it].first().id}" }, contentType = { "games" }) { index ->
        val row = rows[index]
        LaunchedEffect(row.last().id, rows.size) { onShown(row.last().id) }
        Row(
            Modifier
                .fillMaxWidth()
                .wrapContentWidth()
                .widthIn(max = OnvoSize.wide)
                .padding(horizontal = OnvoSpacing.page)
                .padding(top = if (index == 0) OnvoSpacing.lg else OnvoSpacing.xl),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
        ) {
            for (game in row) {
                Box(Modifier.weight(1f)) {
                    GameGridCard(game, place = "profile-games")
                    PinMark(game, game.id == games.pinned, isSelf) { onPin(game, it) }
                }
            }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    item(key = "games-end", contentType = "end") { LoadMoreFooter(list.hasMore, list.moreError, onMore) }
}

@Composable
private fun BoxScope.PinMark(
    game: Game,
    isPinned: Boolean,
    isSelf: Boolean,
    onPin: (Boolean) -> Unit,
) {
    if (isSelf) {
        IconButton(
            OnvoIcon.Pin,
            "${tr(if (isPinned) "profile.games.unpin" else "profile.games.pin")}, ${game.title}",
            { onPin(!isPinned) },
            Modifier.align(Alignment.TopStart).padding(3.dp),
            surface = IconButtonSurface.GlassClear,
            isOn = isPinned,
            tint = if (isPinned) OnvoColors.Lemon else null,
            size = 34.dp,
        )
    } else if (isPinned) {
        Box(
            Modifier
                .align(Alignment.TopStart)
                .padding(9.dp)
                .size(32.dp)
                .glass(GlassVariant.Clear),
            contentAlignment = Alignment.Center,
        ) {
            Icon(OnvoIcon.Pin, tr("profile.games.pinnedMark"), isSolid = true, size = 16.dp, tint = OnvoColors.Lemon)
        }
    }
}
