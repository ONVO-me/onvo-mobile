package me.onvo.feature.player.room

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.Hint
import me.onvo.design.components.InfoNote
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.haptics.Haptic
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.Label
import me.onvo.design.text.tabular
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.player.notices.CountdownText
import me.onvo.feature.player.notices.rememberNow
import me.onvo.feature.player.session.PlayerWords
import me.onvo.feature.player.sheet.AdaptiveRow
import me.onvo.feature.player.sheet.PanelPage
import me.onvo.feature.player.sheet.PanelPrompts
import me.onvo.feature.player.sheet.PanelTitle
import me.onvo.feature.player.ui.PlayerIntent
import me.onvo.feature.player.ui.PlayerReport
import me.onvo.feature.player.ui.PlayerState
import me.onvo.feature.player.ui.PlayerText
import me.onvo.feature.player.ui.rememberIs24Hour
import me.onvo.play.contract.RoomCommand
import me.onvo.play.contract.RoomJoinRequest
import me.onvo.play.contract.RoomPermission
import me.onvo.play.contract.RoomPolicy
import me.onvo.play.contract.RoomSnapshot

/** The room from the inside: who is here, who wants in, and what this player may change. */
@Composable
internal fun RoomLobby(
    state: PlayerState,
    room: RoomSnapshot,
    prompts: PanelPrompts,
    onIntent: (PlayerIntent) -> Unit,
) = PanelPage {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.lg)) {
        LobbyHeader(room)
        LobbyAccess(state, room, onIntent)
    }
    if (room.requests.isNotEmpty()) JoinRequests(state, room, onIntent)
    if (room.canSwitchGame) SwitchGameRow(state, onIntent)
    VoiceBox(state, room, onIntent)
    PeopleList(state, room, prompts, onIntent)
    if (room.isHost) RoomControls(state, room, onIntent)
    RoomExit(state, room, prompts, onIntent)
}

@Composable
private fun LobbyHeader(room: RoomSnapshot) {
    val listing = room.listing
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(5.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
            PanelTitle(PlayerText.roomName(listing), Modifier.weight(1f).alignByBaseline())
            val seats = tr("player.facts.seats", "occupied" to listing.occupied, "capacity" to listing.capacity)
            Text(
                PlayerText.fraction(listing.occupied, listing.capacity),
                Modifier.alignByBaseline().clearAndSetSemantics { contentDescription = seats },
                color = OnvoTheme.colors.accent,
                style = OnvoTheme.type.headline.tabular(),
            )
        }
        RoomFacts(listing, showsSeats = false)
        // Games with a ready button show it. In all others nobody ever is.
        val ready = room.members.count { it.ready && !it.spectator }
        if (ready > 0) {
            val players = room.members.count { !it.spectator }
            Text(
                tr("player.room.readyCount", "ready" to ready, "count" to players),
                color = OnvoTheme.colors.textSecondary,
                style = OnvoTheme.type.meta,
            )
        }
        room.policy?.let { RoomPlanLine(it) }
    }
}

/** Plan and end of the room. The last minutes count down. */
@Composable
private fun RoomPlanLine(policy: RoomPolicy) {
    val is24Hour = rememberIs24Hour()
    val end = policy.expiresAt?.toLong()
    if (end != null && end - rememberNow() <= policy.warningSeconds * 1000) {
        val warning = OnvoTheme.colors.warning
        val style = OnvoTheme.type.meta.copy(fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(OnvoIcon.Timer, null, size = 16.dp, tint = warning)
            Text(
                tr("player.toast.endsSoon", "time" to PlayerText.time(end, is24Hour)),
                Modifier.weight(1f, fill = false),
                color = warning,
                style = style,
            )
            CountdownText(end, style = style, color = warning)
        }
    } else {
        Text(PlayerText.plan(policy, is24Hour), color = OnvoTheme.colors.textTertiary, style = OnvoTheme.type.meta)
    }
}

@Composable
private fun LobbyAccess(
    state: PlayerState,
    room: RoomSnapshot,
    onIntent: (PlayerIntent) -> Unit,
) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md)) {
    val isLocked = room.listing.locked
    AdaptiveRow(if (room.can(RoomPermission.Lock)) 2 else 1) { index, modifier ->
        if (index == 0) {
            OnvoButton(tr("player.bar.invite"), { onIntent(PlayerIntent.Invite) }, modifier, OnvoIcon.PersonPlus)
        } else {
            OnvoButton(
                tr(if (isLocked) "player.room.unlock" else "player.room.lock"),
                { onIntent(PlayerIntent.Command("lock", RoomCommand.Lock(!isLocked), Haptic.Select)) },
                modifier,
                if (isLocked) OnvoIcon.Unlock else OnvoIcon.Lock,
                ButtonKind.Secondary,
                isLoading = state.control.isBusy("lock"),
            )
        }
    }
    Hint(PlayerText.accessNote(room.listing))
    // Everybody should know why they are in another group all of a sudden.
    if (room.audience.managed) {
        val group = room.audience.group?.label ?: tr("player.channels.room")
        Hint(tr("player.channels.managed", "group" to group), icon = OnvoIcon.Layers)
    }
}

/** People at the door. Host and moderators decide. */
@Composable
private fun JoinRequests(
    state: PlayerState,
    room: RoomSnapshot,
    onIntent: (PlayerIntent) -> Unit,
) = GroupedSection(title = tr("player.room.requests"), isRaised = true) {
    for (request in room.requests) key(request.id) { JoinRequestRow(state, request, onIntent) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun JoinRequestRow(
    state: PlayerState,
    request: RoomJoinRequest,
    onIntent: (PlayerIntent) -> Unit,
) {
    val name = PlayerWords.name(request)
    val flag = PlayerText.country(request.country)?.flag
    val isBusy = state.control.isBusy("request/${request.id}")
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.sm),
        Arrangement.spacedBy(OnvoSpacing.sm),
        Arrangement.spacedBy(OnvoSpacing.sm),
        Alignment.CenterVertically,
    ) {
        Label(
            PlayerText.line(listOfNotNull(flag, name).joinToString(" "), if (request.spectator) tr("player.member.spectator") else null),
            Modifier.weight(1f),
            style = OnvoTheme.type.callout,
            color = OnvoTheme.colors.text,
        )
        for (approve in listOf(false, true)) {
            val title = tr(if (approve) "player.room.approve" else "player.room.decline")
            OnvoButton(
                title,
                { onIntent(PlayerIntent.Command("request/${request.id}", RoomCommand.Decide(request.id, approve), Haptic.Select)) },
                Modifier.semantics { contentDescription = "$title · $name" },
                kind = if (approve) ButtonKind.Primary else ButtonKind.Secondary,
                size = ButtonSize.Small,
                enabled = !isBusy,
            )
        }
    }
}

/** Leaving, ending and reporting. */
@Composable
private fun RoomExit(
    state: PlayerState,
    room: RoomSnapshot,
    prompts: PanelPrompts,
    onIntent: (PlayerIntent) -> Unit,
) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md), Alignment.CenterHorizontally) {
    if (room.isHost && room.connectedPlayers > 1) InfoNote(tr("player.room.hostNote"), icon = OnvoIcon.Crown)
    OnvoButton(
        tr("player.room.leave"),
        { onIntent(PlayerIntent.LeaveRoom) },
        icon = OnvoIcon.Door,
        kind = ButtonKind.Secondary,
        size = ButtonSize.Large,
        fullWidth = true,
    )
    if (room.isHost) {
        OnvoButton(
            tr("player.room.end"),
            { prompts.asksToEnd = true },
            kind = ButtonKind.Destructive,
            size = ButtonSize.Large,
            fullWidth = true,
            isLoading = state.control.isBusy("end"),
        )
    } else if (room.listing.listed) {
        val game = state.game?.takeUnless { it.isLink }?.id
        if (game != null) {
            OnvoButton(
                tr("player.room.report"),
                { prompts.report = PlayerReport.OfRoom(room.id, game) },
                icon = OnvoIcon.Flag,
                kind = ButtonKind.Plain,
            )
        }
    }
}
