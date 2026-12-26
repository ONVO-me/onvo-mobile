package me.onvo.feature.rooms.create

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.persistentListOf
import me.onvo.design.components.ActionRow
import me.onvo.design.components.Choice
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.OnvoTextField
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.SegmentedPills
import me.onvo.design.components.Stepper
import me.onvo.design.components.ToggleRow
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.Haptic
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.GameLimits
import me.onvo.domain.rooms.NewRoomForm
import me.onvo.domain.rooms.NewRoomForm.Visibility
import me.onvo.feature.rooms.create.CreateContract.Intent
import me.onvo.feature.rooms.create.CreateContract.State
import me.onvo.feature.rooms.parts.NicknameField
import me.onvo.navigation.MembershipTopic

/** The fields of a new room. The four that matter are in front, the rest is behind one row. */
@Composable
internal fun NewRoomFields(
    state: State,
    onIntent: (Intent) -> Unit,
    onPlans: (MembershipTopic) -> Unit,
) {
    val form = state.form ?: return
    val edit = { next: NewRoomForm -> onIntent(Intent.Edit(next)) }
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl)) {
        NameField(form, edit)
        Players(form, edit)
        VisibilityChoice(state, form, onIntent)
        Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
            FieldTitle("rooms.setup.joining")
            SegmentedPills(
                form.approval,
                persistentListOf(Choice(false, tr("rooms.setup.joining.now")), Choice(true, tr("rooms.setup.joining.approval"))),
                { edit(form.copy(approval = it)) },
                fullWidth = true,
                label = tr("rooms.setup.joining"),
            )
        }
        MoreOptions(state, form, onIntent, onPlans)
    }
}

@Composable
private fun NameField(
    form: NewRoomForm,
    onEdit: (NewRoomForm) -> Unit,
) {
    val focus = LocalFocusManager.current
    // The counter comes when the end is near. It counts what the service counts.
    val isNearEnd = form.name.length > GameLimits.roomName - 12
    OnvoTextField(
        tr("rooms.setup.name"),
        form.name,
        { onEdit(form.rename(it)) },
        error = if (form.hasName) null else tr("rooms.setup.name.empty"),
        limit = GameLimits.roomName.takeIf { isNearEnd },
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        onImeAction = { focus.clearFocus() },
    )
}

@Composable
private fun Players(
    form: NewRoomForm,
    onEdit: (NewRoomForm) -> Unit,
) {
    Row(Modifier.fillMaxWidth().heightIn(min = OnvoSize.touch), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        FieldTitle("rooms.setup.players")
        if (form.seatRange.first == form.seatRange.last) {
            Text(form.seats.toString(), style = OnvoTheme.type.headline)
        } else {
            Stepper(form.seats, { onEdit(form.copy(seats = it)) }, form.seatRange, tr("rooms.setup.players"))
        }
    }
}

@Composable
private fun VisibilityChoice(
    state: State,
    form: NewRoomForm,
    onIntent: (Intent) -> Unit,
) {
    val choices =
        when {
            state.needsPublicRoom -> listOf(Visibility.Listed)
            form.isLink -> listOf(Visibility.Listed, Visibility.Link, Visibility.Code)
            else -> listOf(Visibility.Link, Visibility.Listed, Visibility.Code)
        }
    val motion = OnvoTheme.motion
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
        FieldTitle("rooms.setup.visibility")
        GroupedSection(isRaised = true) {
            for (choice in choices) {
                val isChosen = choice == form.visibility
                ActionRow(
                    tr(form.titleKey(choice)),
                    { onIntent(Intent.Edit(form.copy(visibility = choice))) },
                    Modifier.semantics {
                        selected = isChosen
                        role = Role.RadioButton
                    },
                    detail = tr(form.hintKey(choice)).takeIf { isChosen },
                    icon = choice.icon,
                    accessory = if (isChosen) RowAccessory.Check else RowAccessory.None,
                )
            }
        }
        AnimatedVisibility(form.visibility == Visibility.Code, enter = motion.unfold, exit = motion.fold) { CodeField(form, onIntent) }
        AnimatedVisibility(
            state.showsOnProfile != null && form.visibility == Visibility.Listed,
            enter = motion.unfold,
            exit = motion.fold,
        ) {
            GroupedSection(title = tr("rooms.presence.heading"), isRaised = true) {
                ToggleRow(
                    tr("rooms.presence.setting"),
                    state.showsOnProfile == true,
                    { onIntent(Intent.ShowOnProfile(it)) },
                    detail = tr("rooms.presence.setting.hint"),
                    icon = OnvoIcon.PersonCircle,
                )
            }
        }
    }
}

private val Visibility.icon: OnvoIcon
    get() =
        when (this) {
            Visibility.Link -> OnvoIcon.Link
            Visibility.Listed -> OnvoIcon.Globe
            Visibility.Code -> OnvoIcon.Key
        }

@Composable
private fun CodeField(
    form: NewRoomForm,
    onIntent: (Intent) -> Unit,
) {
    val rule = tr("rooms.preview.code.rule")
    Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm), verticalAlignment = Alignment.Top) {
        OnvoTextField(
            tr("rooms.preview.code"),
            form.code,
            { onIntent(Intent.Edit(form.copy(code = it.take(GameLimits.roomCode.last)))) },
            Modifier.weight(1f),
            prompt = tr("rooms.setup.code.field"),
            hint = rule,
            error = rule.takeIf { form.code.isNotEmpty() && !form.hasCode },
            isLatin = true,
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, false, KeyboardType.Ascii, ImeAction.Done),
        )
        IconButton(
            OnvoIcon.Copy,
            tr("invite.code.copy"),
            { onIntent(Intent.CopyCode) },
            // Next to the box, below its label.
            Modifier.padding(top = 26.dp),
            surface = IconButtonSurface.Fill,
            enabled = form.hasCode,
            size = 52.dp,
        )
    }
}

@Composable
private fun MoreOptions(
    state: State,
    form: NewRoomForm,
    onIntent: (Intent) -> Unit,
    onPlans: (MembershipTopic) -> Unit,
) {
    val motion = OnvoTheme.motion
    val turn by animateFloatAsState(if (state.showsMore) 180f else 0f, motion.control())
    val toggle = {
        onIntent(Intent.ShowMore(!state.showsMore))
        true
    }
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .pressable({ onIntent(Intent.ShowMore(!state.showsMore)) }, haptic = Haptic.Select)
                .semantics { if (state.showsMore) collapse(action = toggle) else expand(action = toggle) }
                .heightIn(min = OnvoSize.touch),
            Arrangement.SpaceBetween,
            Alignment.CenterVertically,
        ) {
            Text(tr("rooms.setup.more"), style = OnvoTheme.type.headline)
            Icon(OnvoIcon.ChevronDown, null, Modifier.rotate(turn), size = 20.dp, tint = OnvoTheme.colors.textSecondary)
        }
        // A name that has to change stays in sight, because it holds the button back.
        AnimatedVisibility(state.showsMore || !form.hasNickname, enter = motion.unfold, exit = motion.fold) {
            Options(state, form, onIntent, onPlans)
        }
    }
}

@Composable
private fun Options(
    state: State,
    form: NewRoomForm,
    onIntent: (Intent) -> Unit,
    onPlans: (MembershipTopic) -> Unit,
) {
    val edit = { next: NewRoomForm -> onIntent(Intent.Edit(next)) }
    Column(Modifier.padding(top = OnvoSpacing.sm), Arrangement.spacedBy(OnvoSpacing.lg)) {
        GroupedSection(title = tr("rooms.setup.access"), isRaised = true) {
            ActionRow(
                tr("rooms.setup.countries"),
                { onIntent(Intent.ChooseCountries(true)) },
                icon = OnvoIcon.Globe,
                value = if (form.countries.isEmpty()) tr("rooms.setup.countries.everyone") else form.countries.size.toString(),
                accessory = RowAccessory.Chevron,
            )
        }
        GroupedSection(title = tr("rooms.setup.identity"), isRaised = true) {
            ToggleRow(
                tr("rooms.setup.anonymous"),
                form.anonymous,
                { edit(form.copy(anonymous = it)) },
                detail = tr("rooms.setup.anonymous.hint"),
                icon = OnvoIcon.Incognito,
            )
            AnimatedVisibility(form.anonymous, enter = OnvoTheme.motion.unfold, exit = OnvoTheme.motion.fold) {
                NicknameField(
                    form.nickname,
                    state.hasBadNickname || !form.hasNickname,
                    { edit(form.copy(nickname = it)) },
                    Modifier.padding(horizontal = OnvoSpacing.lg).padding(bottom = OnvoSpacing.lg),
                )
            }
            if (form.gameAllowsGuests) {
                ToggleRow(
                    tr("rooms.setup.guests"),
                    form.guests,
                    { edit(form.copy(guests = it)) },
                    detail = tr("rooms.setup.guests.hint"),
                    icon = OnvoIcon.People,
                )
            }
        }
        GroupedSection(title = tr("rooms.setup.communication"), isRaised = true) {
            ToggleRow(
                tr("rooms.setup.chat"),
                form.chat,
                { edit(form.copy(chat = it)) },
                detail = tr("rooms.setup.chat.hint"),
                icon = OnvoIcon.Chat,
            )
            when (state.benefits?.voiceIncluded) {
                true ->
                    ToggleRow(
                        tr("rooms.setup.voice"),
                        form.voice,
                        { edit(form.copy(voice = it)) },
                        detail = tr("rooms.setup.voice.hint"),
                        icon = OnvoIcon.Mic,
                    )
                false ->
                    ActionRow(
                        tr("rooms.setup.voice"),
                        { onPlans(MembershipTopic.Voice) },
                        detail = tr("rooms.setup.voice.plus"),
                        icon = OnvoIcon.Lock,
                        accessory = RowAccessory.Chevron,
                    )
                // Nobody knows the plan yet.
                null -> Unit
            }
            ToggleRow(
                tr("rooms.setup.direct"),
                form.direct,
                { edit(form.copy(direct = it)) },
                detail = tr("rooms.setup.direct.hint"),
                icon = OnvoIcon.Mail,
            )
        }
    }
}

@Composable
private fun FieldTitle(key: String) = Text(tr(key), Modifier.semantics { heading() }, style = OnvoTheme.type.label)
