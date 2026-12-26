package me.onvo.feature.player.room

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import me.onvo.design.components.Card
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.InfoNote
import me.onvo.design.components.NoteTone
import me.onvo.design.components.SectionHeader
import me.onvo.design.components.SkeletonList
import me.onvo.design.components.SkeletonRow
import me.onvo.design.components.pressableRow
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.Label
import me.onvo.design.text.tabular
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.player.ui.PlayerIntent
import me.onvo.feature.player.ui.PlayerText
import me.onvo.play.contract.RoomListing

/** Rooms anybody can find. A tap opens the invitation, it never enters at once. */
@Composable
internal fun PublicRooms(
    rooms: RoomFormState.Rooms,
    onIntent: (PlayerIntent) -> Unit,
) {
    LaunchedEffect(Unit) {
        while (true) {
            onIntent(PlayerIntent.RefreshRooms(isAutomatic = true))
            delay(ROOM_REFRESH)
        }
    }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md)) {
        SectionHeader(tr("player.rooms.title")) {
            IconButton(
                OnvoIcon.Refresh,
                tr("player.rooms.refresh"),
                { onIntent(PlayerIntent.RefreshRooms()) },
                surface = IconButtonSurface.Fill,
                size = 34.dp,
            )
        }
        val swap = OnvoTheme.motion.swap()
        AnimatedContent(rooms, Modifier.fillMaxWidth(), { swap }, contentKey = { it::class }, label = "rooms") { shown ->
            when (shown) {
                RoomFormState.Rooms.Loading -> {
                    val loading = tr("player.rooms.loading")
                    SkeletonList(
                        3,
                        Modifier.clearAndSetSemantics { contentDescription = loading },
                    ) { SkeletonRow(avatar = 0.dp, margin = 0.dp) }
                }
                RoomFormState.Rooms.Failed ->
                    InfoNote(
                        tr("player.rooms.failed"),
                        icon = OnvoIcon.Alert,
                        tone = NoteTone.Warning,
                        actionTitle = tr("player.profile.retry"),
                        onAction = { onIntent(PlayerIntent.RefreshRooms()) },
                    )
                is RoomFormState.Rooms.Loaded ->
                    if (shown.list.isEmpty()) {
                        NoRooms()
                    } else {
                        GroupedSection(isRaised = true) {
                            for (room in shown.list) key(room.id) { PublicRoomRow(room) { onIntent(PlayerIntent.OpenInvite(room)) } }
                        }
                    }
            }
        }
        // Reading the clipboard only after this tap. The system tells the person about it.
        PasteLink(onIntent)
    }
}

@Composable
private fun NoRooms() = Card(Modifier.fillMaxWidth(), isRaised = true) {
    Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md), verticalAlignment = Alignment.CenterVertically) {
        Icon(OnvoIcon.Globe, null, size = 22.dp, tint = OnvoTheme.colors.textSecondary)
        Text(tr("player.rooms.empty"), color = OnvoTheme.colors.textSecondary, style = OnvoTheme.type.callout)
    }
}

@Composable
private fun PasteLink(onIntent: (PlayerIntent) -> Unit) = OnvoButton(tr("player.entry.pasteLink"), {
    onIntent(PlayerIntent.PasteInvite)
}, icon = OnvoIcon.Link, kind = ButtonKind.Secondary, fullWidth = true)

@Composable
private fun PublicRoomRow(
    room: RoomListing,
    onClick: () -> Unit,
) = Row(
    Modifier
        .fillMaxWidth()
        .pressableRow(enabled = room.hasOpenSeat, onClick = onClick)
        .heightIn(min = 56.dp)
        .graphicsLayer { alpha = if (room.hasOpenSeat) 1f else 0.5f }
        .padding(horizontal = OnvoSpacing.lg, vertical = 10.dp),
    Arrangement.spacedBy(OnvoSpacing.md),
    Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
        Label(
            PlayerText.roomName(room),
            style = OnvoTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
            color = OnvoTheme.colors.text,
        )
        Text(
            PlayerText.limits(room).ifEmpty { tr("player.facts.open") },
            color = OnvoTheme.colors.textSecondary,
            style = OnvoTheme.type.meta,
        )
    }
    val spoken = tr("player.a11y.people", "count" to room.playing)
    Text(
        PlayerText.fraction(room.playing, room.capacity),
        Modifier.clearAndSetSemantics { contentDescription = spoken },
        color = OnvoTheme.colors.accent,
        style = OnvoTheme.type.label.tabular(),
    )
    Icon(OnvoIcon.ChevronRight, null, size = 18.dp, tint = OnvoTheme.colors.textTertiary)
}
