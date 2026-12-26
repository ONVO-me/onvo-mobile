package me.onvo.feature.settings.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.EmptyState
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.components.InfoNote
import me.onvo.design.components.OnvoTextField
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.feature.settings.common.EditorSheet
import me.onvo.feature.settings.common.text
import me.onvo.navigation.PublicAddress
import org.koin.compose.koinInject

/** The sheet for a new username, mail address or phone number. Nothing while none is edited. */
@Composable
fun ContactEditor(
    state: ContactState,
    onIntent: (ContactIntent) -> Unit,
    address: PublicAddress = koinInject(),
) {
    val contact = state.contact ?: return
    if (state.needsConfirmation) return ConfirmationSheet(state, onIntent)
    EditorSheet(
        title = tr(contact.key),
        onDismiss = { onIntent(ContactIntent.Close) },
        onSave = { onIntent(ContactIntent.Save) },
        canSave = state.canSave,
        isSaving = state.isSaving,
    ) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        when (contact) {
            Contact.Username -> UsernameField(state, onIntent, focus, address)
            Contact.Email ->
                ContactField(
                    state,
                    onIntent,
                    focus,
                    KeyboardType.Email,
                    ContentType.EmailAddress,
                    tr("settings.security.emailUse"),
                )
            Contact.Phone ->
                ContactField(
                    state,
                    onIntent,
                    focus,
                    KeyboardType.Phone,
                    ContentType.PhoneNumber,
                    tr("settings.security.phoneNote"),
                    "+966501234567",
                )
        }
    }
}

@Composable
private fun ContactField(
    state: ContactState,
    onIntent: (ContactIntent) -> Unit,
    focus: FocusRequester,
    keyboard: KeyboardType,
    contentType: ContentType,
    hint: String?,
    prompt: String = "",
    prefix: String? = null,
) = OnvoTextField(
    label = tr(state.contact?.key.orEmpty()),
    text = state.text,
    onTextChange = { onIntent(ContactIntent.Type(it)) },
    prompt = prompt,
    prefix = prefix,
    hint = hint,
    error = state.problem?.text(),
    isLatin = true,
    enabled = !state.isSaving,
    keyboardOptions =
        KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = keyboard,
            imeAction = ImeAction.Done,
        ),
    contentType = contentType,
    focusRequester = focus,
    onImeAction = { onIntent(ContactIntent.Save) },
)

/** The old address stops working with a new name, so that is said before. */
@Composable
private fun UsernameField(
    state: ContactState,
    onIntent: (ContactIntent) -> Unit,
    focus: FocusRequester,
    address: PublicAddress,
) {
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        ContactField(state, onIntent, focus, KeyboardType.Ascii, ContentType.NewUsername, hint = null, prefix = "@")
        if (state.problem == null) {
            when (state.check) {
                ContactState.Check.None, ContactState.Check.Taken -> Unit
                ContactState.Check.Checking -> Hint(tr("settings.security.checking"), icon = OnvoIcon.Hourglass)
                ContactState.Check.Free ->
                    Hint(
                        tr("settings.security.available", "handle" to OnvoFormat.leftToRight("@" + state.text)),
                        icon = OnvoIcon.CheckCircle,
                        tone = HintTone.Success,
                    )
                ContactState.Check.Failed -> Hint(tr("settings.security.checkFailed"), icon = OnvoIcon.Alert, tone = HintTone.Warning)
            }
        }
    }
    val link = address.profile(if (state.isUsernameValid) state.text else state.current).substringAfter("://")
    InfoNote(tr("settings.security.usernameNote", "link" to OnvoFormat.leftToRight(link)), icon = OnvoIcon.Link)
}

@Composable
private fun ConfirmationSheet(
    state: ContactState,
    onIntent: (ContactIntent) -> Unit,
) = EditorSheet(
    title = tr("settings.account.email"),
    onDismiss = { onIntent(ContactIntent.Close) },
    onSave = { onIntent(ContactIntent.SendLink) },
    canSave = true,
    isSaving = state.isSendingLink,
    action = tr("verifyBanner.resend"),
) {
    EmptyState(
        title = tr("settings.security.notVerified"),
        modifier = Modifier.fillMaxWidth(),
        icon = OnvoIcon.Mail,
        message = tr("settings.security.emailUnverified", "email" to OnvoFormat.leftToRight(state.typed)),
    ) {
        OnvoButton(tr("verifyBanner.later"), { onIntent(ContactIntent.Close) }, kind = ButtonKind.Plain)
    }
}
