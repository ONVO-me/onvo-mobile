package me.onvo.feature.agents.list

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.time.Clock
import kotlinx.collections.immutable.ImmutableList
import me.onvo.core.text.Strings
import me.onvo.design.components.EmptyState
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.InfoNote
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.SheetStyle
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.agents.AgentProblem
import me.onvo.domain.games.GameAddress
import me.onvo.feature.agents.access.AccessEditor
import me.onvo.feature.agents.access.AccessIntent
import me.onvo.feature.agents.connect.AddressSheet
import me.onvo.feature.agents.connect.ConnectPanel
import me.onvo.feature.agents.parts.SkeletonGroups
import me.onvo.feature.agents.state.GamesState
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.platform.system.Clipboard
import me.onvo.platform.system.ShareSheet
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** The settings page of the agents, without its title and its scrolling. */
@Composable
fun AgentsSectionRoot(viewModel: AgentsViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navigator by rememberUpdatedState(LocalNavigator.current)
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    val clipboard = koinInject<Clipboard>()
    val share = koinInject<ShareSheet>()

    // Asking stops in the background, and starts with a fresh list after pasting somewhere else.
    LifecycleResumeEffect(viewModel) {
        viewModel.onIntent(AgentsIntent.Show)
        onPauseOrDispose { viewModel.onIntent(AgentsIntent.Hide) }
    }
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is AgentsEffect.CopySecret -> {
                    clipboard.copySecret(effect.message.text, effect.message.until - Clock.System.now())
                    haptics.success()
                    toasts.success(Strings.text(if (effect.isAgain) "agents.connect.copiedAgain" else "agents.connect.sentTitle"))
                }
                is AgentsEffect.Share -> share.shareText(effect.message.text)
                is AgentsEffect.Copy -> {
                    clipboard.copy(effect.text)
                    haptics.success()
                }
                AgentsEffect.Arrived -> {
                    haptics.success()
                    toasts.success(Strings.text("agents.entry.connected"))
                }
                is AgentsEffect.Done -> toasts.success(Strings.text(effect.textKey))
                is AgentsEffect.OpenPage -> navigator.openUrl(GameAddress.SITE + "/" + effect.path)
                is AgentsEffect.OpenProject ->
                    navigator.open(Route.Project(effect.game, version = effect.version))
            }
        }
    }
    AgentsSection(state, viewModel::onIntent)
    AgentSheets(state, viewModel::onIntent)
}

@Composable
internal fun AgentsSection(
    state: AgentsState,
    onIntent: (AgentsIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val connected = state.connected
    Column(
        modifier.widthIn(max = 640.dp).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.section),
    ) {
        when {
            connected == null && state.problem != null -> Failure(state.problem, state.isRefreshing, onIntent)
            connected == null -> SkeletonGroups(listOf(2, 4))
            else -> {
                // The list from before stays, with a word about why it is old.
                if (state.problem != null) {
                    InfoNote(
                        tr(state.problem.textKey),
                        icon = if (state.problem == AgentProblem.Offline) OnvoIcon.Offline else OnvoIcon.Alert,
                        actionTitle = tr("common.retry"),
                        onAction = { onIntent(AgentsIntent.Refresh) },
                    )
                }
                Lists(state, connected, onIntent)
            }
        }
    }
}

@Composable
private fun Lists(
    state: AgentsState,
    connected: ImmutableList<AgentItem>,
    onIntent: (AgentsIntent) -> Unit,
) {
    if (connected.isEmpty()) {
        // Nothing to look at yet, so the page is about the first agent.
        Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
            Text(
                tr("agents.connect.title"),
                Modifier.semantics { heading() },
                style = OnvoTheme.type.title2,
                color = OnvoTheme.colors.text,
            )
            ConnectPanel(state, onIntent, isRaised = false)
        }
    } else {
        Group("agents.list.connected", connected, state.games, onIntent)
        OnvoButton(
            tr("agents.list.another"),
            { onIntent(AgentsIntent.Connect(true)) },
            icon = OnvoIcon.Plus,
            kind = ButtonKind.Secondary,
            size = ButtonSize.Large,
            fullWidth = true,
        )
    }
    // The panel above already shows a single link that waits.
    if (state.pending.size > if (connected.isEmpty()) 1 else 0) Group("agents.list.pending", state.pending, state.games, onIntent)
    if (state.ended.isNotEmpty()) Group("agents.list.ended", state.ended, state.games, onIntent)
    if (state.canBuild) AgentIdeas { onIntent(AgentsIntent.CopyIdea(it)) }
    Column(Modifier.padding(horizontal = OnvoSpacing.xs), verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xs)) {
        Text(
            tr("agents.help.title"),
            Modifier.semantics { heading() },
            style = OnvoTheme.type.headline,
            color = OnvoTheme.colors.text,
        )
        Text(tr("agents.help.text"), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
    }
}

@Composable
private fun Failure(
    problem: AgentProblem,
    isLoading: Boolean,
    onIntent: (AgentsIntent) -> Unit,
) = EmptyState(
    title = tr(problem.textKey),
    icon = if (problem == AgentProblem.Offline) OnvoIcon.Offline else OnvoIcon.Alert,
) {
    OnvoButton(
        tr("common.retry"),
        { onIntent(AgentsIntent.Refresh) },
        icon = OnvoIcon.Refresh,
        kind = ButtonKind.Secondary,
        isLoading = isLoading,
    )
}

@Composable
private fun Group(
    title: String,
    agents: ImmutableList<AgentItem>,
    games: GamesState,
    onIntent: (AgentsIntent) -> Unit,
) = GroupedSection(title = tr(title), modifier = Modifier.animateContentSize(OnvoMotion.layout())) {
    for (item in agents) AgentRow(item, games) { onIntent(AgentsIntent.Open(item.agent.id)) }
}

/** What stands above the page. */
@Composable
internal fun AgentSheets(
    state: AgentsState,
    onIntent: (AgentsIntent) -> Unit,
) {
    if (state.isConnecting) {
        OnvoSheet({ onIntent(AgentsIntent.Connect(false)) }, SheetStyle.Tall) {
            SheetHeader(tr("agents.connect.another"))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(OnvoSpacing.page)) {
                ConnectPanel(state, onIntent, isRaised = true)
            }
        }
    }
    if (state.showsAddress) {
        OnvoSheet({ onIntent(AgentsIntent.ShowAddress(false)) }, SheetStyle.Tall) { AddressSheet(state, onIntent) }
    }
    if (state.access.editor != null) {
        OnvoSheet({ onIntent(AgentsIntent.Access(AccessIntent.CloseEditor)) }, SheetStyle.Tall) {
            AccessEditor(state.access) { onIntent(AgentsIntent.Access(it)) }
        }
    }
    val details = state.details
    if (details != null) {
        OnvoSheet({ onIntent(AgentsIntent.Open(null)) }, SheetStyle.Tall, canDismiss = !details.isEnding) {
            AgentDetails(details, state.games, onIntent)
        }
        if (details.isAsking) {
            ConfirmDialog(
                title = tr("agents.end.${details.end.key}Title"),
                message = tr("agents.end.${details.end.key}Text"),
                confirmTitle = tr(details.end.buttonKey),
                onConfirm = { onIntent(AgentsIntent.EndAccess) },
                onDismiss = { onIntent(AgentsIntent.AskToEnd(false)) },
                isDestructive = true,
            )
        }
    }
    if (state.link.isAskingToCancel) {
        ConfirmDialog(
            title = tr("agents.end.cancelTitle"),
            message = tr("agents.end.cancelText"),
            confirmTitle = tr("agents.connect.cancelLink"),
            onConfirm = { onIntent(AgentsIntent.CancelLink) },
            onDismiss = { onIntent(AgentsIntent.AskToCancelLink(false)) },
            isDestructive = true,
        )
    }
}

internal val End.buttonKey: String
    get() =
        when (this) {
            End.Disconnect -> "agents.detail.disconnect"
            End.Cancel -> "agents.connect.cancelLink"
            End.Remove -> "agents.detail.remove"
        }
