package me.onvo.shared.cards.rooms

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.design.components.SeatMeter
import me.onvo.design.components.isLargeText
import me.onvo.design.components.pressableRow
import me.onvo.design.controls.Spinner
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.rooms.Room

/** One open room to choose, for an invitation or a message. */
@Composable
fun OpenRoomRow(
    room: Room,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isCurrent: Boolean = false,
    isLoading: Boolean = false,
    enabled: Boolean = true,
) {
    val texts: @Composable (Modifier) -> Unit = { place ->
        Column(place, Arrangement.spacedBy(2.dp)) {
            Text(
                RoomWords.name(room),
                style = OnvoTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val condition =
                when {
                    room.requiresCode -> "inbox.picker.code" to OnvoIcon.Key
                    room.requiresApproval -> "inbox.picker.approval" to OnvoIcon.Hand
                    else -> null
                }
            if (condition != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(condition.second, null, size = 14.dp, tint = OnvoTheme.colors.textSecondary)
                    Label(tr(condition.first), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
                }
            }
        }
    }
    val seats: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md), verticalAlignment = Alignment.CenterVertically) {
            SeatMeter(room.occupied, room.capacity)
            if (isLoading) {
                Spinner()
            } else if (isCurrent) {
                Icon(OnvoIcon.CheckCircle, null, isSolid = true, size = 22.dp, tint = OnvoTheme.colors.accent)
            }
        }
    }
    val row =
        modifier
            .fillMaxWidth()
            .pressableRow(enabled = enabled && !isLoading, onClick = onClick)
            .semantics { selected = isCurrent }
            .heightIn(min = 56.dp)
            .padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.md)
    if (isLargeText()) {
        Column(row, Arrangement.spacedBy(OnvoSpacing.xs)) {
            texts(Modifier)
            seats()
        }
    } else {
        Row(row, Arrangement.spacedBy(OnvoSpacing.md), Alignment.CenterVertically) {
            texts(Modifier.weight(1f))
            seats()
        }
    }
}
