package me.onvo.feature.studio.create

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import me.onvo.design.components.Chip
import me.onvo.design.components.ChipRow
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.PullToRefresh
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.build.BuildSession
import me.onvo.domain.build.GamePlan
import me.onvo.domain.games.Game
import me.onvo.domain.games.GameRef
import me.onvo.feature.studio.chat.BuildDeskState
import me.onvo.feature.studio.chat.BuildSessionRow
import me.onvo.feature.studio.plan.IdeaPreset
import me.onvo.feature.studio.plan.PlanIntent
import me.onvo.feature.studio.plan.PlanState
import me.onvo.feature.studio.readable

/** What the Create page asks its surroundings for. */
internal class CreateActions(
    val onGame: () -> Unit = {},
    val onPicture: () -> Unit = {},
    val onStartOver: () -> Unit = {},
    val onOpenChat: (String) -> Unit = {},
    val onOpenAllChats: () -> Unit = {},
    val onStartBuild: () -> Unit = {},
    /** A game was taken from the shelf, so the idea at the top changed. */
    val onPicked: () -> Unit = {},
)

/** The Create page: an idea becomes a MindWire build chat, alongside recent builds and remixable games. */
@Composable
internal fun CreateScreen(
    state: CreateState,
    plan: PlanState,
    onIntent: (CreateIntent) -> Unit,
    onPlan: (PlanIntent) -> Unit,
    actions: CreateActions,
    padding: PaddingValues = PaddingValues(),
    scroll: ScrollState = rememberScrollState(),
    deskState: BuildDeskState = BuildDeskState(),
    stateOfSession: (BuildSession) -> BuildSession.State = { it.state },
    /** Between the bar and the page: a file that waits, or an upload that runs. */
    notice: @Composable () -> Unit = {},
) {
    val canBuild = state.isMember && deskState.isOn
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
                IdeaCard(
                    state = plan,
                    onIntent = { intent ->
                        if (intent == PlanIntent.Open && canBuild) actions.onStartBuild() else onPlan(intent)
                    },
                    onGame = actions.onGame,
                    onPicture = actions.onPicture,
                    onStartOver = actions.onStartOver,
                    modifier = Modifier.readable(),
                )
                AnimatedVisibility(plan.canRoll && !plan.plan.isStarted) { Ideas(plan.preset, { onPlan(PlanIntent.Choose(it)) }) }
            }
            if (state.isMember && deskState.sessions.isNotEmpty()) {
                RecentBuildsSection(
                    sessions = deskState.sessions.take(3),
                    total = deskState.sessions.size,
                    stateOfSession = stateOfSession,
                    onOpenChat = actions.onOpenChat,
                    onOpenAll = actions.onOpenAllChats,
                    modifier = Modifier.readable(),
                )
            }
            RemixRail(
                state.shelf,
                plan.plan.reference?.id,
                { game ->
                    onPlan(if (plan.plan.reference?.id == game.id) PlanIntent.RemoveReference else PlanIntent.Remix(reference(game)))
                    actions.onPicked()
                },
            )
            if (!canBuild) BuildStory(Modifier.readable())
        }
    }
}

@Composable
private fun RecentBuildsSection(
    sessions: List<BuildSession>,
    total: Int,
    stateOfSession: (BuildSession) -> BuildSession.State,
    onOpenChat: (String) -> Unit,
    onOpenAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = tr("build.chats.title"),
                style = OnvoTheme.type.headline,
                color = OnvoTheme.colors.text,
                modifier = Modifier.semantics { heading() },
            )
            if (total > 3) {
                OnvoButton(
                    title = tr("build.chat.open"),
                    onClick = onOpenAll,
                    kind = ButtonKind.Plain,
                    size = ButtonSize.Small,
                )
            }
        }
        GroupedSection {
            sessions.forEach { session ->
                BuildSessionRow(
                    session = session,
                    state = stateOfSession(session),
                    project = null,
                    onClick = { onOpenChat(session.id) },
                )
            }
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
        Text(tr("studio.list.builder.body"), style = OnvoTheme.type.callout, color = OnvoTheme.colors.textSecondary)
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
