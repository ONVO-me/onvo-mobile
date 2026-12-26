package me.onvo.feature.inbox.groups

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import me.onvo.design.controls.pressable
import me.onvo.design.media.CoverImage
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.chats.GroupChat
import me.onvo.domain.games.GameShareKind

/** The latest games and rooms of a group. A tap opens the chat where one was shared. */
@Composable
internal fun SharedGames(
    shares: ImmutableList<GroupChat>,
    onOpen: (GroupChat) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.padding(top = OnvoSpacing.xl), verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
        Text(
            tr("inbox.group.shared"),
            Modifier.padding(horizontal = OnvoSpacing.page).semantics { heading() },
            style = OnvoTheme.type.title2,
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = OnvoSpacing.page),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        ) {
            items(shares, key = { it.lastMessage?.id ?: it.id }) { share ->
                val game = share.lastMessage?.game ?: return@items
                val title = game.title ?: tr("invite.as.game")
                Column(
                    Modifier.width(168.dp).pressable(onClick = { onOpen(share) }, shape = OnvoShape.xl),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CoverImage(game.image, title)
                    Text(title, style = OnvoTheme.type.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (game.kind == GameShareKind.Room) {
                        Text(tr("invite.as.room"), style = OnvoTheme.type.caption, color = OnvoTheme.colors.textSecondary, maxLines = 1)
                    }
                }
            }
        }
    }
}
