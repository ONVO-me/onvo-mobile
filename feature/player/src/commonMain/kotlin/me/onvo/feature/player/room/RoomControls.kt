package me.onvo.feature.player.room

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.delay
import me.onvo.core.format.OnvoCountry
import me.onvo.design.components.ActionRow
import me.onvo.design.components.EmptyState
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.components.InfoNote
import me.onvo.design.components.NoteTone
import me.onvo.design.components.OnvoRow
import me.onvo.design.components.OnvoTextField
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.SearchField
import me.onvo.design.components.SectionHeader
import me.onvo.design.components.ToggleRow
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.SheetStyle
import me.onvo.design.haptics.Haptic
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.player.session.PlayerPanel
import me.onvo.feature.player.sheet.ChoiceRow
import me.onvo.feature.player.sheet.DisclosureRow
import me.onvo.feature.player.ui.PlayerIntent
import me.onvo.feature.player.ui.PlayerState
import me.onvo.play.contract.RoomChannels
import me.onvo.play.contract.RoomCommand
import me.onvo.play.contract.RoomGroup
import me.onvo.play.contract.RoomSnapshot

/** What only the host can change. */
@Composable
internal fun RoomControls(
    state: PlayerState,
    room: RoomSnapshot,
    onIntent: (PlayerIntent) -> Unit,
) {
    val control = state.control
    GroupedSection(title = tr("player.room.controls"), isRaised = true) {
        RoomSwitchRow("player.room.public", OnvoIcon.Globe, RoomSwitch.Listed, room.listing.listed, control, onIntent)
        RoomSwitchRow("player.room.approval", OnvoIcon.Hand, RoomSwitch.Approval, room.listing.requiresApproval, control, onIntent)
        RoomSwitchRow("player.room.chat", OnvoIcon.Chat, RoomSwitch.Chat, room.chat, control, onIntent)
        if (room.voiceAvailable) RoomSwitchRow("player.room.voice", OnvoIcon.Mic, RoomSwitch.Voice, room.voice, control, onIntent)
        CountriesRow(room.listing.allowedCountries, control.error, enabled = !control.isBusy("countries")) {
            onIntent(PlayerIntent.Command("countries", RoomCommand.Countries(it)))
        }
    }
    // The game decides about its channels during a round.
    if (!room.audience.managed) ChannelSettings(room, onIntent)
    if (room.banned.isNotEmpty()) BannedSeats(state, room, onIntent)
    if (control.needsPlus) {
        InfoNote(
            tr("player.error.voice_plus_required"),
            icon = OnvoIcon.Mic,
            tone = NoteTone.Highlight,
            actionTitle = tr("player.plus.explore"),
            onAction = { onIntent(PlayerIntent.Show(PlayerPanel.Plus)) },
        )
    }
}

/** A switch that moves at once and goes back when the room refuses. */
@Composable
private fun RoomSwitchRow(
    key: String,
    icon: OnvoIcon,
    item: RoomSwitch,
    value: Boolean,
    control: RoomControlState,
    onIntent: (PlayerIntent) -> Unit,
) = ToggleRow(tr(key), control.value(item, value), { onIntent(PlayerIntent.Switch(item, it)) }, icon = icon)

/** The room only remembers seats of banned people, not their names. */
@Composable
private fun BannedSeats(
    state: PlayerState,
    room: RoomSnapshot,
    onIntent: (PlayerIntent) -> Unit,
) = GroupedSection(title = tr("player.room.banned"), isRaised = true) {
    for (seat in room.banned) {
        key(seat) {
            val name = tr("player.member.player", "code" to seat.takeLast(4).uppercase())
            val title = tr("player.room.unban")
            OnvoRow(name) {
                OnvoButton(
                    title,
                    { onIntent(PlayerIntent.Command("unban/$seat", RoomCommand.Unban(seat), Haptic.Select)) },
                    Modifier.semantics { contentDescription = "$title · $name" },
                    kind = ButtonKind.Secondary,
                    size = ButtonSize.Small,
                    isLoading = state.control.isBusy("unban/$seat"),
                )
            }
        }
    }
}

/** Groups, who can write and speak to whom, and how far voices carry. */
@Composable
private fun ChannelSettings(
    room: RoomSnapshot,
    onIntent: (PlayerIntent) -> Unit,
) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    var removing by remember { mutableStateOf<RoomGroup?>(null) }
    val channels = room.channels
    val edit = { change: ChannelEdit -> onIntent(PlayerIntent.Channels(change)) }
    GroupedSection(isRaised = true) {
        DisclosureRow(
            tr("player.channels.title"),
            OnvoIcon.Layers,
            isOpen,
            { isOpen = it },
            value =
                channels.groups.size
                    .takeIf { it > 0 }
                    ?.toString(),
        )
        AnimatedVisibility(isOpen, enter = OnvoTheme.motion.unfold, exit = OnvoTheme.motion.fold) {
            Column(Modifier.fillMaxWidth()) { ChannelRows(room, edit) { removing = it } }
        }
    }
    removing?.takeIf { it in channels.groups }?.let { group ->
        ConfirmDialog(
            title = tr("player.channels.removeAsk"),
            message = group.label,
            confirmTitle = tr("player.channels.remove"),
            onConfirm = { edit(ChannelEdit.Remove(group.id)) },
            onDismiss = { removing = null },
            isDestructive = true,
        )
    }
}

@Composable
private fun ChannelRows(
    room: RoomSnapshot,
    edit: (ChannelEdit) -> Unit,
    remove: (RoomGroup) -> Unit,
) {
    val channels = room.channels
    ChoiceRow(
        tr("player.channels.text"),
        channels.chat,
        listOf(
            RoomChannels.Chat.Room to tr("player.channels.room"),
            RoomChannels.Chat.Both to tr("player.channels.both"),
            RoomChannels.Chat.Group to tr("player.channels.group"),
        ),
        { edit(ChannelEdit.Chat(it)) },
    )
    if (room.voiceAvailable) {
        ChoiceRow(
            tr("player.channels.voice"),
            channels.voice,
            listOf(
                RoomChannels.Voice.Room to tr("player.channels.room"),
                RoomChannels.Voice.Choice to tr("player.channels.choice"),
                RoomChannels.Voice.Group to tr("player.channels.group"),
            ),
            { edit(ChannelEdit.Voice(it)) },
        )
    }
    ToggleRow(
        tr("player.channels.direct"),
        ChannelEdit.allowsDirect(channels),
        { edit(ChannelEdit.Direct(it)) },
        enabled = channels.chat != RoomChannels.Chat.Group,
    )
    for (group in channels.groups) {
        key(group.id) {
            val label = tr("player.channels.remove") + " · " + group.label
            OnvoRow(group.label, value = room.members.count { it.group == group.id }.toString()) {
                IconButton(OnvoIcon.Trash, label, { remove(group) }, size = 34.dp)
            }
        }
    }
    if (channels.groups.size < ChannelEdit.MAX_GROUPS) AddGroup(edit)
    if (room.voiceAvailable) VoiceRange(channels.range, edit)
    Hint(tr("player.channels.hint"), Modifier.padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.sm))
}

@Composable
private fun AddGroup(edit: (ChannelEdit) -> Unit) {
    var label by rememberSaveable { mutableStateOf("") }
    val add = {
        if (label.isNotBlank()) {
            edit(ChannelEdit.Add(ChannelEdit.newGroupId(), label))
            label = ""
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.sm),
        Arrangement.spacedBy(OnvoSpacing.sm),
        Alignment.Bottom,
    ) {
        OnvoTextField(
            tr("player.channels.groupName"),
            label,
            { label = it },
            Modifier.weight(1f),
            limit = ChannelEdit.MAX_LABEL,
            onImeAction = add,
        )
        IconButton(
            OnvoIcon.Plus,
            tr("player.channels.add"),
            add,
            Modifier.padding(bottom = 3.dp),
            surface = IconButtonSurface.Action,
            enabled = label.isNotBlank(),
        )
    }
}

@Composable
private fun VoiceRange(
    range: Double?,
    edit: (ChannelEdit) -> Unit,
) {
    val known = range?.toInt()?.toString().orEmpty()
    var typed by remember(known) { mutableStateOf(known) }
    // The number pad has no return key everywhere, so the room hears about it after a pause.
    LaunchedEffect(typed) {
        delay(900.milliseconds)
        val next = ChannelEdit.range(typed)
        // An unfinished or unchanged number is nothing to tell anybody.
        if ((typed.isEmpty() || next != null) && typed != known) edit(ChannelEdit.Range(next))
    }
    OnvoTextField(
        tr("player.channels.range"),
        typed,
        { typed = it },
        Modifier.padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.sm),
        prompt = tr("player.channels.rangeOff"),
        hint = tr("player.channels.rangeHint"),
        isLatin = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

/**
 * Countries that may enter. An empty list lets everybody in.
 *
 * @param error of a room that exists already, to say on the page why it refused.
 */
@Composable
internal fun CountriesRow(
    codes: List<String>,
    error: String?,
    enabled: Boolean = true,
    onChange: (ImmutableList<String>) -> Unit,
) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    ActionRow(
        tr("player.countries.title"),
        { isOpen = true },
        value = if (codes.isEmpty()) tr("player.countries.everyone") else codes.size.toString(),
        accessory = RowAccessory.Chevron,
        enabled = enabled,
    )
    if (isOpen) OnvoSheet({ isOpen = false }, SheetStyle.Tall) { CountryEditor(codes, error, onChange) }
}

@Composable
internal fun CountryEditor(
    codes: List<String>,
    error: String?,
    onChange: (ImmutableList<String>) -> Unit,
) {
    val language = LocalLanguage.current
    val haptics = rememberHaptics()
    var query by rememberSaveable { mutableStateOf("") }
    val others = remember(query, language, codes) { OnvoCountry.matching(query, language, codes.toSet()) }
    val change = { next: List<String> ->
        haptics.select()
        onChange(next.toImmutableList())
    }
    SheetHeader(tr("player.countries.title"), subtitle = tr("player.countries.note"))
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        SearchField(
            query,
            { query = it },
            tr("ui.country.search"),
            Modifier.widthIn(max = OnvoSize.readable).padding(horizontal = OnvoSpacing.page).padding(bottom = OnvoSpacing.sm),
        )
        if (error != null) {
            Hint(error, Modifier.padding(horizontal = OnvoSpacing.page), OnvoIcon.Alert, HintTone.Danger)
        }
        LazyColumn(Modifier.widthIn(max = OnvoSize.readable).weight(1f)) {
            items(codes, key = { "chosen/$it" }) { code ->
                val country = OnvoCountry.byCode[code]
                val name = country?.label(language) ?: code
                val remove = tr("player.countries.remove", "country" to name)
                ActionRow(name, { change(codes - code) }, Modifier.animateItem().semantics { contentDescription = remove }) {
                    Icon(OnvoIcon.CloseCircle, null, size = 20.dp, tint = OnvoTheme.colors.accent)
                }
            }
            item(
                "add",
            ) { SectionHeader(tr("player.countries.add"), Modifier.padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.sm)) }
            items(others, key = { it.id }) { country ->
                ActionRow(country.label(language), { change(codes + country.id) }, Modifier.animateItem()) {
                    Icon(OnvoIcon.Plus, null, size = 20.dp, tint = OnvoTheme.colors.textTertiary)
                }
            }
            if (others.isEmpty()) item("empty") { EmptyState(tr("ui.picker.empty"), icon = OnvoIcon.Search) }
        }
    }
}
