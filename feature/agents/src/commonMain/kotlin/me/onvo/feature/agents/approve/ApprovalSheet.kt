package me.onvo.feature.agents.approve

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.format.OnvoFormat
import me.onvo.core.text.Strings
import me.onvo.design.components.EmptyState
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.components.InfoNote
import me.onvo.design.components.NoteTone
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.SheetStyle
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.agents.AgentRequest
import me.onvo.feature.agents.access.AccessEditor
import me.onvo.feature.agents.access.AccessIntent
import me.onvo.feature.agents.access.AccessPicker
import me.onvo.feature.agents.approve.ApprovalState.Answer
import me.onvo.feature.agents.approve.ApprovalState.Step
import me.onvo.feature.agents.list.AgentMark
import me.onvo.feature.agents.parts.QuestionPage
import me.onvo.feature.agents.parts.SkeletonGroups
import me.onvo.feature.agents.state.AgentSummary
import me.onvo.navigation.AppLink
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun ColumnScope.ApprovalRoot(
    id: String,
    viewModel: ApprovalViewModel = koinViewModel(key = "agent-$id") { parametersOf(id) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navigator by rememberUpdatedState(LocalNavigator.current)
    val browser = LocalUriHandler.current
    val haptics = rememberHaptics()
    val toasts = LocalToasts.current
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is ApprovalEffect.Answered -> {
                    if (effect.isAllowed) {
                        haptics.success()
                        toasts.success(Strings.text("agents.approve.allowed"))
                    }
                    navigator.dismiss()
                    // The app that asked waits for this. Without a browser the answer has arrived all the same.
                    effect.url?.let { runCatching { browser.openUri(it) } }
                }
            }
        }
    }
    ApprovalSheet(state, viewModel::onIntent) {
        navigator.dismiss()
        navigator.open(Route.Settings(AppLink.SettingsSection.Agents))
    }
    if (state.access.editor != null) {
        OnvoSheet({ viewModel.onIntent(ApprovalIntent.Access(AccessIntent.CloseEditor)) }, SheetStyle.Tall) {
            AccessEditor(state.access) { viewModel.onIntent(ApprovalIntent.Access(it)) }
        }
    }
}

@Composable
internal fun ColumnScope.ApprovalSheet(
    state: ApprovalState,
    onIntent: (ApprovalIntent) -> Unit,
    onBack: () -> Unit,
) {
    SheetHeader(tr("agents.access.title"))
    when (val step = state.step) {
        Step.Loading -> SkeletonGroups(listOf(1, 4), Modifier.padding(OnvoSpacing.page))
        is Step.Question -> Question(step.request, state, onIntent)
        Step.OnComputer -> Explanation(tr("agents.approve.computer"), OnvoIcon.Computer, onBack)
        Step.Elsewhere -> Explanation(tr("agents.android.elsewhere"), OnvoIcon.Globe, onBack)
        Step.Expired -> Explanation(tr("agents.approve.expired"), OnvoIcon.Clock, onBack)
        is Step.Failed -> Explanation(tr(step.problem.textKey), OnvoIcon.Alert, onBack) { onIntent(ApprovalIntent.Retry) }
    }
}

@Composable
private fun ColumnScope.Question(
    request: AgentRequest,
    state: ApprovalState,
    onIntent: (ApprovalIntent) -> Unit,
) {
    val colors = OnvoTheme.colors
    QuestionPage(
        isTall = true,
        actions = {
            if (state.problem != null) {
                Hint(
                    tr(state.problem.textKey),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    icon = OnvoIcon.Alert,
                    tone = HintTone.Danger,
                )
            } else if (state.access.choice.kind == null) {
                Hint(tr("agents.approve.choose"))
            }
            OnvoButton(
                tr("agents.approve.allow"),
                { onIntent(ApprovalIntent.Allow) },
                size = ButtonSize.Large,
                fullWidth = true,
                isLoading = state.answering == Answer.Allow,
                enabled = state.canAllow || state.answering == Answer.Allow,
            )
            OnvoButton(
                tr("agents.approve.refuse"),
                { onIntent(ApprovalIntent.Refuse) },
                kind = ButtonKind.Secondary,
                size = ButtonSize.Large,
                fullWidth = true,
                isLoading = state.answering == Answer.Refuse,
                enabled = state.answering != Answer.Allow,
            )
        },
    ) {
        Column(
            Modifier.padding(OnvoSpacing.page),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
        ) {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
            ) {
                AgentMark(AgentSummary.Mark.of(request.name), size = 68.dp)
                Text(
                    if (state.username == null) {
                        tr("agents.approve.questionNoName", "name" to request.name)
                    } else {
                        tr("agents.approve.question", "name" to request.name, "handle" to OnvoFormat.leftToRight("@" + state.username))
                    },
                    Modifier.semantics { heading() },
                    style = OnvoTheme.type.title2,
                    color = colors.text,
                    textAlign = TextAlign.Center,
                )
                Text(
                    tr("agents.approve.returnTo", "destination" to OnvoFormat.leftToRight(request.destination)),
                    style = OnvoTheme.type.meta,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }
            InfoNote(tr("agents.approve.app"), icon = OnvoIcon.Shield, tone = NoteTone.Warning)
            // The sheet already carries the title of this list.
            AccessPicker(state.access, { onIntent(ApprovalIntent.Access(it)) }, isRaised = true, title = null)
        }
    }
}

@Composable
private fun ColumnScope.Explanation(
    text: String,
    icon: OnvoIcon,
    onBack: () -> Unit,
    onRetry: (() -> Unit)? = null,
) = EmptyState(
    title = tr("agents.approve.unavailable"),
    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = OnvoSpacing.xxl),
    message = text,
    icon = icon,
) {
    if (onRetry != null) OnvoButton(tr("common.retry"), onRetry, icon = OnvoIcon.Refresh)
    OnvoButton(tr("agents.approve.back"), onBack, kind = ButtonKind.Secondary)
}
