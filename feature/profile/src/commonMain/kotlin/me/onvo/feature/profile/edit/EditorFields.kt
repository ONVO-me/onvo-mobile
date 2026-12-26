package me.onvo.feature.profile.edit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.OnvoTextField
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.feature.profile.edit.EditProfileContract.Intent
import me.onvo.feature.profile.edit.EditProfileContract.State
import me.onvo.feature.profile.edit.EditProfileContract.UsernameCheck
import me.onvo.navigation.PublicAddress

/** Name, username and bio. */
@Composable
internal fun EditorFields(
    state: State,
    draft: ProfileDraft,
    publicUrl: (username: String) -> String,
    onIntent: (Intent) -> Unit,
) {
    val isEnabled = !state.isSaving
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl)) {
        OnvoTextField(
            label = tr("settings.profileForm.displayName"),
            text = draft.displayName,
            onTextChange = { onIntent(Intent.DisplayName(it)) },
            limit = ProfileDraft.Limit.DISPLAY_NAME,
            enabled = isEnabled,
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words, imeAction = ImeAction.Next),
            contentType = ContentType.PersonFullName,
        )
        OnvoTextField(
            label = tr("settings.account.username"),
            text = draft.username,
            onTextChange = { onIntent(Intent.Username(it)) },
            prefix = "@",
            hint =
                usernameHint(
                    state.username,
                    draft.username,
                    PublicAddress.short(publicUrl(draft.username)),
                    isNew = draft.username != state.original?.username,
                ),
            error =
                when (state.username) {
                    UsernameCheck.Invalid -> tr("settings.account.usernameInvalid")
                    UsernameCheck.Taken -> tr("settings.account.usernameTaken")
                    else -> null
                },
            isLatin = true,
            enabled = isEnabled,
            keyboardOptions =
                KeyboardOptions(
                    KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Ascii,
                    imeAction = ImeAction.Next,
                ),
            contentType = ContentType.NewUsername,
        )
        OnvoTextField(
            label = tr("settings.profileForm.bio"),
            text = draft.bio,
            onTextChange = { onIntent(Intent.Bio(it)) },
            limit = ProfileDraft.Limit.BIO,
            enabled = isEnabled,
            minLines = 3,
            maxLines = 8,
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
        )
        OnvoTextField(
            label = tr("settings.profileForm.firstName"),
            text = draft.givenName,
            onTextChange = { onIntent(Intent.GivenName(it)) },
            limit = ProfileDraft.Limit.GIVEN_NAME,
            enabled = isEnabled,
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            contentType = ContentType.PersonFirstName,
        )
    }
}

/** Says what a new name means before it is saved, because the old address stops working. */
@Composable
private fun usernameHint(
    check: UsernameCheck,
    name: String,
    address: String,
    isNew: Boolean,
): String? = when (check) {
    UsernameCheck.Checking -> tr("settings.security.checking")
    UsernameCheck.Unknown -> tr("settings.security.checkFailed")
    UsernameCheck.Free ->
        tr("settings.security.available", "handle" to OnvoFormat.leftToRight("@$name")) + "\n" +
            tr("settings.security.usernameNote", "link" to OnvoFormat.leftToRight(address))
    UsernameCheck.None -> if (isNew) null else OnvoFormat.leftToRight(address)
    UsernameCheck.Invalid, UsernameCheck.Taken -> null
}
