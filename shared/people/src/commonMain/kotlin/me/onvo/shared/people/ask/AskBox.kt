package me.onvo.shared.people.ask

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import me.onvo.design.components.GrowingTextField
import me.onvo.design.components.cardSurface
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.pressable
import me.onvo.design.haptics.Haptic
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.people.Author
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.SignInReason
import me.onvo.shared.tools.compose.AttachmentPreview
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * Asks [person] a question, without a name and without an account. For their profile.
 *
 * @param focuses opens the keyboard, for a link that asks for exactly this.
 * @param isEditorOpen the full editor lies over the page. It shows the same text.
 */
@Composable
fun AskBox(
    person: Author,
    modifier: Modifier = Modifier,
    focuses: Boolean = false,
    isEditorOpen: Boolean = false,
    onEditor: (Boolean) -> Unit,
) {
    val model = koinViewModel<AskViewModel>(key = "ask-${person.id}") { parametersOf(person.id) }
    val state by model.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val haptics = rememberHaptics()
    val focus = LocalFocusManager.current
    val field = remember { FocusRequester() }
    var hasFocused by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(model) {
        model.effects.collect { effect ->
            when (effect) {
                AskEffect.Sent -> {
                    haptics.play(Haptic.Success)
                    focus.clearFocus()
                    onEditor(false)
                }
                AskEffect.Refused -> haptics.play(Haptic.Failure)
            }
        }
    }
    LaunchedEffect(focuses) {
        if (!focuses || hasFocused) return@LaunchedEffect
        // The page is still sliding in, and the keyboard would make it stutter.
        delay(450)
        hasFocused = true
        field.requestFocus()
    }
    val join = { navigator.asMember(SignInReason.Join) {} }
    AskBoxContent(state, model::onIntent, onExpand = { onEditor(true) }, onJoin = join, modifier, field)
    if (isEditorOpen) AskEditor(person, state, model::onIntent, onDismiss = { onEditor(false) }, onJoin = join)
}

/** The box without anything behind it. */
@Composable
internal fun AskBoxContent(
    state: AskState,
    onIntent: (AskIntent) -> Unit,
    onExpand: () -> Unit,
    onJoin: () -> Unit,
    modifier: Modifier = Modifier,
    field: FocusRequester = remember { FocusRequester() },
) {
    val motion = OnvoTheme.motion
    AnimatedContent(
        targetState = AskFace.of(state.phase),
        modifier = modifier.fillMaxWidth().cardSurface(),
        transitionSpec = { motion.swap() using SizeTransform { _, _ -> motion.layout() } },
        label = "ask",
    ) { face ->
        when (face) {
            AskFace.Write -> AskField(state, onIntent, onExpand, field)
            is AskFace.Sent ->
                AskSentPanel(
                    face.isNamed,
                    state.isMember,
                    onAnother = { onIntent(AskIntent.WriteOn) },
                    onJoin = onJoin,
                    modifier = Modifier.padding(OnvoSpacing.lg),
                )
            is AskFace.Closed ->
                AskClosedPanel(
                    face.why,
                    state.isMember,
                    onBack = { onIntent(AskIntent.WriteOn) },
                    onJoin = onJoin,
                    modifier = Modifier.padding(OnvoSpacing.lg),
                )
        }
    }
}

/** What the box shows. Typing and sending look the same, so nothing jumps between them. */
internal sealed interface AskFace {
    data object Write : AskFace

    data class Sent(
        val isNamed: Boolean,
    ) : AskFace

    data class Closed(
        val why: AskRefusal,
    ) : AskFace

    companion object {
        fun of(phase: AskPhase): AskFace = when (phase) {
            AskPhase.Writing, is AskPhase.Sending -> Write
            is AskPhase.Sent -> Sent(phase.named)
            is AskPhase.Refused -> if (phase.why.isClosed) Closed(phase.why) else Write
        }
    }
}

@Composable
private fun AskField(
    state: AskState,
    onIntent: (AskIntent) -> Unit,
    onExpand: () -> Unit,
    field: FocusRequester,
) {
    var explains by rememberSaveable { mutableStateOf(false) }
    val prompts = rememberPromptDeck()
    val label = tr("profile.sendAnonymous")
    Column(
        Modifier.padding(start = OnvoSpacing.lg, end = OnvoSpacing.sm, top = OnvoSpacing.sm, bottom = OnvoSpacing.sm),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Box(Modifier.weight(1f).heightIn(min = OnvoSize.touch).padding(vertical = 12.dp), Alignment.TopStart) {
                GrowingTextField(
                    text = state.text,
                    onTextChange = { onIntent(AskIntent.Edit(it)) },
                    prompt = tr("ask.box.placeholder"),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
                    enabled = !state.isSending,
                    focusRequester = field,
                )
            }
            IconButton(OnvoIcon.Expand, tr("ask.box.expand"), onExpand, tint = OnvoTheme.colors.textSecondary, enabled = !state.isSending)
        }
        // Added in the full editor. It goes along, so it has to be seen here.
        AnimatedVisibility(state.attachment != null, enter = OnvoTheme.motion.unfold, exit = OnvoTheme.motion.fold) {
            state.attachment?.let { attached ->
                AttachmentPreview(
                    attached,
                    onRemove = { onIntent(AskIntent.RemoveAttachment) }.takeIf { !state.isSending },
                    modifier = Modifier.padding(end = OnvoSpacing.sm, bottom = OnvoSpacing.sm).heightIn(max = 120.dp),
                )
            }
        }
        AskProblem(state.refusal, Modifier.padding(end = OnvoSpacing.sm, bottom = OnvoSpacing.xs))
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.sm), Alignment.CenterVertically) {
            AskAnonymousMark(tr("ask.box.anonymous"), onClick = { explains = true }, Modifier.weight(1f, fill = false))
            Box(Modifier.weight(0.01f))
            AskCounter(state.left)
            if (state.text.isEmpty() && state.attachment == null) {
                val idea = tr(prompts.shown.first())
                IconButton(
                    OnvoIcon.Dice,
                    tr("ask.prompts.title"),
                    onClick = {
                        onIntent(AskIntent.Edit(idea))
                        prompts.shuffle()
                    },
                    tint = OnvoTheme.colors.textSecondary,
                )
            }
            OnvoButton(
                tr(if (state.isSending) "publicAsk.sending" else "ask.box.send"),
                onClick = { onIntent(AskIntent.Send(fromEditor = false)) },
                modifier = Modifier.padding(end = OnvoSpacing.xs),
                size = ButtonSize.Small,
                isLoading = state.isSending,
                enabled = state.canSend || state.isSending,
            )
        }
    }
    if (explains) AskPrivacySheet { explains = false }
}

/** Says that no name goes along, and opens the page that explains what that means. */
@Composable
internal fun AskAnonymousMark(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.pressable(onClick, label = tr("ask.box.who.title")).heightIn(min = OnvoSize.touch),
        Arrangement.spacedBy(6.dp),
        Alignment.CenterVertically,
    ) {
        Icon(OnvoIcon.Incognito, null, size = 18.dp, tint = OnvoTheme.colors.textSecondary)
        Text(text, style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
    }
}
