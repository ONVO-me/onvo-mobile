package me.onvo.ui.feature.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.domain.feature.feed.Post
import me.onvo.presentation.feature.compose.EditMessageContract
import me.onvo.presentation.feature.compose.EditMessageViewModel
import me.onvo.presentation.feature.compose.bodyText
import me.onvo.ui.common.LocalOnvoStrings
import me.onvo.ui.common.ObserveAsEvents
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.resolve
import me.onvo.ui.common.tr
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing
import org.koin.compose.viewmodel.koinViewModel

/**
 * Edits an authored message (`messages.edit`), matching iOS `EditMessageSheet` (.medium detent)
 * while fixing iOS bug #15 (uses `postMenu.edit` as the nav title instead of `settings.profileForm.save`).
 */
@Composable
fun EditMessageSheet(
    post: Post,
    onDismiss: () -> Unit,
    onSaved: (Post) -> Unit,
) {
    val viewModel: EditMessageViewModel = koinViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val strings = LocalOnvoStrings.current

    LaunchedEffect(post.id) {
        viewModel.onIntent(EditMessageContract.Intent.Seed(post.id, post.content.bodyText()))
    }

    DisposableEffect(post.id) {
        onDispose { viewModel.onIntent(EditMessageContract.Intent.Reset) }
    }

    ObserveAsEvents(viewModel.effect) { effect ->
        when (effect) {
            is EditMessageContract.Effect.Saved -> {
                onSaved(effect.post)
                onDismiss()
            }
            is EditMessageContract.Effect.Error -> {
                ToastCenter.error(effect.message.resolve(strings))
            }
        }
    }

    ComposerSheetScaffold(
        title = tr("postMenu.edit"),
        cancelLabel = tr("replyModal.cancel"),
        onCancel = onDismiss,
        actionLabel = if (state.isSaving) tr("compose.posting") else tr("common.save"),
        actionEnabled = state.canSave,
        onAction = { viewModel.onIntent(EditMessageContract.Intent.Save(post.id)) },
        skipPartiallyExpanded = false,
        containerColor = OnvoColor.systemGroupedBackground,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 200.dp, max = 380.dp)
                .verticalScroll(rememberScrollState())
                .padding(OnvoSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(OnvoRadius.lg))
                    .background(OnvoColor.secondarySystemGroupedBackground)
                    .padding(OnvoSpacing.md),
            ) {
                ComposerTextField(
                    value = state.body,
                    onValueChange = { viewModel.onIntent(EditMessageContract.Intent.BodyChanged(it)) },
                    placeholder = tr("compose.placeholder"),
                    textStyle = OnvoFont.body,
                    enabled = !state.isSaving,
                    autofocus = true,
                    minLines = 3,
                    maxLines = 10,
                )
            }

            if (state.showCharCounter) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Spacer(Modifier.weight(1f))
                    ComposerCharCounter(
                        length = state.body.length,
                        limit = state.charLimit,
                        visible = true,
                    )
                }
            }
        }
    }
}
