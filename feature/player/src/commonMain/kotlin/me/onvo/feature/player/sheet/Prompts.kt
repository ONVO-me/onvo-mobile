package me.onvo.feature.player.sheet

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.haptics.Haptic
import me.onvo.design.text.tr
import me.onvo.feature.player.room.ModeratorPermissions
import me.onvo.feature.player.room.SeatConfirmation
import me.onvo.feature.player.room.SeatVolume
import me.onvo.feature.player.ui.PlayerIntent
import me.onvo.feature.player.ui.PlayerReport
import me.onvo.feature.player.ui.PlayerState
import me.onvo.feature.player.ui.author
import me.onvo.play.contract.RoomCommand
import me.onvo.play.contract.RoomPerson
import me.onvo.shared.people.BlockDialog
import me.onvo.shared.people.rememberPeopleActions
import me.onvo.shared.people.report.ReportContent
import me.onvo.shared.people.report.ReportSubject

/** What the menu of a seat opens on a sheet of its own. */
internal sealed interface SeatPage {
    val seat: String

    data class Permissions(
        override val seat: String,
    ) : SeatPage

    data class Volume(
        override val seat: String,
    ) : SeatPage
}

/** Questions and pages above the open panel. They go together with it. */
@Stable
internal class PanelPrompts {
    var confirming by mutableStateOf<SeatConfirmation?>(null)
    var page by mutableStateOf<SeatPage?>(null)
    var report by mutableStateOf<PlayerReport?>(null)
    var blocking by mutableStateOf<RoomPerson?>(null)
    var asksToReset by mutableStateOf(false)
    var asksToEnd by mutableStateOf(false)
    var asksForCountries by mutableStateOf(false)
}

@Composable
internal fun PanelPromptHost(
    prompts: PanelPrompts,
    state: PlayerState,
    onIntent: (PlayerIntent) -> Unit,
) {
    val room = state.room
    // A question goes when its person left, or when this player is not the host any more.
    prompts.confirming?.takeIf { it.isAllowed(room) }?.let { item ->
        ConfirmDialog(
            title = tr("player.confirm.${item.kind.key}", "name" to item.name),
            message = tr("player.confirm.${item.kind.key}Body"),
            confirmTitle = tr("player.member.${item.kind.key}"),
            onConfirm = { onIntent(PlayerIntent.Command("${item.kind.key}/${item.seat}", item.command, Haptic.Warning)) },
            onDismiss = { prompts.confirming = null },
            isDestructive = item.kind != SeatConfirmation.Kind.MakeHost,
        )
    }
    if (prompts.asksToEnd && room?.isHost == true) {
        ConfirmDialog(
            title = tr("player.room.endAsk"),
            message = tr("player.room.endBody"),
            confirmTitle = tr("player.room.end"),
            onConfirm = { onIntent(PlayerIntent.Command("end", RoomCommand.End, Haptic.Warning)) },
            onDismiss = { prompts.asksToEnd = false },
            isDestructive = true,
        )
    }
    if (prompts.asksToReset) {
        ConfirmDialog(
            title = tr("player.settings.resetAsk"),
            message = tr("player.settings.resetBody"),
            confirmTitle = tr("player.settings.resetConfirm"),
            onConfirm = { onIntent(PlayerIntent.ResetSave) },
            onDismiss = { prompts.asksToReset = false },
            isDestructive = true,
        )
    }
    prompts.page?.let { page ->
        val seat = room?.member(page.seat)
        when (page) {
            is SeatPage.Permissions ->
                if (room?.isHost == true && seat?.moderator == true) {
                    OnvoSheet({ prompts.page = null }) { ModeratorPermissions(state, seat, onIntent) }
                }
            is SeatPage.Volume ->
                if (room?.isAudible == true && seat != null) {
                    OnvoSheet({ prompts.page = null }) { SeatVolume(state, seat, onIntent) }
                }
        }
    }
    prompts.blocking?.let { person ->
        val people = rememberPeopleActions()
        BlockDialog(person.author, onDismiss = { prompts.blocking = null }) { people.setBlocked(person.author, true) }
    }
    if (prompts.report != null && !state.session.hasAccount) {
        // The service only takes reports from accounts. A guest gets the address of the same people.
        ConfirmDialog(
            title = tr("report.title"),
            message = tr("report.guest.text"),
            confirmTitle = tr("auth.menu.support"),
            onConfirm = { onIntent(PlayerIntent.WriteToSupport) },
            onDismiss = { prompts.report = null },
        )
        return
    }
    prompts.report?.let { report ->
        val close = { prompts.report = null }
        OnvoSheet(close) {
            when (report) {
                is PlayerReport.OfGame -> ReportContent(ReportSubject.Game(report.id), onSent = close, onGone = close)
                is PlayerReport.OfRoom -> ReportContent(ReportSubject.Room(report.id, report.game), onSent = close, onGone = close)
                is PlayerReport.OfPlayer ->
                    ReportContent(ReportSubject.Person(report.person.id), report.person.author, onSent = close, onGone = close)
            }
        }
    }
}
