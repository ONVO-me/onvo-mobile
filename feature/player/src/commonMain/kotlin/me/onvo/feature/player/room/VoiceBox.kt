package me.onvo.feature.player.room

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.InfoNote
import me.onvo.design.components.NoteTone
import me.onvo.design.components.OnvoRow
import me.onvo.design.components.ToggleRow
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.haptics.Haptic
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.player.controls.LevelRing
import me.onvo.feature.player.session.PlayerPanel
import me.onvo.feature.player.session.PlayerWords
import me.onvo.feature.player.sheet.ChoiceRow
import me.onvo.feature.player.ui.PlayerIntent
import me.onvo.feature.player.ui.PlayerState
import me.onvo.feature.player.ui.PlayerText
import me.onvo.feature.player.ui.VoiceStatus
import me.onvo.play.contract.RoomChannels
import me.onvo.play.contract.RoomCommand
import me.onvo.play.contract.RoomSnapshot
import me.onvo.play.contract.RoomVoiceChannel
import me.onvo.play.voice.VoiceIssue
import me.onvo.play.voice.VoiceMachine

/** Voice of the room in the sheet: how it is doing, the microphone, the channel and the output. */
@Composable
internal fun VoiceBox(
    state: PlayerState,
    room: RoomSnapshot,
    onIntent: (PlayerIntent) -> Unit,
) {
    if (!room.voiceAvailable) {
        if (state.offersPlus) {
            InfoNote(
                tr(if (room.isHost) "player.plus.inRoom" else state.joinerVoiceKey),
                icon = OnvoIcon.Mic,
                tone = NoteTone.Highlight,
                actionTitle = if (room.isHost) tr("player.voice.explorePlus") else null,
                onAction = { onIntent(PlayerIntent.Show(PlayerPanel.Plus)) },
            )
        }
        return
    }
    val voice = state.voice
    val status = VoiceStatus.of(room, voice)
    GroupedSection(isRaised = true) {
        VoiceHeader(state, room, status, onIntent)
        val issue = voice.micIssue ?: (status as? VoiceStatus.Failed)?.issue
        if (issue != null) {
            InfoNote(
                tr(PlayerWords.voiceIssue(issue)),
                Modifier.padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.sm),
                OnvoIcon.Alert,
                NoteTone.Danger,
                // After two refusals the system does not ask again.
                actionTitle = if (issue == VoiceIssue.MicrophoneDenied) tr("player.voice.openSettings") else null,
                onAction = { onIntent(PlayerIntent.OpenAppSettings) },
            )
        }
        if (room.isAudible) {
            VoiceChannelRow(state, room, onIntent)
            if (room.audience.canSpeak) {
                ToggleRow(
                    tr("player.voice.pushToTalk"),
                    state.chrome.isPushToTalk,
                    { onIntent(PlayerIntent.PushToTalk(it)) },
                    detail = tr("player.voice.pushToTalkHint"),
                    icon = OnvoIcon.Hand,
                )
            }
            OnvoRow(tr("player.voice.output"), icon = OnvoIcon.Speaker, value = voice.output ?: tr("player.voice.systemDefault"))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VoiceHeader(
    state: PlayerState,
    room: RoomSnapshot,
    status: VoiceStatus,
    onIntent: (PlayerIntent) -> Unit,
) {
    val colors = OnvoTheme.colors
    val isLive = status == VoiceStatus.Live
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.sm),
        Arrangement.spacedBy(OnvoSpacing.md),
        Arrangement.spacedBy(OnvoSpacing.md),
        Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).semantics(mergeDescendants = true) {},
            Arrangement.spacedBy(OnvoSpacing.md),
            Alignment.CenterVertically,
        ) {
            Box(Modifier.size(40.dp), Alignment.Center) {
                if (isLive) LevelRing(Modifier.size(40.dp))
                Box(Modifier.size(40.dp).background(if (isLive) colors.action else colors.fill, CircleShape), Alignment.Center) {
                    Icon(
                        if (isLive) OnvoIcon.Mic else OnvoIcon.Waveform,
                        null,
                        isSolid = isLive,
                        size = 20.dp,
                        tint = if (isLive) colors.onAction else colors.text,
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(tr("player.voice.title"), color = colors.text, style = OnvoTheme.type.headline)
                Text(PlayerText.status(status), color = if (isLive) colors.accent else colors.textSecondary, style = OnvoTheme.type.meta)
            }
        }
        VoiceButton(state, room, status, onIntent)
    }
}

@Composable
private fun VoiceButton(
    state: PlayerState,
    room: RoomSnapshot,
    status: VoiceStatus,
    onIntent: (PlayerIntent) -> Unit,
) {
    val tapMic = { onIntent(PlayerIntent.TapMic) }
    val secondary = ButtonKind.Secondary
    when (status) {
        VoiceStatus.Off, VoiceStatus.Reconnecting, VoiceStatus.ListenOnly, VoiceStatus.Interrupted -> Unit
        is VoiceStatus.Failed, VoiceStatus.Paused ->
            OnvoButton(
                tr("player.voice.listen"),
                { onIntent(PlayerIntent.Listen) },
                icon = OnvoIcon.Headphones,
                kind = secondary,
                size = ButtonSize.Small,
            )
        VoiceStatus.Live -> OnvoButton(tr("player.voice.mute"), tapMic, icon = OnvoIcon.MicOff, kind = secondary, size = ButtonSize.Small)
        VoiceStatus.Starting -> OnvoButton(tr("common.cancel"), tapMic, kind = secondary, size = ButtonSize.Small)
        VoiceStatus.Connecting, VoiceStatus.MicOff ->
            if (room.audience.canSpeak) {
                OnvoButton(
                    tr("player.voice.turnOn"),
                    tapMic,
                    icon = OnvoIcon.Mic,
                    size = ButtonSize.Small,
                    isLoading = state.voice.mic == VoiceMachine.Mic.Opening,
                )
            }
    }
}

@Composable
private fun VoiceChannelRow(
    state: PlayerState,
    room: RoomSnapshot,
    onIntent: (PlayerIntent) -> Unit,
) {
    val group = room.audience.group
    val title = tr("player.channels.voice")
    if (!room.audience.managed && room.channels.voice == RoomChannels.Voice.Choice && group != null) {
        ChoiceRow(
            title,
            room.audience.voice ?: RoomVoiceChannel.Room,
            listOf(RoomVoiceChannel.Room to tr("player.channels.room"), RoomVoiceChannel.Group to group.label),
            { onIntent(PlayerIntent.Command("voice-channel", RoomCommand.SelectVoice(it), Haptic.Select)) },
            enabled = !state.control.isBusy("voice-channel"),
        )
    } else if (room.audience.managed || room.channels.voice != RoomChannels.Voice.Room) {
        val name =
            when (room.audience.voice) {
                RoomVoiceChannel.Room -> tr("player.channels.room")
                RoomVoiceChannel.Group -> group?.label ?: tr("player.channels.group")
                null -> tr("player.channels.noVoice")
            }
        OnvoRow(title, value = name)
    }
}
