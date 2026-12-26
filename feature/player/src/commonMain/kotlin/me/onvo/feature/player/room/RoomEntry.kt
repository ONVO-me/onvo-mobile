package me.onvo.feature.player.room

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import me.onvo.design.components.ActionRow
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.Hint
import me.onvo.design.components.InfoNote
import me.onvo.design.components.NoteTone
import me.onvo.design.components.OnvoTextField
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.StepperRow
import me.onvo.design.components.ToggleRow
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.GamePlayerOptions
import me.onvo.domain.play.RoomNickname
import me.onvo.feature.player.sheet.AdaptiveRow
import me.onvo.feature.player.sheet.ChoiceTile
import me.onvo.feature.player.sheet.DisclosureRow
import me.onvo.feature.player.sheet.PanelTitle
import me.onvo.feature.player.ui.PlayerIntent
import me.onvo.feature.player.ui.PlayerState
import me.onvo.feature.player.ui.PlayerText
import me.onvo.feature.player.ui.name
import me.onvo.feature.player.ui.photo
import me.onvo.play.contract.RoomPerson

/** Create a room, join one, or go on alone. The game keeps running behind it. */
@Composable
internal fun RoomEntry(
    state: PlayerState,
    onIntent: (PlayerIntent) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.lg)) {
        PanelTitle(tr("player.entry.together"))
        if (state.session.hasAccount) {
            Column(Modifier.fillMaxWidth()) {
                IdentityPicker(state.session.me, state.form.isAnonymous) { onIntent(PlayerIntent.Anonymous(it)) }
                NicknameField(state.form.isAnonymous, state.form.nickname, onIntent)
            }
            RoomSetupForm(state.form, onIntent)
            val sharesSave = state.game?.player?.roomStart == GamePlayerOptions.RoomStart.Solo && state.session.hasSoloSave
            if (sharesSave) Hint(tr("player.entry.soloSave"), icon = OnvoIcon.Save)
        } else {
            EntryError(state, onIntent)
            OnvoButton(tr("player.entry.signInToCreate"), { onIntent(PlayerIntent.SignIn()) }, size = ButtonSize.Large, fullWidth = true)
        }
    }
    PublicRooms(state.form.rooms, onIntent)
}

/** Why the last try failed, with a way to sign in when that helps. */
@Composable
internal fun EntryError(
    state: PlayerState,
    onIntent: (PlayerIntent) -> Unit,
) {
    val refusal = state.session.entryError
    val error = state.form.error(refusal) ?: return
    InfoNote(
        error,
        Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
        OnvoIcon.Alert,
        NoteTone.Danger,
        actionTitle = if (state.form.needsSignIn(refusal)) tr("auth.login.submit") else null,
        onAction = { onIntent(PlayerIntent.SignIn()) },
    )
}

/** A name for this one room. It may stay empty. */
@Composable
internal fun NicknameField(
    isShown: Boolean,
    name: String,
    onIntent: (PlayerIntent) -> Unit,
) {
    val typed = rememberTyped(name) { onIntent(PlayerIntent.Nickname(it)) }
    AnimatedVisibility(isShown, enter = OnvoTheme.motion.unfold, exit = OnvoTheme.motion.fold) {
        OnvoTextField(
            tr("player.entry.guestName"),
            typed.text,
            typed::type,
            Modifier.padding(top = OnvoSpacing.md),
            prompt = tr("player.entry.guestNamePrompt"),
            limit = RoomNickname.MAX_LENGTH,
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words, autoCorrectEnabled = false, imeAction = ImeAction.Done),
        )
    }
}

/** Shows up under the own name, or without a profile and flag. */
@Composable
internal fun IdentityPicker(
    me: RoomPerson?,
    isAnonymous: Boolean,
    onChange: (Boolean) -> Unit,
) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.sm)) {
    FieldTitle(tr("player.entry.playAs"))
    AdaptiveRow(2) { index, modifier ->
        if (index == 0) {
            val name = me?.name ?: tr("player.entry.myProfile")
            ChoiceTile(!isAnonymous, { onChange(false) }, modifier) {
                Identity(name, me?.let { PlayerText.handle(it.username) }) { Avatar(me?.photo, name, size = 32.dp) }
            }
        } else {
            ChoiceTile(isAnonymous, { onChange(true) }, modifier) {
                Identity(tr("player.entry.anonymous"), tr("player.entry.hideProfile")) {
                    Box(Modifier.size(32.dp).background(OnvoTheme.colors.fill, CircleShape), Alignment.Center) {
                        Icon(OnvoIcon.Incognito, null, isSolid = true, size = 20.dp)
                    }
                }
            }
        }
    }
    AnimatedVisibility(isAnonymous, enter = OnvoTheme.motion.unfold, exit = OnvoTheme.motion.fold) {
        Hint(tr("player.entry.privateHint"))
    }
}

@Composable
private fun Identity(
    title: String,
    detail: String?,
    picture: @Composable () -> Unit,
) = Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
    picture()
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Label(title, color = OnvoTheme.colors.text)
        if (detail != null) Label(detail, style = OnvoTheme.type.caption, color = OnvoTheme.colors.textSecondary)
    }
}

/** The name of a choice above its tiles. */
@Composable
private fun FieldTitle(text: String) =
    Text(text, color = OnvoTheme.colors.text, style = OnvoTheme.type.meta.copy(fontWeight = FontWeight.SemiBold))

/**
 * Who may come in, and everything else about a new room. What the plan does not include is said
 * here and not after the tap.
 */
@Composable
private fun RoomSetupForm(
    form: RoomFormState,
    onIntent: (PlayerIntent) -> Unit,
) {
    val draft = form.draft
    val edit = { next: RoomDraft -> onIntent(PlayerIntent.EditDraft(next)) }
    val motion = OnvoTheme.motion
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.lg)) {
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.sm)) {
            FieldTitle(tr("player.entry.visibility"))
            val choices = RoomDraft.Visibility.entries
            AdaptiveRow(choices.size) { index, modifier ->
                val choice = choices[index]
                val isOn = draft.visibility == choice
                ChoiceTile(isOn, { edit(draft.copy(visibility = choice)) }, modifier) {
                    Column(Modifier.padding(vertical = 2.dp), Arrangement.spacedBy(6.dp)) {
                        Icon(choice.icon, null, isSolid = isOn, size = 20.dp)
                        Text(tr(choice.titleKey), color = OnvoTheme.colors.text, style = OnvoTheme.type.label)
                    }
                }
            }
            AnimatedVisibility(draft.visibility == RoomDraft.Visibility.Code, enter = motion.unfold, exit = motion.fold) {
                CodeInput(tr("player.entry.codeChoose"), draft.code) { edit(draft.copy(code = it)) }
            }
        }
        GroupedSection(isRaised = true) {
            ToggleRow(tr("player.entry.approval"), draft.approval, { edit(draft.copy(approval = it)) }, icon = OnvoIcon.Hand)
            DisclosureRow(tr("player.entry.options"), OnvoIcon.Sliders, form.showsOptions, { onIntent(PlayerIntent.ShowOptions(it)) })
            AnimatedVisibility(form.showsOptions, enter = motion.unfold, exit = motion.fold) {
                Column(Modifier.fillMaxWidth()) { RoomOptionRows(form, edit, onIntent) }
            }
        }
    }
}

@Composable
private fun RoomOptionRows(
    form: RoomFormState,
    edit: (RoomDraft) -> Unit,
    onIntent: (PlayerIntent) -> Unit,
) {
    val draft = form.draft
    Column(
        Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.sm),
        Arrangement.spacedBy(OnvoSpacing.lg),
    ) {
        form.benefits?.let { Hint(PlayerText.plan(it), icon = if (it.tier == "free") OnvoIcon.Info else OnvoIcon.Sparkles) }
        val name = rememberTyped(draft.name) { edit(draft.copy(name = it)) }
        OnvoTextField(tr("player.entry.name"), name.text, name::type, prompt = draft.limits.title, limit = RoomDraft.MAX_NAME)
    }
    val seats = draft.limits.seats
    StepperRow(tr("player.entry.seats"), draft.seats, { edit(draft.copy(seats = it)) }, seats, enabled = seats.first < seats.last)
    CountriesRow(draft.countries, null) { edit(draft.copy(countries = it)) }
    if (draft.limits.allowsGuests) ToggleRow(tr("player.entry.allowGuests"), draft.guests, { edit(draft.copy(guests = it)) })
    ToggleRow(tr("player.entry.roomChat"), draft.chat, { edit(draft.copy(chat = it)) })
    val benefits = form.benefits
    if (benefits?.voiceIncluded == true) {
        ToggleRow(tr("player.entry.voiceChat"), draft.voice, { edit(draft.copy(voice = it)) })
    } else if (benefits != null) {
        // Without Plus the switch would promise something the room can not do.
        ActionRow(
            tr("player.entry.voiceChat"),
            { onIntent(PlayerIntent.TapMic) },
            detail = tr("player.plan.voiceNeedsPlus"),
            accessory = RowAccessory.Chevron,
        )
    }
    ToggleRow(tr("player.entry.direct"), draft.direct, { edit(draft.copy(direct = it)) })
}

/** The code of a room. Written left to right, and case matters. */
@Composable
internal fun CodeInput(
    prompt: String,
    code: String,
    onChange: (String) -> Unit,
) {
    val typed = rememberTyped(code, onChange)
    OnvoTextField(tr("player.entry.code"), typed.text, typed::type, prompt = prompt, limit = RoomCode.MAX_LENGTH, isLatin = true)
}

private val RoomDraft.Visibility.titleKey: String
    get() =
        when (this) {
            RoomDraft.Visibility.Link -> "player.entry.accessLink"
            RoomDraft.Visibility.Listed -> "player.entry.accessPublic"
            RoomDraft.Visibility.Code -> "player.entry.accessCode"
        }

private val RoomDraft.Visibility.icon: OnvoIcon
    get() =
        when (this) {
            RoomDraft.Visibility.Link -> OnvoIcon.Link
            RoomDraft.Visibility.Listed -> OnvoIcon.Globe
            RoomDraft.Visibility.Code -> OnvoIcon.Key
        }
