package me.onvo.feature.auth.parts

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import me.onvo.design.components.OnvoTextField
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.Spinner
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.account.AuthRules
import me.onvo.feature.auth.recovery.RecoveryField
import me.onvo.feature.auth.recovery.RecoveryState
import me.onvo.feature.auth.signin.NameStatus
import me.onvo.feature.auth.signin.PasswordStrength
import me.onvo.feature.auth.signin.Problem

/** Puts the cursor into the first field of a page as soon as the page is there. */
@Composable
internal fun rememberFirstFocus(isWanted: Boolean = true): FocusRequester {
    val focus = remember { FocusRequester() }
    LaunchedEffect(focus) { if (isWanted) focus.requestFocus() }
    return focus
}

/** Mail address, username or phone number. */
@Composable
fun IdentifierField(
    text: String,
    onText: (String) -> Unit,
    label: String,
    prompt: String,
    error: String?,
    onDone: () -> Unit,
    focus: FocusRequester? = null,
    hint: String? = null,
    enabled: Boolean = true,
    action: ImeAction = ImeAction.Next,
) = OnvoTextField(
    label = label,
    text = text,
    onTextChange = onText,
    contentType = ContentType.Username + ContentType.EmailAddress,
    prompt = prompt,
    hint = hint,
    error = error,
    isLatin = true,
    enabled = enabled,
    keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, false, KeyboardType.Email, action),
    focusRequester = focus,
    onImeAction = onDone,
)

@Composable
fun PasswordField(
    text: String,
    onText: (String) -> Unit,
    label: String,
    error: String?,
    onDone: () -> Unit,
    focus: FocusRequester? = null,
    isNew: Boolean = false,
    prompt: String = "",
    hint: String? = null,
    enabled: Boolean = true,
    action: ImeAction = ImeAction.Go,
) = OnvoTextField(
    label = label,
    text = text,
    onTextChange = onText,
    contentType = if (isNew) ContentType.NewPassword else ContentType.Password,
    prompt = prompt,
    hint = hint,
    error = error,
    isSecure = true,
    isLatin = true,
    enabled = enabled,
    keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, false, KeyboardType.Password, action),
    focusRequester = focus,
    onImeAction = onDone,
)

/**
 * The name of the account next to its password. It was typed one page earlier, and a password
 * manager only saves and fills what stands on the same page. Nobody sees or hears it.
 */
@Composable
fun AccountForAutofill(name: String) {
    if (name.isEmpty()) return
    BasicTextField(
        value = name,
        onValueChange = {},
        readOnly = true,
        modifier = Modifier
            .size(1.dp)
            .alpha(0f)
            .focusProperties { canFocus = false }
            .semantics {
                contentType = ContentType.Username
                hideFromAccessibility()
            },
    )
}

/** A username with its rule while it is typed, whether it is free, and others to tap. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UsernameField(
    username: String,
    onText: (String) -> Unit,
    problem: Problem?,
    status: NameStatus,
    ideas: ImmutableList<String>,
    onPick: (String) -> Unit,
    onDone: () -> Unit,
    focus: FocusRequester? = null,
    enabled: Boolean = true,
) {
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        OnvoTextField(
            label = tr("auth.signup.usernameLabel"),
            text = username,
            onTextChange = onText,
            contentType = ContentType.NewUsername,
            prompt = tr("auth.signup.usernamePlaceholder"),
            prefix = "@",
            error = problem?.message() ?: tr("auth.signup.errorUsername").takeIf { username.isOdd },
            isLatin = true,
            enabled = enabled,
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, false, KeyboardType.Ascii, ImeAction.Next),
            focusRequester = focus,
            onImeAction = onDone,
        )
        if (problem == null && !username.isOdd) NameLine(status)
        AnimatedVisibility(ideas.isNotEmpty()) {
            Column(Modifier.padding(top = OnvoSpacing.sm), verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
                Text(tr("auth.name.ideas"), style = OnvoTheme.type.label, color = OnvoTheme.colors.textSecondary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                    verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
                ) {
                    for (idea in ideas) {
                        OnvoButton(
                            title = leftToRight("@$idea"),
                            onClick = { onPick(idea) },
                            kind = ButtonKind.Secondary,
                            size = ButtonSize.Small,
                            enabled = enabled,
                        )
                    }
                }
            }
        }
    }
}

/**
 * A character that can never be part of a username is worth saying at once. A name that is still
 * too short is not. The @ is taken off later, because people paste handles.
 */
private val String.isOdd: Boolean
    get() = trim().let { typed -> typed.length > 31 || typed.any { it != '@' && it != '_' && it !in 'a'..'z' && it !in 'A'..'Z' && it !in '0'..'9' } }

@Composable
private fun NameLine(status: NameStatus) {
    val colors = OnvoTheme.colors
    Row(
        Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (status) {
            NameStatus.Checking -> Spinner(size = 16.dp, color = colors.textSecondary)
            NameStatus.Free -> Icon(OnvoIcon.CheckCircle, null, isSolid = true, size = 18.dp, tint = colors.repost)
            NameStatus.Taken -> Icon(OnvoIcon.CloseCircle, null, isSolid = true, size = 18.dp, tint = colors.danger)
            NameStatus.Unknown -> Unit
        }
        val key = when (status) {
            NameStatus.Unknown -> "auth.name.rule"
            NameStatus.Checking -> "auth.name.checking"
            NameStatus.Free -> "auth.name.free"
            NameStatus.Taken -> "auth.name.taken"
        }
        Text(tr(key), style = OnvoTheme.type.meta, color = if (status == NameStatus.Taken) colors.danger else colors.textSecondary)
    }
}

/** How hard a new password is to guess. Only its length is a rule. */
@Composable
fun StrengthMeter(
    strength: PasswordStrength,
    modifier: Modifier = Modifier,
) {
    val colors = OnvoTheme.colors
    val filled = when (strength) {
        PasswordStrength.None -> 0
        PasswordStrength.Short, PasswordStrength.Weak -> 1
        PasswordStrength.Good -> 2
        PasswordStrength.Strong -> 3
    }
    val tone = when (strength) {
        PasswordStrength.None, PasswordStrength.Short -> colors.textTertiary
        PasswordStrength.Weak -> colors.danger
        PasswordStrength.Good, PasswordStrength.Strong -> colors.repost
    }
    val words = when (strength) {
        PasswordStrength.None, PasswordStrength.Short -> "auth.strength.short"
        PasswordStrength.Weak -> "auth.strength.weak"
        PasswordStrength.Good -> "auth.strength.good"
        PasswordStrength.Strong -> "auth.strength.strong"
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (place in 1..3) {
                val color by animateColorAsState(if (place <= filled) tone else colors.fillPressed, OnvoMotion.fade())
                Box(Modifier.weight(1f).height(5.dp).background(color, OnvoShape.pill))
            }
        }
        Text(
            text = tr(words),
            style = OnvoTheme.type.meta,
            color = colors.textSecondary,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

/** The new password twice, for the code and for the link. */
@Composable
fun NewPasswordFields(
    recovery: RecoveryState,
    onType: (RecoveryField, String) -> Unit,
    onDone: () -> Unit,
    first: FocusRequester? = null,
) {
    val second = remember { FocusRequester() }
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg)) {
        AccountForAutofill(recovery.sentTo.orEmpty())
        Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
            PasswordField(
                text = recovery.password.text,
                onText = { onType(RecoveryField.Password, it) },
                label = tr("auth.reset.newPasswordLabel"),
                error = recovery.problem(RecoveryField.Password)?.message(),
                onDone = { second.requestFocus() },
                focus = first,
                isNew = true,
                enabled = !recovery.isBusy,
                action = ImeAction.Next,
            )
            if (recovery.problem(RecoveryField.Password) == null) {
                StrengthMeter(PasswordStrength.of(recovery.password.text, listOfNotNull(recovery.sentTo)))
            }
        }
        val problem = recovery.problem(RecoveryField.Confirmation)
        PasswordField(
            text = recovery.confirmation.text,
            onText = { onType(RecoveryField.Confirmation, it) },
            label = tr("auth.reset.confirmLabel"),
            error = if (problem == Problem.Refused) tr("auth.reset.errorGeneric") else problem?.message(),
            onDone = onDone,
            focus = second,
            isNew = true,
            enabled = !recovery.isBusy,
        )
    }
}

@Composable
fun DisplayNameField(
    text: String,
    onText: (String) -> Unit,
    error: String?,
    onDone: () -> Unit,
    focus: FocusRequester? = null,
) = OnvoTextField(
    label = tr("auth.signup.displayNameLabel"),
    text = text,
    onTextChange = onText,
    contentType = ContentType.PersonFullName,
    prompt = tr("auth.signup.displayNamePlaceholder"),
    error = error,
    limit = AuthRules.NAME_LIMIT,
    keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words, true, KeyboardType.Text, ImeAction.Next),
    focusRequester = focus,
    onImeAction = onDone,
)
