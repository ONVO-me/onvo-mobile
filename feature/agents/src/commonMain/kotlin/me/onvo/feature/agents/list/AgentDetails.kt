package me.onvo.feature.agents.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.components.OnvoRow
import me.onvo.design.components.pressableRow
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.SheetHeader
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverImage
import me.onvo.design.text.formatDateTime
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.agents.AgentAccess
import me.onvo.domain.agents.AgentAccess.Channel
import me.onvo.feature.agents.access.PermissionRow
import me.onvo.feature.agents.groupName
import me.onvo.feature.agents.parts.SheetActions
import me.onvo.feature.agents.state.GamesState
import me.onvo.feature.agents.words

/** Everything about one connection, and its end. The content of a tall sheet. */
@Composable
internal fun ColumnScope.AgentDetails(
    state: DetailsState,
    games: GamesState,
    onIntent: (AgentsIntent) -> Unit,
) {
    val agent = state.item.agent
    SheetHeader(tr("agents.detail.title"))
    Column(
        Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(start = OnvoSpacing.page, end = OnvoSpacing.page, top = OnvoSpacing.sm, bottom = OnvoSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
    ) {
        Head(state.item)
        agent.gameId?.takeIf { games.project(it) != null }?.let { id ->
            ProjectCard(id, agent.latestVersion?.takeIf { it > 0 }, games, onIntent)
        }
        Facts(agent)
        for ((category, permissions) in state.permissions) {
            GroupedSection(title = groupName(category), isRaised = true) { for (permission in permissions) PermissionRow(permission) }
        }
    }
    SheetActions {
        if (state.problem != null) Hint(tr(state.problem.textKey), icon = OnvoIcon.Alert, tone = HintTone.Danger)
        OnvoButton(
            tr(state.end.buttonKey),
            { onIntent(AgentsIntent.AskToEnd(true)) },
            kind = ButtonKind.Destructive,
            size = ButtonSize.Large,
            fullWidth = true,
            isLoading = state.isEnding,
        )
    }
}

@Composable
private fun Head(item: AgentItem) = Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.lg)) {
    AgentMark(item.summary.mark, size = 60.dp)
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            item.summary.title.words(),
            Modifier.semantics { heading() },
            style = OnvoTheme.type.title2,
            color = OnvoTheme.colors.text,
        )
        Text(
            tr(
                when {
                    item.agent.accountWide -> "agents.detail.fullText"
                    item.agent.gameId != null -> "agents.detail.gameText"
                    else -> "agents.detail.customText"
                },
            ),
            style = OnvoTheme.type.callout,
            color = OnvoTheme.colors.textSecondary,
        )
    }
}

@Composable
private fun ProjectCard(
    id: String,
    version: Int?,
    games: GamesState,
    onIntent: (AgentsIntent) -> Unit,
) = GroupedSection(isRaised = true) {
    Row(
        Modifier
            .fillMaxWidth()
            .pressableRow { onIntent(AgentsIntent.OpenProject(id, version)) }
            .padding(horizontal = OnvoSpacing.md, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverImage(games.cover(id), games.title(id), Modifier.width(96.dp), radius = OnvoRadius.md)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                games.title(id),
                style = OnvoTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
                color = OnvoTheme.colors.text,
            )
            Text(
                if (version != null) tr("agents.detail.build", "version" to version) else tr("agents.detail.draft"),
                style = OnvoTheme.type.meta,
                color = OnvoTheme.colors.accent,
            )
        }
        Icon(OnvoIcon.ChevronRight, label = null, size = 18.dp, tint = OnvoTheme.colors.textTertiary)
    }
}

@Composable
private fun Facts(agent: AgentAccess) = GroupedSection(isRaised = true) {
    OnvoRow(
        tr("agents.detail.connection"),
        value =
            when (agent.channel) {
                Channel.OAuth -> "MCP"
                Channel.Pair -> tr("agents.detail.oneTime")
                Channel.Key, null -> tr("agents.detail.key")
            },
    )
    agent.createdAt?.let { OnvoRow(tr("agents.detail.created"), value = formatDateTime(it)) }
    val end = agent.expiresAt
    if (end != null) {
        OnvoRow(tr("agents.detail.expires"), value = formatDateTime(end))
    } else {
        OnvoRow(tr("agents.detail.duration"), value = tr("agents.duration.none"))
    }
    if (agent.channel != Channel.Pair) {
        OnvoRow(tr("agents.detail.lastUsed"), value = agent.lastUsedAt?.let { formatDateTime(it) } ?: tr("agents.detail.never"))
    }
}
