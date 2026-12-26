package me.onvo.feature.studio.create

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import me.onvo.design.components.ActionRow
import me.onvo.design.components.Chip
import me.onvo.design.components.ChipRow
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.PullToRefresh
import me.onvo.design.components.RowAccessory
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.build.GamePlan
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameRef
import me.onvo.feature.studio.plan.IdeaPreset
import me.onvo.feature.studio.plan.PlanIntent
import me.onvo.feature.studio.plan.PlanState
import me.onvo.feature.studio.readable

/** What the Create page asks its surroundings for. */
internal class CreateActions(
    val onGame: () -> Unit = {},
    val onPicture: () -> Unit = {},
    val onStartOver: () -> Unit = {},
    val onUpload: () -> Unit = {},
    val onAgents: () -> Unit = {},
    /** A game was taken from the shelf, so the idea at the top changed. */
    val onPicked: () -> Unit = {},
)

/** The first page of Build: an idea becomes a brief here, and finished files become a game. */
@Composable
internal fun CreateScreen(
    state: CreateState,
    plan: PlanState,
    onIntent: (CreateIntent) -> Unit,
    onPlan: (PlanIntent) -> Unit,
    actions: CreateActions,
    padding: PaddingValues = PaddingValues(),
    scroll: ScrollState = rememberScrollState(),
    /** Between the bar and the page: a file that waits, or an upload that runs. */
    notice: @Composable () -> Unit = {},
) {
    PullToRefresh(
        state.isRefreshing,
        { onIntent(CreateIntent.Refresh) },
        Modifier.fillMaxSize(),
        topInset = padding.calculateTopPadding(),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(padding)
                .padding(top = OnvoSpacing.lg, bottom = OnvoSpacing.xxl),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xxl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                notice()
                Headline(Modifier.readable().padding(bottom = OnvoSpacing.lg))
                IdeaCard(plan, onPlan, actions.onGame, actions.onPicture, actions.onStartOver, Modifier.readable())
                AnimatedVisibility(plan.canRoll && !plan.plan.isStarted) { Ideas(plan.preset, { onPlan(PlanIntent.Choose(it)) }) }
            }
            Entrances(state, actions, Modifier.readable())
            RemixRail(
                state.shelf,
                plan.plan.reference?.id,
                { game ->
                    onPlan(if (plan.plan.reference?.id == game.id) PlanIntent.RemoveReference else PlanIntent.Remix(reference(game)))
                    actions.onPicked()
                },
            )
            BuildStory(Modifier.readable())
        }
    }
}

private fun reference(game: Game) = GamePlan.Reference(GameRef.of(game))

@Composable
private fun Headline(modifier: Modifier) {
    Column(modifier, Arrangement.spacedBy(OnvoSpacing.sm)) {
        Text(
            tr("studio.create.headline"),
            Modifier.semantics { heading() },
            style = OnvoTheme.type.display,
            color = OnvoTheme.colors.text,
        )
        Text(tr("studio.create.agent.how"), style = OnvoTheme.type.callout, color = OnvoTheme.colors.textSecondary)
    }
}

@Composable
private fun Ideas(
    chosen: IdeaPreset?,
    onChoose: (IdeaPreset) -> Unit,
) {
    Column(Modifier.widthIn(max = OnvoSize.readable + OnvoSpacing.page * 2).padding(top = OnvoSpacing.lg)) {
        Text(
            tr("studio.create.idea"),
            Modifier.padding(horizontal = OnvoSpacing.page),
            style = OnvoTheme.type.meta,
            color = OnvoTheme.colors.textSecondary,
        )
        ChipRow { IdeaPreset.entries.forEach { idea -> Chip(tr(idea.titleKey), { onChoose(idea) }, isOn = chosen == idea) } }
    }
}

@Composable
private fun Entrances(
    state: CreateState,
    actions: CreateActions,
    modifier: Modifier,
) {
    GroupedSection(modifier) {
        ActionRow(
            tr("studio.create.upload"),
            actions.onUpload,
            detail = tr("studio.upload.kinds"),
            icon = OnvoIcon.Upload,
            accessory = RowAccessory.Chevron,
        )
        val (title, detail) =
            when (val agent = state.agent) {
                AgentStatus.None -> "agents.entry.connect" to "studio.new.agent.body"
                AgentStatus.Waiting -> "agents.entry.waiting" to "agents.entry.waitingText"
                is AgentStatus.Connected ->
                    (if (agent.count == 1) "agents.entry.connected" else "agents.entry.connectedMany") to "agents.entry.connectedText"
            }
        ActionRow(tr(title), actions.onAgents, detail = tr(detail), icon = OnvoIcon.Bot, accessory = RowAccessory.Chevron)
    }
}
