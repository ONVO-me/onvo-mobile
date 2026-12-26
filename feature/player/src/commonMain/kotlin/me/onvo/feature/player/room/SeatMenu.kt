package me.onvo.feature.player.room

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.Hint
import me.onvo.design.components.Slider
import me.onvo.design.components.ToggleRow
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.SheetHeader
import me.onvo.design.haptics.Haptic
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tabular
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.player.session.PlayerPanel
import me.onvo.feature.player.sheet.PanelPage
import me.onvo.feature.player.sheet.PanelPrompts
import me.onvo.feature.player.sheet.SeatPage
import me.onvo.feature.player.ui.PlayerIntent
import me.onvo.feature.player.ui.PlayerState
import me.onvo.play.contract.RoomChatTarget
import me.onvo.play.contract.RoomCommand
import me.onvo.play.contract.RoomMedium
import me.onvo.play.contract.RoomMember
import me.onvo.play.contract.RoomPermission
import me.onvo.play.contract.RoomSnapshot

/** Everything this player may do about a seat. */
@Composable
internal fun seatMenu(
    state: PlayerState,
    room: RoomSnapshot,
    seat: RoomMember,
    name: String,
    prompts: PanelPrompts,
    onIntent: (PlayerIntent) -> Unit,
    /** The card of a person is the profile already, and it has its own button for messages. */
    isCard: Boolean = false,
): List<MenuEntry> {
    val actions = SeatActions.of(seat, room, hasProfile = state.person(seat.id) != null, isBlocked = state.isBlocked(seat.id))
    val id = seat.id
    val run = { key: String, command: RoomCommand -> onIntent(PlayerIntent.Command("$key/$id", command, Haptic.Select)) }
    val ask = { kind: SeatConfirmation.Kind -> prompts.confirming = SeatConfirmation(kind, id, name) }
    val menu = MenuList()
    if (actions.profile &&
        !isCard
    ) {
        menu.add("player.member.viewProfile", OnvoIcon.Person) { onIntent(PlayerIntent.Show(PlayerPanel.Profile(id))) }
    }
    if (actions.message && !isCard) {
        menu.add("player.member.message", OnvoIcon.Chat) {
            onIntent(PlayerIntent.Conversation(RoomChatTarget.Direct(id)))
            onIntent(PlayerIntent.Show(PlayerPanel.Chat))
        }
    }
    if (actions.silence) {
        val isSilenced = id in state.voice.silenced
        menu.add(
            if (isSilenced) "player.member.hear" else "player.member.silence",
            if (isSilenced) OnvoIcon.Speaker else OnvoIcon.SpeakerOff,
        ) {
            onIntent(PlayerIntent.Silence(id))
        }
        if (!isSilenced) menu.title(tr("player.member.volume", "name" to name), OnvoIcon.SpeakerLow) { prompts.page = SeatPage.Volume(id) }
    }
    if (actions.hideMessages) {
        val isHidden = id in state.chat.hiddenSeats
        menu.add(if (isHidden) "player.chat.showPlayer" else "player.chat.hidePlayer", if (isHidden) OnvoIcon.Eye else OnvoIcon.EyeOff) {
            onIntent(PlayerIntent.HideMessages(id, !isHidden))
        }
    }

    menu.section()
    if (actions.groups.isNotEmpty()) {
        menu.title(tr("player.member.noGroup"), OnvoIcon.Layers, seat.group == null) { run("assign", RoomCommand.Assign(id, null)) }
        for (group in actions.groups) {
            menu.title(group.label, OnvoIcon.Layers, seat.group == group.id) { run("assign", RoomCommand.Assign(id, group.id)) }
        }
        menu.section()
    }
    if (actions.mute) {
        menu.add(if (seat.muted) "player.member.unmute" else "player.member.mute", OnvoIcon.Ban) {
            run("mute", RoomCommand.Mute(id, !seat.muted, null))
        }
    }
    if (actions.muteText) {
        menu.add(if (seat.textMuted) "player.member.allowText" else "player.member.muteText", OnvoIcon.Chat) {
            run("mute", RoomCommand.Mute(id, !seat.textMuted, RoomMedium.Text))
        }
    }
    if (actions.muteVoice) {
        menu.add(if (seat.voiceMuted) "player.member.allowMic" else "player.member.muteMic", OnvoIcon.MicOff) {
            run("mute", RoomCommand.Mute(id, !seat.voiceMuted, RoomMedium.Voice))
        }
    }

    menu.section()
    if (actions.moderator) {
        menu.add(if (seat.moderator) "player.member.removeModerator" else "player.member.makeModerator", OnvoIcon.Shield) {
            run("moderator", RoomCommand.Moderator(id, !seat.moderator, null))
        }
    }
    if (actions.permissions) menu.add("player.member.permissions", OnvoIcon.Key) { prompts.page = SeatPage.Permissions(id) }
    if (actions.makeHost) menu.add("player.member.makeHost", OnvoIcon.Crown) { ask(SeatConfirmation.Kind.MakeHost) }

    menu.section()
    if (actions.kick) menu.add("player.member.kick", OnvoIcon.Door, isDestructive = true) { ask(SeatConfirmation.Kind.Kick) }
    if (actions.ban) menu.add("player.member.ban", OnvoIcon.Ban, isDestructive = true) { ask(SeatConfirmation.Kind.Ban) }
    return menu.entries
}

/** Collects entries and knows where a new group of them begins. */
private class MenuList {
    val entries = mutableListOf<MenuEntry>()
    private var isNewSection = false

    fun section() {
        isNewSection = entries.isNotEmpty()
    }

    fun title(
        title: String,
        icon: OnvoIcon,
        isChecked: Boolean? = null,
        isDestructive: Boolean = false,
        onClick: () -> Unit,
    ) {
        entries +=
            MenuEntry(title, icon, isDestructive = isDestructive, isChecked = isChecked, startsSection = isNewSection, onClick = onClick)
        isNewSection = false
    }

    @Composable
    fun add(
        key: String,
        icon: OnvoIcon,
        isDestructive: Boolean = false,
        onClick: () -> Unit,
    ) = title(tr(key), icon, isDestructive = isDestructive, onClick = onClick)
}

/** What a moderator may do. Every switch sends the whole list. */
@Composable
internal fun ModeratorPermissions(
    state: PlayerState,
    seat: RoomMember,
    onIntent: (PlayerIntent) -> Unit,
) {
    val name = "permissions/${seat.id}"
    val isBusy = state.control.isBusy(name)
    // Set while a change is on its way, so that the switch does not jump back.
    var expected by remember { mutableStateOf<List<RoomPermission>?>(null) }
    LaunchedEffect(isBusy) { if (!isBusy) expected = null }
    val current = expected ?: seat.permissions
    SheetHeader(tr("player.member.permissions"), subtitle = state.name(seat.id))
    PanelPage {
        GroupedSection(isRaised = true) {
            for (permission in RoomPermission.entries) {
                ToggleRow(
                    tr(permission.titleKey),
                    permission in current,
                    { isOn ->
                        val next = RoomPermission.entries.filter { if (it == permission) isOn else it in current }
                        onIntent(PlayerIntent.Command(name, RoomCommand.Moderator(seat.id, true, next)))
                        expected = next
                    },
                    enabled = !isBusy,
                )
            }
        }
        state.control.error?.let { Hint(it, icon = OnvoIcon.Alert, tone = me.onvo.design.components.HintTone.Danger) }
    }
}

private val RoomPermission.titleKey: String
    get() =
        when (this) {
            RoomPermission.Admit -> "player.room.requests"
            RoomPermission.Lock -> "player.room.lock"
            RoomPermission.Mute -> "player.member.mute"
            RoomPermission.Kick -> "player.member.kick"
            RoomPermission.Ban -> "player.member.ban"
            RoomPermission.Assign -> "player.member.assign"
        }

/**
 * How loud one person is for this player, from nothing to twice as loud. It changes while the
 * person talks, so the ring around the face shows who is heard.
 */
@Composable
internal fun SeatVolume(
    state: PlayerState,
    seat: RoomMember,
    onIntent: (PlayerIntent) -> Unit,
) {
    val name = state.name(seat.id)
    val volume = state.voice.volume(seat.id)
    val percent = OnvoFormat.leftToRight("${(volume * 100).roundToInt()}%")
    val title = tr("player.member.volume", "name" to name)
    SheetHeader(title)
    PanelPage {
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md), Alignment.CenterHorizontally) {
            SeatFace(state, seat, state.person(seat.id), name, size = 72.dp)
            Text(
                percent,
                Modifier.clearAndSetSemantics {},
                color = OnvoTheme.colors.text,
                style = OnvoTheme.type.title.tabular(),
            )
        }
        // Finer steps cannot be heard and only cost work in the audio engine.
        Slider(
            volume.toFloat(),
            { onIntent(PlayerIntent.Volume(seat.id, it.toDouble())) },
            title,
            range = 0f..2f,
            step = 0.05f,
            valueText = percent,
        )
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md)) {
            Hint(tr("player.member.volumeNote"))
            OnvoButton(
                tr("player.member.volumeReset"),
                { onIntent(PlayerIntent.Volume(seat.id, 1.0)) },
                kind = ButtonKind.Secondary,
                fullWidth = true,
                enabled = volume != 1.0,
            )
        }
    }
}
