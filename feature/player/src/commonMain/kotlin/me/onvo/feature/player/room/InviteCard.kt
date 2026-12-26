package me.onvo.feature.player.room

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.Card
import me.onvo.design.components.InfoNote
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.Spinner
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.player.notices.rememberNow
import me.onvo.feature.player.sheet.PanelTitle
import me.onvo.feature.player.ui.Countdown
import me.onvo.feature.player.ui.PlayerIntent
import me.onvo.feature.player.ui.PlayerState
import me.onvo.feature.player.ui.PlayerText
import me.onvo.play.contract.RoomListing

/** How often a room or the list of rooms is asked again while somebody looks at it. */
internal val ROOM_REFRESH = 8.seconds

/** A chosen room before entering it: what it is, how to come in, and the one button. */
@Composable
internal fun InviteCard(
    state: PlayerState,
    invite: RoomFormState.Invite,
    onIntent: (PlayerIntent) -> Unit,
) {
    LaunchedEffect(invite.id) {
        while (true) {
            onIntent(PlayerIntent.RefreshInvite)
            delay(ROOM_REFRESH)
        }
    }
    val hasAccount = state.session.hasAccount
    // The host can come back at any second, so the button follows the clock.
    val now = rememberNow()
    val gate = state.form.gate(hasAccount, now)
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.lg)) {
        PanelTitle(tr(if (gate.isOwner) "player.entry.yourRoom" else "player.entry.joinFriend"))
        Card(Modifier.fillMaxWidth(), spacing = 6.dp, isRaised = true) { InviteSummary(invite, onIntent) }
        Identity(state, invite, gate, onIntent)
        if (invite.room?.requiresCode == true && !gate.isOwner) {
            CodeInput(tr("player.entry.code"), state.form.inviteCode) { onIntent(PlayerIntent.InviteCode(it)) }
        }
        EntryError(state, onIntent)
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md)) {
            OnvoButton(
                gateTitle(gate, now),
                { onIntent(if (gate == InviteGate.SignIn) PlayerIntent.SignIn(invite.id) else PlayerIntent.JoinInvite) },
                size = ButtonSize.Large,
                fullWidth = true,
                enabled = gate.isEnabled,
            )
            OnvoButton(tr("player.entry.alone"), { onIntent(PlayerIntent.ForgetInvite) }, kind = ButtonKind.Plain, fullWidth = true)
        }
    }
}

/** As whom the player goes in. */
@Composable
private fun Identity(
    state: PlayerState,
    invite: RoomFormState.Invite,
    gate: InviteGate,
    onIntent: (PlayerIntent) -> Unit,
) {
    val hasAccount = state.session.hasAccount
    val asksForNickname = gate != InviteGate.SignIn && state.form.asksForNickname(hasAccount)
    if (hasAccount && gate.isOwner && !asksForNickname) return
    Column(Modifier.fillMaxWidth()) {
        if (!hasAccount) {
            InfoNote(
                tr("player.entry.guest"),
                icon = OnvoIcon.Person,
                actionTitle = tr("auth.login.submit"),
                onAction = { onIntent(PlayerIntent.SignIn(invite.id)) },
            )
        } else if (!gate.isOwner) {
            IdentityPicker(state.session.me, state.form.isAnonymous) { onIntent(PlayerIntent.Anonymous(it)) }
        }
        NicknameField(asksForNickname, state.form.nickname, onIntent)
    }
}

@Composable
private fun InviteSummary(
    invite: RoomFormState.Invite,
    onIntent: (PlayerIntent) -> Unit,
) {
    val room = invite.room
    val failure = invite.failure
    when {
        room != null -> {
            Text(PlayerText.roomName(room), color = OnvoTheme.colors.text, style = OnvoTheme.type.headline)
            RoomFacts(room)
        }
        failure != null -> {
            Text(tr("player.entry.detailsUnavailable"), color = OnvoTheme.colors.text, style = OnvoTheme.type.headline)
            Text(failure, color = OnvoTheme.colors.textSecondary, style = OnvoTheme.type.meta)
            OnvoButton(
                tr("player.profile.retry"),
                { onIntent(PlayerIntent.RefreshInvite) },
                icon = OnvoIcon.Refresh,
                kind = ButtonKind.Secondary,
                size = ButtonSize.Small,
            )
        }
        else ->
            Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
                Spinner(size = 16.dp)
                Text(tr("player.entry.checking"), color = OnvoTheme.colors.textSecondary, style = OnvoTheme.type.callout)
            }
    }
}

@Composable
private fun gateTitle(
    gate: InviteGate,
    now: Long,
): String = when (gate) {
    InviteGate.Checking, InviteGate.Join -> tr("player.entry.join")
    InviteGate.ReturnToRoom -> tr("player.entry.return")
    InviteGate.StartHosting -> tr("player.entry.host")
    InviteGate.SignIn -> tr("player.entry.signInToPlay")
    is InviteGate.HostAway ->
        tr("player.host.away") + " " + OnvoFormat.leftToRight(Countdown.text(Countdown.seconds(gate.untilMillis, now)))
    InviteGate.Locked -> tr("player.facts.locked")
    InviteGate.Full -> tr("player.facts.full")
    InviteGate.Request -> tr("player.entry.request")
}

/** Access, players, seats and limits of a room in one line. */
@Composable
internal fun RoomFacts(
    room: RoomListing,
    showsSeats: Boolean = true,
) = Text(
    buildAnnotatedString {
        withStyle(SpanStyle(color = OnvoTheme.colors.accent)) { append(PlayerText.access(room)) }
        append(" · ")
        append(PlayerText.facts(room, showsSeats))
    },
    color = OnvoTheme.colors.textSecondary,
    style = OnvoTheme.type.meta,
)
