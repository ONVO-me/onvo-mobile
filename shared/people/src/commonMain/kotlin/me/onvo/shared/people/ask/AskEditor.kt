package me.onvo.shared.people.ask

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.collections.immutable.persistentListOf
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.Choice
import me.onvo.design.components.GrowingTextField
import me.onvo.design.components.Hairline
import me.onvo.design.components.InfoNote
import me.onvo.design.components.NoteTone
import me.onvo.design.components.SegmentedPills
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.SheetStyle
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.shared.tools.compose.AttachmentInput
import me.onvo.shared.tools.compose.AttachmentPlaceholder
import me.onvo.shared.tools.compose.AttachmentPreview
import me.onvo.shared.tools.compose.AttachmentTool
import me.onvo.shared.tools.compose.AttachmentTools
import me.onvo.shared.tools.compose.rememberAttachmentInput

/** More room for a question, with everything it can carry and the choice to ask with a name. */
@Composable
internal fun AskEditor(
    person: Author,
    state: AskState,
    onIntent: (AskIntent) -> Unit,
    onDismiss: () -> Unit,
    onJoin: () -> Unit,
) {
    LaunchedEffect(Unit) { onIntent(AskIntent.OpenEditor) }
    OnvoSheet(onDismiss, SheetStyle.Tall, canDismiss = !state.isSending) {
        // Uploads and the catalogue need an account.
        val input = if (state.isMember) rememberAttachmentInput { onIntent(AskIntent.Attach(it)) } else null
        AskEditorContent(person, state, onIntent, onJoin, input?.tools.orEmpty(), input)
    }
}

@Composable
internal fun ColumnScope.AskEditorContent(
    person: Author,
    state: AskState,
    onIntent: (AskIntent) -> Unit,
    onJoin: () -> Unit,
    tools: List<AttachmentTool>,
    input: AttachmentInput? = null,
) {
    val field = remember { FocusRequester() }
    var explains by rememberSaveable { mutableStateOf(false) }
    val prompts = rememberPromptDeck()
    val label = tr(if (state.isNamed) "ask.identity.message" else "profile.sendAnonymous")
    SheetHeader(label, subtitle = OnvoFormat.leftToRight("@${person.username}"))
    val closed = state.refusal?.takeIf { it.isClosed }
    if (closed != null) {
        AskClosedPanel(
            closed,
            state.isMember,
            onBack = { onIntent(AskIntent.WriteOn) },
            onJoin = onJoin,
            modifier = Modifier.weight(1f).padding(OnvoSpacing.page),
        )
        return
    }
    LaunchedEffect(Unit) { field.requestFocus() }
    Column(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.md),
        Arrangement.spacedBy(OnvoSpacing.lg),
    ) {
        state.me?.let { me ->
            SegmentedPills(
                selection = state.isNamed,
                choices =
                    persistentListOf(
                        Choice(false, tr("ask.box.anonymous"), OnvoIcon.Incognito),
                        Choice(true, me.name, OnvoIcon.Person),
                    ),
                onSelect = { onIntent(AskIntent.SetNamed(it)) },
                fullWidth = true,
                label = tr("ask.identity"),
                enabled = !state.isSending,
            )
        }
        AnimatedVisibility(!state.isNamed, enter = OnvoTheme.motion.unfold, exit = OnvoTheme.motion.fold) {
            AskAnonymousMark(tr("ask.box.who.title"), onClick = { explains = true })
        }
        AnimatedVisibility(state.isNamed, enter = OnvoTheme.motion.unfold, exit = OnvoTheme.motion.fold) {
            InfoNote(tr("ask.subheadingNamed", "username" to person.username), icon = OnvoIcon.Eye, tone = NoteTone.Warning)
        }
        GrowingTextField(
            text = state.text,
            onTextChange = { onIntent(AskIntent.Edit(it)) },
            prompt = tr("ask.box.placeholder"),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
            minLines = 4,
            maxLines = 14,
            enabled = !state.isSending,
            style = OnvoTheme.type.title2,
            focusRequester = field,
        )
        val attached = state.attachment
        if (input?.isPreparing == true) {
            AttachmentPlaceholder()
        } else if (attached != null) {
            AttachmentPreview(attached, { onIntent(AskIntent.RemoveAttachment) }.takeIf { !state.isSending })
        }
        AskProblem(state.refusal)
        AnimatedVisibility(
            state.text.isEmpty() && attached == null,
            enter = OnvoTheme.motion.unfold,
            exit = OnvoTheme.motion.fold,
        ) { AskPrompts(prompts, onPick = { onIntent(AskIntent.Edit(it)) }) }
    }
    Hairline()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.sm, vertical = OnvoSpacing.sm),
        Arrangement.spacedBy(OnvoSpacing.sm),
        Alignment.CenterVertically,
    ) {
        AttachmentTools(tools, { input?.open(it) }, Modifier.weight(1f), enabled = !state.isSending)
        AskCounter(state.left)
        OnvoButton(
            tr(if (state.isSending) "publicAsk.sending" else "ask.box.send"),
            onClick = { onIntent(AskIntent.Send(fromEditor = true)) },
            icon = OnvoIcon.Send,
            isLoading = state.isSending,
            enabled = state.canSend || state.isSending,
        )
    }
    if (explains) AskPrivacySheet { explains = false }
}
