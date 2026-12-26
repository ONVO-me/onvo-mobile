package me.onvo.shared.cards.rooms

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.design.components.FactPill
import me.onvo.design.components.PillSurface
import me.onvo.design.components.SeatMeter
import me.onvo.design.components.SkeletonBox
import me.onvo.design.components.SkeletonLine
import me.onvo.design.components.isLargeText
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.pressable
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverAspect
import me.onvo.design.media.CoverImage
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.rooms.Room
import me.onvo.domain.rooms.RoomAction
import me.onvo.domain.rooms.RoomItem
import me.onvo.domain.rooms.RoomMark
import me.onvo.shared.cards.cardServices
import me.onvo.shared.cards.game.GameWords
import me.onvo.shared.cards.game.cardVoice

/** A public room with its cover on top, for grids and rails. A tap opens its preview; nothing joins from here. */
@Composable
fun RoomCard(
    item: RoomItem,
    modifier: Modifier = Modifier,
    taps: RoomTaps = roomTaps(),
) {
    val isLarge = isLargeText()
    val open = { taps.open(item) }
    val isInside = taps.isInside(item)
    Column(
        modifier
            .cardVoice(RoomWords.spoken(item, isInside), roomMenu(item, taps), item.room.name, open, tr("rooms.a11y.open"))
            .pressable(onClick = open),
        Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        CoverImage(item.game.cover, GameWords.title(item.game), Modifier.fillMaxWidth()) {
            RoomChip(item.room, Modifier.align(Alignment.TopStart).padding(10.dp), isInside)
            FactPill(RoomWords.seats(item.room), Modifier.align(Alignment.BottomEnd).padding(10.dp), OnvoIcon.People, PillSurface.OnArt)
        }
        if (isLarge) {
            RoomNames(item, taps)
            RoomJoinButton(taps.action(item), open, size = ButtonSize.Regular, fullWidth = true)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md), verticalAlignment = Alignment.CenterVertically) {
                RoomNames(item, taps, Modifier.weight(1f)) {
                    SeatMeter(item.room.occupied, item.room.capacity, showsText = false)
                }
                RoomJoinButton(taps.action(item), open)
            }
        }
    }
}

/** The same room in a list, with its cover at the side. */
@Composable
fun RoomRow(
    item: RoomItem,
    modifier: Modifier = Modifier,
    taps: RoomTaps = roomTaps(),
) {
    // A cover beside large text would leave no room for the names.
    if (isLargeText()) return RoomCard(item, modifier.padding(vertical = OnvoSpacing.sm), taps)
    val open = { taps.open(item) }
    val isInside = taps.isInside(item)
    Row(
        modifier
            .fillMaxWidth()
            .cardVoice(RoomWords.spoken(item, isInside), roomMenu(item, taps), item.room.name, open, tr("rooms.a11y.open"))
            .pressable(onClick = open)
            .padding(vertical = OnvoSpacing.sm),
        Arrangement.spacedBy(OnvoSpacing.md),
        Alignment.CenterVertically,
    ) {
        CoverImage(item.game.cover, GameWords.title(item.game), Modifier.width(96.dp), radius = OnvoRadius.lg)
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            RoomNames(item, taps)
            // The button already says "locked" and "full".
            val mark = RoomMark.of(item.room)?.takeIf { !isInside && it != RoomMark.Full && it != RoomMark.Locked }
            Label(
                GameWords.line(RoomWords.seats(item.room), mark?.let { tr(it.titleKey) }),
                style = OnvoTheme.type.caption,
                color = OnvoTheme.colors.textTertiary,
            )
        }
        RoomJoinButton(taps.action(item), open, isShort = true)
    }
}

@Composable
private fun RoomNames(
    item: RoomItem,
    taps: RoomTaps,
    modifier: Modifier = Modifier,
    beside: (@Composable () -> Unit)? = null,
) {
    Column(modifier, Arrangement.spacedBy(3.dp)) {
        Text(
            RoomWords.name(item.room),
            style = OnvoTheme.type.headline,
            maxLines = if (isLargeText()) 3 else 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
            Text(
                GameWords.title(item.game),
                Modifier.weight(1f, fill = false).pressable({ taps.openGame(item) }).padding(vertical = 2.dp),
                style = OnvoTheme.type.meta,
                color = OnvoTheme.colors.textSecondary,
                maxLines = if (isLargeText()) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
            beside?.invoke()
        }
    }
}

/** Why a room is harder to enter, on its cover. Open rooms have none. */
@Composable
fun RoomChip(
    room: Room,
    modifier: Modifier = Modifier,
    isInside: Boolean = false,
) {
    val mark = RoomMark.of(room)
    when {
        isInside -> FactPill(tr("rooms.state.yours"), modifier, OnvoIcon.Door, PillSurface.OnArt)
        mark != null -> FactPill(tr(mark.titleKey), modifier, mark.icon, PillSurface.OnArt)
    }
}

/** Join is lemon and a request is quiet, so the seats that are free right now stand out. */
@Composable
fun RoomJoinButton(
    action: RoomAction,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isShort: Boolean = false,
    size: ButtonSize = ButtonSize.Small,
    fullWidth: Boolean = false,
) {
    val network = cardServices()?.network
    val isOnline = network?.isOnline?.collectAsStateWithLifecycle()?.value ?: true
    val isPrimary = action is RoomAction.Join || action == RoomAction.Back || action.isOwnSeat
    OnvoButton(
        tr(action.titleKey(isShort)),
        onClick,
        modifier,
        kind = if (isPrimary) ButtonKind.Primary else ButtonKind.Secondary,
        size = size,
        fullWidth = fullWidth,
        enabled = action.isEnabled && (isOnline || !action.enters),
    )
}

/** The shape of a [RoomCard] while the first rooms load. */
@Composable
fun RoomCardSkeleton(modifier: Modifier = Modifier) {
    Column(modifier, Arrangement.spacedBy(OnvoSpacing.md)) {
        SkeletonBox(Modifier.fillMaxWidth().aspectRatio(CoverAspect.Wide), OnvoRadius.xl)
        RoomLinesSkeleton()
    }
}

/** The shape of a [RoomRow]. */
@Composable
fun RoomRowSkeleton(modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(vertical = OnvoSpacing.sm),
        Arrangement.spacedBy(OnvoSpacing.md),
        Alignment.CenterVertically,
    ) {
        SkeletonBox(Modifier.size(96.dp, 54.dp), OnvoRadius.lg)
        RoomLinesSkeleton(Modifier.weight(1f))
    }
}

@Composable
private fun RoomLinesSkeleton(modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md), Alignment.CenterVertically) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(9.dp)) {
            SkeletonLine(width = 140.dp)
            SkeletonLine(width = 96.dp, height = 10.dp)
        }
        SkeletonBox(Modifier.size(56.dp, 34.dp), 17.dp)
    }
}
