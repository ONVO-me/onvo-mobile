package me.onvo.feature.auth.steps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.components.Hint
import me.onvo.design.controls.OnvoButton
import me.onvo.design.components.OnvoTextField
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.account.RecoveryCode
import me.onvo.feature.auth.parts.AuthTools
import me.onvo.feature.auth.parts.IdentifierField
import me.onvo.feature.auth.parts.NewPasswordFields
import me.onvo.feature.auth.parts.SentTo
import me.onvo.feature.auth.parts.StepLink
import me.onvo.feature.auth.parts.StepPage
import me.onvo.feature.auth.parts.message
import me.onvo.feature.auth.parts.rememberFirstFocus
import me.onvo.feature.auth.recovery.RecoveryField
import me.onvo.feature.auth.recovery.RecoveryState

/** Asks for a mail with a code. The answer is the same whether the account exists or not. */
@Composable
internal fun RecoverStep(
    recovery: RecoveryState,
    onType: (RecoveryField, String) -> Unit,
    onSend: () -> Unit,
    onBack: () -> Unit,
    onClose: (() -> Unit)?,
) {
    StepPage(tr("auth.forgot.title"), tr("auth.forgot.description"), onBack, onClose, actions = {
        OnvoButton(tr("auth.recover.send"), onSend, size = ButtonSize.Large, fullWidth = true, isLoading = recovery.isBusy)
    }) {
        IdentifierField(
            text = recovery.identifier,
            onText = { onType(RecoveryField.Identifier, it) },
            label = tr("auth.forgot.identifierLabel"),
            prompt = tr("auth.forgot.identifierPlaceholder"),
            hint = tr("auth.recover.noAddress"),
            error = recovery.problem(RecoveryField.Identifier)?.message(),
            onDone = onSend,
            focus = rememberFirstFocus(),
            enabled = !recovery.isBusy,
            action = ImeAction.Send,
        )
    }
}

/** The code from the mail together with the new password. The account cannot be changed here. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RecoverCodeStep(
    recovery: RecoveryState,
    isBusy: Boolean,
    tools: AuthTools,
    onType: (RecoveryField, String) -> Unit,
    onSubmit: () -> Unit,
    onSendAgain: () -> Unit,
    onChange: () -> Unit,
    onBack: () -> Unit,
    onClose: (() -> Unit)?,
) {
    StepPage(tr("auth.reset.codeTitle"), tr("auth.forgot.sentText"), onBack, onClose, actions = {
        OnvoButton(tr("auth.reset.submit"), onSubmit, size = ButtonSize.Large, fullWidth = true, isLoading = isBusy)
    }) {
        Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg)) {
            SentTo(recovery.sentTo.orEmpty(), tr("auth.forgot.differentAccount"), onChange, enabled = !isBusy)
            Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
                OnvoTextField(
                    label = tr("auth.reset.codeLabel"),
                    text = RecoveryCode.grouped(recovery.code.text),
                    onTextChange = { onType(RecoveryField.Code, it) },
                    prompt = CODE_SAMPLE,
                    error = recovery.problem(RecoveryField.Code)?.message(),
                    isLatin = true,
                    enabled = !isBusy,
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.Characters, false, KeyboardType.Ascii, ImeAction.Next),
                    contentType = ContentType.SmsOtpCode,
                    focusRequester = rememberFirstFocus(),
                )
                if (recovery.needsNewCode) {
                    OnvoButton(
                        title = tr("auth.recover.send"),
                        onClick = onSendAgain,
                        icon = OnvoIcon.Refresh,
                        kind = ButtonKind.Secondary,
                        size = ButtonSize.Small,
                        enabled = !isBusy,
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        StepLink(tr("auth.code.paste"), tools.pasteCode, enabled = !isBusy)
                        if (tools.openMail != null) StepLink(tr("auth.code.openMail"), tools.openMail)
                    }
                    Hint(tr("auth.step.code.spam"))
                }
            }
            NewPasswordFields(recovery, onType, onSubmit)
        }
    }
}

private const val CODE_SAMPLE = "ABCD 2345"
