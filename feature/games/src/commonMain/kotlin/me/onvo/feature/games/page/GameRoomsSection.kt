package me.onvo.feature.games.page

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.core.state.LoadState
import me.onvo.design.components.ActionRow
import me.onvo.design.components.Card
import me.onvo.design.components.FactPill
import me.onvo.design.components.Hint
import me.onvo.design.components.InfoNote
import me.onvo.design.components.PillSurface
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.SeatMeter
import me.onvo.design.components.SectionHeader
import me.onvo.design.components.cardSurface
import me.onvo.design.components.isLargeText
import me.onvo.design.components.pressableRow
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.contextMenu
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.Game
import me.onvo.domain.rooms.RoomItem
import me.onvo.domain.rooms.RoomMark
import me.onvo.domain.rooms.roomOrder
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import me.onvo.shared.cards.rooms.RoomJoinButton
import me.onvo.shared.cards.rooms.RoomRowSkeleton
import me.onvo.shared.cards.rooms.RoomTaps
import me.onvo.shared.cards.rooms.RoomWords
import me.onvo.shared.cards.rooms.icon
import me.onvo.shared.cards.rooms.roomMenu
import me.onvo.shared.cards.rooms.roomTaps

/** Rooms that play this game right now, and the way to open one. */
@Composable
internal fun GameRoomsSection(
    state: GamePageState,
    game: Game,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val navigator = LocalNavigator.current
    val taps = roomTaps()
    val answer = state.rooms
    // Rooms somebody can enter come first, like in the directory.
    val rooms = (answer as? LoadState.Loaded)?.content.orEmpty().sortedWith(roomOrder)
    val host = { navigator.asMember(SignInReason.Host) { navigator.present(Sheet.CreateRoom(game.id)) } }
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md)) {
        SectionHeader(
            tr("rooms.title"),
            count = rooms.size.takeIf { it > 0 },
            trailing =
                if (rooms.isEmpty()) {
                    null
                } else {
                    { OnvoButton(tr("rooms.create"), host, icon = OnvoIcon.Plus, kind = ButtonKind.Secondary, size = ButtonSize.Small) }
                },
        )
        when {
            answer is LoadState.Failed ->
                InfoNote(tr("rooms.error"), icon = OnvoIcon.Alert, actionTitle = tr("rooms.retry"), onAction = onRetry)
            rooms.isNotEmpty() -> {
                if (!state.isMember && !game.allowsGuests) Hint(tr("rooms.game.signIn"), icon = OnvoIcon.Lock)
                Column(Modifier.cardSurface().animateContentSize(OnvoTheme.motion.layout()).padding(vertical = 6.dp)) {
                    rooms.take(MOST_ROOMS).forEach { room -> key(room.id) { SeatRow(state, RoomItem(game, room), taps) } }
                    if (rooms.size > MOST_ROOMS) {
                        ActionRow(tr("rooms.seeAll"), { navigator.open(Route.Rooms(game.id)) }, accessory = RowAccessory.Chevron)
                    }
                }
            }
            // A link has few rooms, so waiting for them is not worth a skeleton.
            answer is LoadState.Loaded || game.isLink -> Invitation(state, game, host)
            else -> Column { repeat(2) { RoomRowSkeleton() } }
        }
    }
}

/** Nobody plays together yet, so the card says how to start. */
@Composable
private fun Invitation(
    state: GamePageState,
    game: Game,
    onHost: () -> Unit,
) = Card {
    val key =
        when {
            !game.isLink -> "rooms.game.empty"
            state.isMember -> "rooms.game.link.host"
            else -> "rooms.game.link.signIn"
        }
    Text(tr(key), style = OnvoTheme.type.callout, color = OnvoTheme.colors.textSecondary)
    OnvoButton(tr(if (state.isMember) "rooms.create" else "rooms.signInToHost"), onHost, icon = OnvoIcon.Plus, kind = ButtonKind.Secondary)
}

/** One room: name, seats and how to get in. A tap shows the room and never enters by itself. */
@Composable
private fun SeatRow(
    state: GamePageState,
    item: RoomItem,
    taps: RoomTaps,
) {
    val room = item.room
    val isLarge = isLargeText()
    val open = { taps.open(item) }
    val spoken = RoomWords.spoken(item, room.id == state.currentRoom)
    val base =
        Modifier
            .fillMaxWidth()
            .contextMenu(roomMenu(item, taps), header = room.name)
            .pressableRow(actionLabel = tr("rooms.a11y.open"), onClick = open)
            .heightIn(min = 64.dp)
            .padding(horizontal = OnvoSpacing.lg, vertical = 10.dp)
    val words: @Composable (Modifier) -> Unit = { place ->
        Column(place.clearAndSetSemantics { contentDescription = spoken }, Arrangement.spacedBy(7.dp)) {
            Text(
                RoomWords.name(room),
                style = OnvoTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
                color = OnvoTheme.colors.text,
                maxLines = if (isLarge) 3 else 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                SeatMeter(room.occupied, room.capacity)
                // The button says "full" and "locked".
                RoomMark.of(room)?.takeIf { it == RoomMark.Approval || it == RoomMark.Code }?.let {
                    FactPill(tr(it.titleKey), icon = it.icon, surface = PillSurface.Plain)
                }
            }
        }
    }
    val button: @Composable () -> Unit = { state.action(room)?.let { RoomJoinButton(it, open, isShort = true, fullWidth = isLarge) } }
    if (isLarge) {
        Column(base, Arrangement.spacedBy(OnvoSpacing.md)) {
            words(Modifier.fillMaxWidth())
            button()
        }
    } else {
        Row(base, Arrangement.spacedBy(OnvoSpacing.md), Alignment.CenterVertically) {
            words(Modifier.weight(1f))
            button()
        }
    }
}

private const val MOST_ROOMS = 5
