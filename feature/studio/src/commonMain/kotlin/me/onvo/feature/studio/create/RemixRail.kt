package me.onvo.feature.studio.create

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.design.components.SectionHeader
import me.onvo.design.components.SkeletonGameCard
import me.onvo.design.components.skeleton
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.Haptic
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverImage
import me.onvo.design.text.autoDirection
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.feature.studio.readable

/** Popular games to start an idea from. A tap takes one, and another tap gives it back. */
@Composable
internal fun RemixRail(
    shelf: RemixShelf,
    chosen: String?,
    onPick: (Game) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (shelf == RemixShelf.Hidden) return
    val width = (200.dp * LocalDensity.current.fontScale).coerceIn(200.dp, 290.dp)
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md), Alignment.CenterHorizontally) {
        SectionHeader(tr("studio.create.remix.title"), Modifier.readable(), subtitle = tr("studio.create.remix.note"))
        if (shelf is RemixShelf.Loaded) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = OnvoSpacing.page),
                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
            ) {
                items(shelf.games, key = { it.id }) { RemixCard(it, it.id == chosen, width) { onPick(it) } }
            }
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = OnvoSpacing.page)
                    .skeleton()
                    .clearAndSetSemantics {},
                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
            ) { repeat(2) { SkeletonGameCard(Modifier.width(width)) } }
        }
    }
}

@Composable
private fun RemixCard(
    game: Game,
    isChosen: Boolean,
    width: Dp,
    onClick: () -> Unit,
) {
    val title = game.text(LocalLanguage.current).title
    val label = tr("games.remix") + ", " + title
    Column(
        Modifier
            .width(width)
            .pressable(haptic = Haptic.Select, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                selected = isChosen
            },
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
    ) {
        CoverImage(game.cover, title) {
            if (isChosen) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(OnvoSpacing.sm)
                        .size(32.dp)
                        .background(OnvoTheme.colors.action, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(OnvoIcon.Check, null, size = 18.dp, tint = OnvoTheme.colors.onAction) }
            }
        }
        Text(
            title,
            Modifier.fillMaxWidth().clearAndSetSemantics {},
            style = OnvoTheme.type.label.autoDirection(),
            color = OnvoTheme.colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
