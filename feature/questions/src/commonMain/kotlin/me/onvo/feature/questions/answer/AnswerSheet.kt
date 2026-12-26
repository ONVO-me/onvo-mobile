package me.onvo.feature.questions.answer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.error.AppError
import me.onvo.core.error.isOffline
import me.onvo.core.error.status
import me.onvo.design.components.GrowingTextField
import me.onvo.design.components.Hairline
import me.onvo.design.components.Hint
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.SheetStyle
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.text.Label
import me.onvo.design.text.tabular
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.questions.Question
import me.onvo.shared.cards.picker.GamePicker
import me.onvo.shared.tools.compose.AttachmentPlaceholder
import me.onvo.shared.tools.compose.AttachmentPreview
import me.onvo.shared.tools.compose.AttachmentTool
import me.onvo.shared.tools.compose.AttachmentTools
import me.onvo.shared.tools.compose.ComposerAttachment
import me.onvo.shared.tools.compose.TextSpace
import me.onvo.shared.tools.compose.rememberAttachmentInput
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** Writes the public answer. Everything stays when the sheet closes. */
@Composable
internal fun AnswerSheet(
    questionId: String,
    isCovered: Boolean,
    onDismiss: () -> Unit,
    onPublished: (postId: String) -> Unit,
    onGone: () -> Unit,
    onPlans: () -> Unit,
) {
    val model = koinViewModel<AnswerViewModel>(key = "answer-$questionId") { parametersOf(questionId) }
    val state by model.state.collectAsStateWithLifecycle()
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    val close by rememberUpdatedState(onDismiss)
    val published by rememberUpdatedState(onPublished)
    val gone by rememberUpdatedState(onGone)
    val plans by rememberUpdatedState(onPlans)
    val texts = answerTexts()
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { model.onIntent(AnswerIntent.Save) }
    LaunchedEffect(model) {
        model.effects.collect { effect ->
            when (effect) {
                is AnswerEffect.Published -> {
                    haptics.success()
                    toasts.success(texts.published)
                    published(effect.postId)
                }
                AnswerEffect.Gone -> {
                    toasts.error(texts.gone)
                    gone()
                }
                AnswerEffect.AttachmentGone -> toasts.error(texts.attachmentGone)
                is AnswerEffect.Full -> {
                    haptics.warning()
                    plans()
                }
                is AnswerEffect.Failed -> toasts.error(texts.of(effect.error))
            }
        }
    }
    val dismiss = {
        model.onIntent(AnswerIntent.Save)
        close()
    }
    OnvoSheet(dismiss, SheetStyle.Tall, canDismiss = !state.isBusy) {
        var picksGame by rememberSaveable { mutableStateOf(false) }
        val input = rememberAttachmentInput { model.onIntent(AnswerIntent.Attach(it)) }
        AnswerContent(
            state = state,
            isCovered = isCovered,
            onIntent = model::onIntent,
            tools = input.tools + AttachmentTool.Game,
            isPreparing = input.isPreparing,
            onTool = { if (it == AttachmentTool.Game) picksGame = true else input.open(it) },
        )
        if (picksGame) {
            GamePicker(
                onPick = { model.onIntent(AnswerIntent.Attach(ComposerAttachment.Game(it))) },
                onDismiss = { picksGame = false },
            )
        }
    }
}

private class AnswerTexts(
    val published: String,
    val gone: String,
    val attachmentGone: String,
    private val tooFast: String,
    private val offline: String,
    private val failed: String,
) {
    fun of(error: AppError): String = when {
        error.isOffline -> offline
        error.status == 429 -> tooFast
        else -> failed
    }
}

@Composable
private fun answerTexts() = AnswerTexts(
    tr("inbox.published"),
    tr("questions.answer.gone"),
    tr("questions.answer.attachmentGone"),
    tr("questions.answer.tooFast"),
    tr("ask.error.offline"),
    tr("dm.failed"),
)

@Composable
internal fun ColumnScope.AnswerContent(
    state: AnswerState,
    isCovered: Boolean,
    onIntent: (AnswerIntent) -> Unit,
    tools: List<AttachmentTool>,
    onTool: (AttachmentTool) -> Unit,
    isPreparing: Boolean = false,
    focuses: Boolean = true,
) {
    val question = state.question
    val field = remember { FocusRequester() }
    val scroll = rememberScrollState()
    val label = tr("questions.answer.title")
    LaunchedEffect(focuses) { if (focuses) field.requestFocus() }
    SheetHeader(tr("inbox.question.reply"), subtitle = tr("questions.answer.everyone"))
    Column(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(scroll)
            .padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.sm),
    ) {
        if (question != null) Asked(question, isCovered)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md)) {
            Avatar(state.me?.avatarUrl, state.me?.name.orEmpty(), size = 40.dp)
            Column(Modifier.weight(1f).padding(top = 9.dp), Arrangement.spacedBy(OnvoSpacing.md)) {
                GrowingTextField(
                    text = state.text,
                    onTextChange = { onIntent(AnswerIntent.Edit(it)) },
                    prompt = tr("replyModal.placeholder"),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
                    minLines = 3,
                    maxLines = 40,
                    enabled = !state.isBusy,
                    focusRequester = field,
                )
                val attached = state.attachment
                if (isPreparing) {
                    AttachmentPlaceholder()
                } else if (attached != null) {
                    AttachmentPreview(attached, { onIntent(AnswerIntent.RemoveAttachment) }.takeIf { !state.isBusy })
                }
                AnimatedVisibility(
                    attached != null && state.text.isBlank(),
                    enter = OnvoTheme.motion.unfold,
                    exit = OnvoTheme.motion.fold,
                ) { Hint(tr("questions.answer.needsText"), icon = OnvoIcon.Info) }
                if (question != null) {
                    Hint(
                        tr(if (question.isAnonymous) "inbox.question.replyNoteAnonymous" else "inbox.question.replyNoteNamed"),
                        icon = OnvoIcon.Globe,
                    )
                }
            }
        }
    }
    Hairline()
    Row(
        Modifier.fillMaxWidth().padding(start = OnvoSpacing.sm, end = OnvoSpacing.page, top = OnvoSpacing.sm, bottom = OnvoSpacing.sm),
        Arrangement.spacedBy(OnvoSpacing.sm),
        Alignment.CenterVertically,
    ) {
        AttachmentTools(tools, onTool, Modifier.weight(1f), enabled = !state.isBusy && !isPreparing)
        AnswerSpace(state.space)
        OnvoButton(
            tr(if (state.isBusy) "compose.posting" else "replyModal.publish"),
            { onIntent(AnswerIntent.Publish) },
            isLoading = state.isBusy,
            enabled = state.canPublish || state.isBusy,
        )
    }
}

/** The question above the answer, joined by a line the way it will look in the posts. */
@Composable
private fun Asked(
    question: Question,
    isCovered: Boolean,
) {
    val person = question.author?.takeUnless { question.isAnonymous }
    val name = person?.name ?: tr("guest.name")
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(OnvoSpacing.md)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Avatar(person?.avatarUrl, name, size = 40.dp, isGuest = person == null)
            Box(
                Modifier
                    .padding(vertical = 6.dp)
                    .width(2.dp)
                    .weight(1f)
                    .background(OnvoTheme.colors.fillPressed, CircleShape),
            )
        }
        Column(Modifier.weight(1f).padding(top = 2.dp, bottom = OnvoSpacing.xl), Arrangement.spacedBy(2.dp)) {
            Text(name, style = OnvoTheme.type.label, color = OnvoTheme.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val words =
                when {
                    isCovered -> tr("inbox.row.hidden")
                    else -> question.body?.takeIf { it.isNotBlank() } ?: tr("media.photo")
                }
            Text(
                words,
                Modifier.fillMaxWidth(),
                style = OnvoTheme.type.body.copy(textDirection = TextDirection.Content),
                color = OnvoTheme.colors.textSecondary,
                maxLines = 8,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AnswerSpace(space: TextSpace) {
    val left =
        when (space) {
            TextSpace.Plenty -> return
            is TextSpace.Left -> space.count
            is TextSpace.Over -> -space.count
        }
    val spoken = if (left < 0) tr("questions.answer.over", "count" to -left) else tr("ask.box.left", "count" to left)
    Label(
        "$left",
        Modifier.clearAndSetSemantics {
            contentDescription = spoken
            if (left < 0 || left % 40 == 0) liveRegion = LiveRegionMode.Polite
        },
        style = OnvoTheme.type.meta.tabular(),
        color = if (left < 0) OnvoTheme.colors.danger else OnvoTheme.colors.textSecondary,
    )
}
