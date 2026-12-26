package me.onvo.feature.player.room

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.onvo.design.components.Card
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.player.launch.LaunchProgress
import me.onvo.feature.player.launch.WaitStatus
import me.onvo.feature.player.session.RoomEntryState
import me.onvo.feature.player.sheet.PanelPage
import me.onvo.feature.player.sheet.PanelPrompts
import me.onvo.feature.player.ui.PlayerIntent
import me.onvo.feature.player.ui.PlayerState
import me.onvo.feature.player.ui.PlayerText

private enum class RoomPage { Entry, Invite, Waiting, Lobby }

/** The room: the way in, the wait, or the room itself. */
@Composable
internal fun RoomTab(
    state: PlayerState,
    prompts: PanelPrompts,
    onIntent: (PlayerIntent) -> Unit,
) {
    val page =
        when {
            state.room != null -> RoomPage.Lobby
            state.session.entry.isBusy -> RoomPage.Waiting
            state.form.invite != null -> RoomPage.Invite
            else -> RoomPage.Entry
        }
    val swap = OnvoTheme.motion.swap()
    Column(Modifier.fillMaxWidth()) {
        AnimatedContent(page, Modifier.weight(1f).fillMaxWidth(), { swap }, label = "room") { shown ->
            when (shown) {
                RoomPage.Lobby -> state.room?.let { RoomLobby(state, it, prompts, onIntent) }
                RoomPage.Waiting -> PanelPage { WaitingCard(state.session.entry, onIntent) }
                RoomPage.Invite -> state.form.invite?.let { PanelPage { InviteCard(state, it, onIntent) } }
                RoomPage.Entry -> PanelPage { RoomEntry(state, onIntent) }
            }
        }
        if (page == RoomPage.Entry && state.session.hasAccount) CreateRoomBar(state, onIntent)
    }
}

/**
 * The way into a new room. It stays in sight at the bottom of the sheet, because the form is
 * longer than the sheet and most people change nothing in it.
 */
@Composable
private fun CreateRoomBar(
    state: PlayerState,
    onIntent: (PlayerIntent) -> Unit,
) = Column(
    Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.md),
    Arrangement.spacedBy(OnvoSpacing.sm),
) {
    EntryError(state, onIntent)
    OnvoButton(tr("player.entry.create"), {
        onIntent(PlayerIntent.CreateRoom)
    }, icon = OnvoIcon.Plus, size = ButtonSize.Large, fullWidth = true)
}

/** Replaces the form while the room decides. Closing the sheet does not cancel anything. */
@Composable
private fun WaitingCard(
    entry: RoomEntryState,
    onIntent: (PlayerIntent) -> Unit,
) = Card(Modifier.fillMaxWidth(), padding = OnvoSpacing.xl, isRaised = true) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.lg), Alignment.CenterHorizontally) {
        Box(Modifier.width(120.dp)) { LaunchProgress(null, Modifier.fillMaxWidth()) }
        if (entry is RoomEntryState.Waiting) {
            WaitStatus(entry)
        } else {
            Text(PlayerText.wait(entry).first, color = OnvoTheme.colors.text, style = OnvoTheme.type.headline, textAlign = TextAlign.Center)
        }
        Text(
            tr("player.wait.keepPlaying"),
            color = OnvoTheme.colors.textTertiary,
            style = OnvoTheme.type.meta,
            textAlign = TextAlign.Center,
        )
        OnvoButton(tr("player.wait.cancel"), { onIntent(PlayerIntent.CancelEntry) }, kind = ButtonKind.Secondary)
    }
}
