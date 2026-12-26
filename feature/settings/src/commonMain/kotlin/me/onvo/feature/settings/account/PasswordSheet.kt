package me.onvo.feature.settings.account

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.design.components.EmptyState
import me.onvo.design.components.InfoNote
import me.onvo.design.components.OnvoTextField
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.SheetStyle
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.settings.account.PasswordState.Field
import me.onvo.feature.settings.common.EditorSheet
import me.onvo.feature.settings.common.SettingsEffects
import me.onvo.feature.settings.common.text
import me.onvo.navigation.AppLink.SettingsSection
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet

/** The sheet for a new password, for every page that offers it. */
@Composable
fun PasswordSheet(model: PasswordViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    SettingsEffects(model.effects)
    if (!state.isOpen) return
    PasswordEditor(
        state = state,
        onIntent = model::onIntent,
        onRecover = {
            model.onIntent(PasswordIntent.Close)
            navigator.present(Sheet.RecoverPassword(state.email.orEmpty()))
        },
        onOpenAgents = {
            model.onIntent(PasswordIntent.Close)
            navigator.open(Route.Settings(SettingsSection.Agents))
        },
    )
}

@Composable
fun PasswordEditor(
    state: PasswordState,
    onIntent: (PasswordIntent) -> Unit,
    onRecover: () -> Unit,
    onOpenAgents: () -> Unit,
) {
    if (state.isDone) return PasswordChanged(state, onIntent, onOpenAgents)
    val current = remember { FocusRequester() }
    val new = remember { FocusRequester() }
    val repeated = remember { FocusRequester() }
    LaunchedEffect(Unit) { current.requestFocus() }
    LaunchedEffect(state.problem) {
        when (state.problem?.field) {
            Field.Current -> current.requestFocus()
            Field.New -> new.requestFocus()
            Field.Repeated, null -> Unit
        }
    }
    EditorSheet(
        title = tr("settings.account.changePasswordTitle"),
        onDismiss = { onIntent(PasswordIntent.Close) },
        onSave = { onIntent(PasswordIntent.Save) },
        canSave = state.canSave,
        isSaving = state.isSaving,
        action = tr("settings.password.submit"),
        style = SheetStyle.Tall,
    ) {
        Text(tr("settings.account.changePasswordDesc"), style = OnvoTheme.type.callout, color = OnvoTheme.colors.textSecondary)
        PasswordField(state, Field.Current, state.current, "settings.password.current", current, onIntent) { new.requestFocus() }
        PasswordField(state, Field.New, state.new, "settings.password.new", new, onIntent, tr("settings.password.newPlaceholder")) {
            repeated.requestFocus()
        }
        PasswordField(
            state,
            Field.Repeated,
            state.repeated,
            "settings.password.confirm",
            repeated,
            onIntent,
        ) { onIntent(PasswordIntent.Save) }
        if (state.email == null) {
            InfoNote(tr("settings.security.passwordNoEmail"), icon = OnvoIcon.Mail)
        } else {
            InfoNote(
                text = tr("settings.security.passwordHelp"),
                icon = OnvoIcon.Help,
                actionTitle = tr("settings.security.passwordReset"),
                onAction = onRecover,
            )
        }
    }
}

@Composable
private fun PasswordField(
    state: PasswordState,
    field: Field,
    text: String,
    label: String,
    focus: FocusRequester,
    onIntent: (PasswordIntent) -> Unit,
    hint: String? = null,
    onDone: () -> Unit,
) = OnvoTextField(
    label = tr(label),
    text = text,
    onTextChange = { onIntent(PasswordIntent.Type(field, it)) },
    hint = hint,
    error = state.problem(field)?.text(),
    isSecure = true,
    isLatin = true,
    enabled = !state.isSaving,
    keyboardOptions =
        KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Password,
            imeAction = if (field == Field.Repeated) ImeAction.Done else ImeAction.Next,
        ),
    contentType = if (field == Field.Current) ContentType.Password else ContentType.NewPassword,
    focusRequester = focus,
    onImeAction = onDone,
)

/** Agents have keys of their own, which a new password does not end. */
@Composable
private fun PasswordChanged(
    state: PasswordState,
    onIntent: (PasswordIntent) -> Unit,
    onOpenAgents: () -> Unit,
) = EditorSheet(
    title = tr("settings.account.changePasswordTitle"),
    onDismiss = { onIntent(PasswordIntent.Close) },
    onSave = { onIntent(PasswordIntent.Close) },
    canSave = true,
    isSaving = false,
    action = tr("agents.done"),
) {
    EmptyState(
        title = tr("settings.password.success"),
        modifier = Modifier.fillMaxWidth(),
        icon = OnvoIcon.CheckCircle,
        message = if (state.hasAgents) tr("settings.security.agentsStay") else null,
        action =
            if (state.hasAgents) {
                { OnvoButton(tr("agents.entry.manage"), onOpenAgents, icon = OnvoIcon.Bot, kind = ButtonKind.Secondary) }
            } else {
                null
            },
    )
}
