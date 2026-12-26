package me.onvo.feature.profile.page

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.LiveDot
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.media.AvatarStack
import me.onvo.design.media.OnvoGradient
import me.onvo.design.media.StackPerson
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoColors
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.domain.rooms.RoomAction
import me.onvo.feature.profile.page.ProfileContract.Presence
import me.onvo.shared.cards.game.GameCover

/** The public room somebody plays in right now. */
@Composable
internal fun PresenceCard(
    presence: Presence,
    person: Author,
    isSelf: Boolean,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val room = presence.room.room
    val status = presence.status(isSelf)
    val seats = tr("rooms.seats", "occupied" to room.occupied, "capacity" to room.capacity)
    val spoken = "$status. ${presence.game.title}, ${room.name}. $seats"
    Column(
        modifier
            .fillMaxWidth()
            .pressable(onClick = onOpen, shape = OnvoShape.xxl)
            .semantics(mergeDescendants = true) { contentDescription = spoken }
            .clip(OnvoShape.xxl)
            .background(OnvoTheme.colors.card),
    ) {
        GameCover(presence.game, radius = 0.dp, showsPlayers = false) {
            Row(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(OnvoGradient.ArtBottom)
                    .padding(OnvoSpacing.md),
                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(person.avatarUrl, person.name, size = 34.dp)
                LiveDot(color = OnvoColors.Lemon)
                Label(status, Modifier.weight(1f), OnvoTheme.type.meta, Color.White)
                Icon(OnvoIcon.People, null, size = 16.dp, tint = Color.White)
                Label(OnvoFormat.leftToRight("${room.occupied}/${room.capacity}"), style = OnvoTheme.type.meta, color = Color.White)
            }
        }
        val words: @Composable ColumnScope.() -> Unit = {
            Text(room.name, color = OnvoTheme.colors.text, style = OnvoTheme.type.headline, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                presence.game.title,
                color = OnvoTheme.colors.textSecondary,
                style = OnvoTheme.type.meta,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (isLargeText()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
                words()
                JoinButton(presence.action, onOpen)
            }
        } else {
            Row(
                Modifier.padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp), content = words)
                JoinButton(presence.action, onOpen)
            }
        }
    }
}

@Composable
private fun Presence.status(isSelf: Boolean): String = when {
    isSelf -> tr("rooms.state.yours")
    room.hosting -> tr("rooms.presence.hosting")
    else -> tr("rooms.presence.playing")
}

/** What this person can do with the room, also in the bar once its card has scrolled away. */
@Composable
internal fun JoinButton(
    action: RoomAction,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) = OnvoButton(
    title = tr(action.titleKey(isShort = true)),
    onClick = onOpen,
    modifier = modifier,
    kind = if (action.isEnabled) ButtonKind.Inverse else ButtonKind.Secondary,
    size = ButtonSize.Small,
    enabled = action.isEnabled,
)

/** People who wait for an answer. The whole list is one tap away. */
@Composable
internal fun RequestsRow(
    people: List<Author>,
    hasMore: Boolean,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val count = "${people.size}${if (hasMore) "+" else ""}"
    Row(
        modifier
            .fillMaxWidth()
            .pressable(onClick = onOpen, shape = OnvoShape.xl)
            .clip(OnvoShape.xl)
            .background(OnvoTheme.colors.card)
            .heightIn(min = 60.dp)
            .padding(horizontal = 14.dp, vertical = OnvoSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AvatarStack(people.take(3).map { StackPerson(it.id, it.name, it.avatarUrl) }, size = 32.dp, border = OnvoTheme.colors.card)
        Column(Modifier.weight(1f)) {
            Text(tr("privacy.requests"), color = OnvoTheme.colors.text, style = OnvoTheme.type.label)
            Text(
                people.first().name,
                color = OnvoTheme.colors.textSecondary,
                style = OnvoTheme.type.meta,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Label(count, style = OnvoTheme.type.label, color = OnvoTheme.colors.text)
        Icon(OnvoIcon.ChevronRight, null, size = 18.dp, tint = OnvoTheme.colors.textTertiary)
    }
}

/** The invitation to write something, above the own posts. */
@Composable
internal fun PromptRow(
    me: Author,
    onWrite: () -> Unit,
    onPhoto: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .background(OnvoTheme.colors.card, OnvoShape.card)
            .padding(start = OnvoSpacing.md, end = 6.dp, top = 6.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(me.avatarUrl, me.name, size = 38.dp)
        Box(
            Modifier.weight(1f).heightIn(min = OnvoSize.touch).pressable(onClick = onWrite, shape = OnvoShape.md),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(tr("feed.prompt.text"), color = OnvoTheme.colors.textSecondary, style = OnvoTheme.type.callout)
        }
        IconButton(OnvoIcon.Image, tr("replyModal.attach"), onPhoto)
    }
}
