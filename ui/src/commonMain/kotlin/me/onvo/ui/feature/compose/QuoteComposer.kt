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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.domain.feature.feed.Post
import me.onvo.presentation.feature.compose.QuoteComposerContract
import me.onvo.presentation.feature.compose.QuoteComposerViewModel
import me.onvo.presentation.feature.compose.bodyText
import me.onvo.ui.common.LocalOnvoStrings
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
 * Quotes an existing post with commentary (`messages.repost` with body), matching iOS `QuoteComposer`.
 */
@Composable
fun QuoteComposer(
    post: Post,
    onDismiss: () -> Unit,
    onQuoted: (Post) -> Unit,
) {
    val viewModel: QuoteComposerViewModel = koinViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val strings = LocalOnvoStrings.current

    DisposableEffect(post.id) {
        onDispose { viewModel.onIntent(QuoteComposerContract.Intent.Reset) }
    }

    ObserveAsEvents(viewModel.effect) { effect ->
        when (effect) {
            is QuoteComposerContract.Effect.Quoted -> {
                onQuoted(effect.post)
                onDismiss()
            }
            is QuoteComposerContract.Effect.Error -> {
                ToastCenter.error(effect.message.resolve(strings))
            }
        }
    }

    val quotedAuthor = if (post.isAnonymous) {
        tr("guest.name")
    } else {
        post.authorFullname?.takeIf { it.isNotBlank() }
            ?: post.authorUsername.takeIf { it.isNotBlank() }
            ?: tr("guest.name")
    }
    val quotedBody = post.content.bodyText().takeIf { it.isNotBlank() }

    ComposerSheetScaffold(
        title = tr("postMenu.quote"),
        cancelLabel = tr("replyModal.cancel"),
        onCancel = onDismiss,
        actionLabel = if (state.isPosting) tr("compose.posting") else tr("compose.publish"),
        actionEnabled = state.canPost,
        onAction = { viewModel.onIntent(QuoteComposerContract.Intent.Submit(post.id)) },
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
            ComposerTextField(
                value = state.body,
                onValueChange = { viewModel.onIntent(QuoteComposerContract.Intent.BodyChanged(it)) },
                placeholder = tr("compose.placeholder"),
                textStyle = OnvoFont.body,
                enabled = !state.isPosting,
                autofocus = true,
                minLines = 3,
            )

            // Compact quoted card preview matching iOS `QuoteComposer`.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(OnvoRadius.lg))
                    .background(OnvoColor.tertiarySystemFill)
                    .padding(OnvoSpacing.md),
                verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xs),
            ) {
                Text(
                    text = quotedAuthor,
                    style = OnvoFont.caption1.copy(fontWeight = FontWeight.SemiBold),
                    color = OnvoColor.label,
                )
                if (quotedBody != null) {
                    Text(
                        text = quotedBody,
                        style = OnvoFont.subheadline.autoDirection(),
                        color = OnvoColor.secondaryLabel,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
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
