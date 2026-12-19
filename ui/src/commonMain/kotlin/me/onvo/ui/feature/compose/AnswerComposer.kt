package me.onvo.ui.feature.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.feature.messaging.Conversation
import me.onvo.presentation.feature.compose.AnswerComposerContract
import me.onvo.presentation.feature.compose.AnswerComposerViewModel
import me.onvo.ui.common.Avatar
import me.onvo.ui.common.LocalOnvoStrings
import me.onvo.ui.common.MediaEmbed
import me.onvo.ui.common.ObserveAsEvents
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.autoDirection
import me.onvo.ui.common.resolve
import me.onvo.ui.common.tr
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing
import org.koin.compose.viewmodel.koinViewModel

/**
 * Answers an inbox question (`messages.reply`) and publishes a public thread.
 * Matches iOS `AnswerComposer`: displays the quoted question card (plus unflagged media),
 * requires non-blank answer text, and supports mutually exclusive 4:5 photo or catalog attachment.
 * Signature agreed with `feature-messaging` (#77).
 */
@Composable
fun AnswerComposer(
    question: Conversation,
    onDismiss: () -> Unit,
    onPublished: (postId: String, answer: String) -> Unit,
) {
    val viewModel: AnswerComposerViewModel = koinViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val strings = LocalOnvoStrings.current

    DisposableEffect(question.id) {
        onDispose { viewModel.onIntent(AnswerComposerContract.Intent.Reset) }
    }

    var previewBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var showCatalogSheet by remember { mutableStateOf(false) }

    val imagePicker = rememberComposerImagePicker(
        enabled = !state.isPosting && state.catalog == null,
        onCropped = { bitmap, jpegBytes ->
            previewBitmap = bitmap
            viewModel.onIntent(AnswerComposerContract.Intent.ImageSelected(jpegBytes))
        },
    )

    ObserveAsEvents(viewModel.effect) { effect ->
        when (effect) {
            is AnswerComposerContract.Effect.Published -> {
                previewBitmap = null
                onPublished(effect.post.threadId ?: effect.post.id, effect.answerText)
                onDismiss()
            }
            is AnswerComposerContract.Effect.Error -> {
                ToastCenter.error(effect.message.resolve(strings))
            }
        }
    }

    val questionAuthorName = when {
        question.otherFullName.isNotBlank() -> question.otherFullName
        !question.isAnonymous && question.otherUsername.isNotBlank() -> question.otherUsername
        else -> tr("guest.name")
    }
    val questionBody = question.lastMessage?.text?.takeIf { it.isNotBlank() }

    ComposerSheetScaffold(
        title = tr("inbox.reply"),
        cancelLabel = tr("replyModal.cancel"),
        onCancel = onDismiss,
        actionLabel = if (state.isPosting) tr("compose.posting") else tr("replyModal.publish"),
        actionEnabled = state.canPublish && !imagePicker.isBusy,
        onAction = { viewModel.onIntent(AnswerComposerContract.Intent.Publish(question.id)) },
        skipPartiallyExpanded = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 240.dp, max = 480.dp)
                .verticalScroll(rememberScrollState())
                .padding(OnvoSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        ) {
            // Quoted question card matching iOS `AnswerComposer` (34 pt avatar, secondarySystemBackground).
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(OnvoRadius.lg))
                    .background(OnvoColor.secondarySystemBackground)
                    .padding(OnvoSpacing.md),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
            ) {
                Avatar(
                    url = question.otherAvatarUrl,
                    name = questionAuthorName,
                    size = 34.dp,
                    isGuest = question.isAnonymous && question.otherAvatarUrl == null,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = questionAuthorName,
                        style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
                        color = OnvoColor.label,
                    )
                    if (questionBody != null) {
                        Text(
                            text = questionBody,
                            style = OnvoFont.subheadline.autoDirection(),
                            color = OnvoColor.secondaryLabel,
                        )
                    }
                }
            }

            if (!question.flagged) {
                QuestionAttachmentEmbed(question = question)
            }

            ComposerTextField(
                value = state.answer,
                onValueChange = { viewModel.onIntent(AnswerComposerContract.Intent.AnswerChanged(it)) },
                placeholder = tr("compose.replyPlaceholder"),
                textStyle = OnvoFont.title3,
                enabled = !state.isPosting,
                autofocus = true,
                minLines = 4,
            )

            ComposerMediaPreview(
                image = if (state.imageBytes != null) previewBitmap else null,
                enabled = !state.isPosting,
                onRemove = {
                    previewBitmap = null
                    viewModel.onIntent(AnswerComposerContract.Intent.ImageCleared)
                },
            )

            if (state.imageBytes == null) {
                ComposerCatalogButton(
                    selection = state.catalog,
                    enabled = !state.isPosting,
                    onOpenPicker = { showCatalogSheet = true },
                    onClear = { viewModel.onIntent(AnswerComposerContract.Intent.CatalogCleared) },
                )
            }
        }

        ComposerKeyboardBar {
            if (state.catalog == null) {
                ComposerPhotoPickerButton(
                    enabled = !state.isPosting && !imagePicker.isBusy,
                    onClick = imagePicker.launch,
                )
            }
            Spacer(Modifier.weight(1f))
            ComposerCharCounter(
                length = state.answer.length,
                limit = state.charLimit,
                visible = state.showCharCounter,
            )
        }
    }

    if (showCatalogSheet) {
        CatalogSheet(
            onDismiss = { showCatalogSheet = false },
            onPick = { item ->
                previewBitmap = null
                viewModel.onIntent(AnswerComposerContract.Intent.CatalogSelected(item))
            },
        )
    }
}

@Composable
private fun QuestionAttachmentEmbed(question: Conversation) {
    val snippet = question.lastMessage ?: return
    when (val content = snippet.content) {
        is PostContent.Movie -> {
            MediaEmbed(
                url = null,
                type = "movie",
                maxHeight = 180.dp,
                catalogTitle = content.movie.title,
                catalogSubtitle = content.movie.overview.takeIf { it.isNotBlank() },
                catalogArtworkUrl = content.movie.posterUrl,
            )
        }
        is PostContent.Music -> {
            MediaEmbed(
                url = null,
                type = "song",
                maxHeight = 180.dp,
                catalogTitle = content.track.title,
                catalogSubtitle = content.track.artist.takeIf { it.isNotBlank() },
                catalogArtworkUrl = content.track.artworkUrl,
            )
        }
        is PostContent.Media -> {
            val first = content.media.firstOrNull() ?: return
            MediaEmbed(
                url = first.url,
                type = first.kind.name.lowercase(),
                maxHeight = 180.dp,
            )
        }
        is PostContent.Drawing -> {
            MediaEmbed(
                url = content.imageUrl,
                type = "drawing",
                maxHeight = 180.dp,
            )
        }
        else -> {
            val url = snippet.mediaUrl?.takeIf { it.isNotBlank() } ?: return
            MediaEmbed(
                url = url,
                type = "image",
                maxHeight = 180.dp,
            )
        }
    }
}
