package me.onvo.ui.feature.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nativra.cupertino.icons.CupertinoIcon
import io.github.nativra.cupertino.icons.CupertinoIcons
import me.onvo.presentation.feature.compose.AskComposerContract
import me.onvo.presentation.feature.compose.AskComposerViewModel
import me.onvo.ui.common.LocalOnvoStrings
import me.onvo.ui.common.ObserveAsEvents
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.resolve
import me.onvo.ui.common.tr
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoSpacing
import org.koin.compose.viewmodel.koinViewModel

/**
 * Sends an anonymous (or named) question to a user (`messages.send`), opened from a profile.
 * Matches iOS `AskComposer` (.large detent): defaults to anonymous, shows an inline sent
 * confirmation view without auto-dismissing, and hosts photo picker + [IdentityAvatarButton]
 * in the keyboard accessory bar.
 */
@Composable
fun AskComposer(
    recipientId: String,
    recipientName: String,
    onDismiss: () -> Unit,
) {
    val viewModel: AskComposerViewModel = koinViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val strings = LocalOnvoStrings.current

    var previewBitmap by remember(recipientId) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(recipientId) {
        viewModel.onIntent(AskComposerContract.Intent.ConfigureRecipient(recipientId))
    }

    DisposableEffect(Unit) {
        onDispose { viewModel.onIntent(AskComposerContract.Intent.Reset) }
    }

    val imagePicker = rememberComposerImagePicker(
        enabled = !state.isSending && !state.sent,
        onCropped = { bitmap, jpegBytes ->
            previewBitmap = bitmap
            viewModel.onIntent(AskComposerContract.Intent.ImageSelected(jpegBytes))
        },
    )

    ObserveAsEvents(viewModel.effect) { effect ->
        when (effect) {
            AskComposerContract.Effect.Sent -> {
                previewBitmap = null
            }
            is AskComposerContract.Effect.Error -> {
                ToastCenter.error(effect.message.resolve(strings))
            }
        }
    }

    ComposerSheetScaffold(
        title = tr("profile.ask"),
        cancelLabel = if (state.sent) tr("common.done") else tr("replyModal.cancel"),
        onCancel = {
            viewModel.onIntent(AskComposerContract.Intent.Reset)
            onDismiss()
        },
        actionLabel = if (state.sent) {
            null
        } else if (state.isSending) {
            tr("ask.sending")
        } else {
            tr("ask.send")
        },
        actionEnabled = state.canSend && !imagePicker.isBusy,
        onAction = if (state.sent) {
            null
        } else {
            { viewModel.onIntent(AskComposerContract.Intent.Send(recipientId)) }
        },
        skipPartiallyExpanded = true,
    ) {
        if (state.sent) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 280.dp)
                    .padding(OnvoSpacing.xl),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md, Alignment.CenterVertically),
            ) {
                CupertinoIcon(
                    iconCode = CupertinoIcons.checkmarkCircleFill,
                    size = 48.dp,
                    tint = OnvoColor.brand,
                    contentDescription = null,
                )
                Text(
                    text = tr("ask.sent"),
                    style = OnvoFont.title3.copy(fontWeight = FontWeight.SemiBold),
                    color = OnvoColor.label,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 240.dp, max = 480.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(OnvoSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
            ) {
                Text(
                    text = if (state.isAnonymous) {
                        tr("ask.subheading", "username" to recipientName)
                    } else {
                        tr("ask.subheadingNamed", "username" to recipientName)
                    },
                    style = OnvoFont.subheadline,
                    color = OnvoColor.secondaryLabel,
                )

                ComposerTextField(
                    value = state.text,
                    onValueChange = { viewModel.onIntent(AskComposerContract.Intent.TextChanged(it)) },
                    placeholder = tr("ask.placeholder"),
                    textStyle = OnvoFont.title3,
                    enabled = !state.isSending,
                    autofocus = true,
                    minLines = 4,
                )

                ComposerMediaPreview(
                    image = if (state.imageBytes != null) previewBitmap else null,
                    enabled = !state.isSending,
                    onRemove = {
                        previewBitmap = null
                        viewModel.onIntent(AskComposerContract.Intent.ImageCleared)
                    },
                )
            }

            ComposerKeyboardBar {
                ComposerPhotoPickerButton(
                    enabled = !state.isSending && !imagePicker.isBusy,
                    onClick = imagePicker.launch,
                )
                IdentityAvatarButton(
                    isAnonymous = state.isAnonymous,
                    onToggle = { anon ->
                        if (!state.isSending) {
                            viewModel.onIntent(AskComposerContract.Intent.AnonymousChanged(anon))
                        }
                    },
                    size = 30.dp,
                )
                Spacer(Modifier.weight(1f))
                ComposerCharCounter(
                    length = state.text.length,
                    limit = state.charLimit,
                    visible = state.showCharCounter,
                )
            }
        }
    }
}
