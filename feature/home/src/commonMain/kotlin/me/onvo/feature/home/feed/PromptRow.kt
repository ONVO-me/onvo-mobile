package me.onvo.feature.home.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.pressable
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author

/** What the invitation to write leads to. */
internal class PromptActions(
    val onWrite: () -> Unit = {},
    val onPhoto: () -> Unit = {},
    val onGame: () -> Unit = {},
    val onRoom: () -> Unit = {},
    val onMe: () -> Unit = {},
)

/** The invitation to write something, with the three things one can add right away. */
@Composable
internal fun PromptRow(
    me: Author,
    actions: PromptActions,
    modifier: Modifier = Modifier,
) {
    val isLarge = LocalDensity.current.fontScale > 1.3f
    Row(
        modifier
            .fillMaxWidth()
            .background(OnvoTheme.colors.card, OnvoShape.card)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val profile = tr("feed.a11y.profile", "name" to me.name)
        Box(
            Modifier.size(OnvoSize.touch).pressable(onClick = actions.onMe).semantics { contentDescription = profile },
            contentAlignment = Alignment.Center,
        ) { Avatar(me.avatarUrl, me.name, size = 36.dp) }
        if (isLarge) {
            Column(Modifier.weight(1f)) {
                Words(actions.onWrite, Modifier.fillMaxWidth())
                Row { Additions(actions) }
            }
        } else {
            Words(actions.onWrite, Modifier.weight(1f))
            Additions(actions)
        }
    }
}

@Composable
private fun Words(
    onWrite: () -> Unit,
    modifier: Modifier,
) {
    val label = tr("shell.compose")
    Box(
        modifier.heightIn(min = OnvoSize.touch).pressable(onClick = onWrite).padding(horizontal = OnvoSpacing.xs).semantics {
            contentDescription =
                label
        },
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            tr("feed.prompt.text"),
            style = OnvoTheme.type.callout,
            color = OnvoTheme.colors.textSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun Additions(actions: PromptActions) {
    Row(horizontalArrangement = Arrangement.Start) {
        IconButton(OnvoIcon.Image, tr("replyModal.attach"), actions.onPhoto)
        IconButton(OnvoIcon.Games, tr("feed.prompt.game"), actions.onGame)
        IconButton(OnvoIcon.Door, tr("feed.prompt.room"), actions.onRoom)
    }
}
