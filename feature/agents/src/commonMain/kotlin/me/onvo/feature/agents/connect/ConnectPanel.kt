package me.onvo.feature.agents.connect

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.toImmutableList
import me.onvo.design.components.ActionRow
import me.onvo.design.components.ChipBar
import me.onvo.design.components.Choice
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.components.InfoNote
import me.onvo.design.components.NoteTone
import me.onvo.design.components.RowAccessory
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.agents.AgentType
import me.onvo.feature.agents.access.AccessPicker
import me.onvo.feature.agents.list.AgentsIntent
import me.onvo.feature.agents.list.AgentsState
import me.onvo.feature.agents.list.Way

/**
 * Connecting an agent: choose the access, take one message along, wait. Part of the page while
 * there are no agents, and a sheet of its own for one more.
 */
@Composable
internal fun ConnectPanel(
    state: AgentsState,
    onIntent: (AgentsIntent) -> Unit,
    isRaised: Boolean,
    modifier: Modifier = Modifier,
) {
    val link = state.link
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl)) {
        AnimatedContent(
            link.isWaiting,
            transitionSpec = { fadeIn(OnvoMotion.fade()) togetherWith fadeOut(OnvoMotion.fade()) },
            label = "link",
        ) { isWaiting ->
            if (isWaiting) {
                WaitingCard(link, onIntent, isRaised)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl)) {
                    if (link.hasExpired) {
                        InfoNote(
                            tr("agents.connect.expiredTitle") + ". " + tr("agents.connect.expiredText"),
                            icon = OnvoIcon.Clock,
                            tone = NoteTone.Warning,
                        )
                    } else {
                        Text(tr("agents.connect.text"), style = OnvoTheme.type.callout, color = OnvoTheme.colors.textSecondary)
                    }
                    ChipBar(
                        selection = link.agentType,
                        choices = AgentType.entries.map { Choice<AgentType?>(it, tr("agents.type." + it.wire)) }.toImmutableList(),
                        onSelect = { if (it != null) onIntent(AgentsIntent.ChooseAgent(it)) },
                        margin = 0.dp,
                        label = tr("agents.type.title"),
                    )
                    AccessPicker(state.access, { onIntent(AgentsIntent.Access(it)) }, isRaised)
                }
            }
        }
        HandOver(state, onIntent)
        if (!link.isWaiting) {
            Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
                Note("agents.connect.private", OnvoIcon.Lock)
                Note("agents.android.computer", OnvoIcon.Computer)
            }
            GroupedSection(isRaised = isRaised) {
                ActionRow(
                    tr("agents.connect.mcp"),
                    { onIntent(AgentsIntent.ShowAddress(true)) },
                    detail = if (link.expectsApp) tr("agents.mcp.waiting") else null,
                    icon = OnvoIcon.Plug,
                    accessory = if (link.expectsApp) RowAccessory.Loading else RowAccessory.Chevron,
                )
            }
        }
    }
}

@Composable
private fun HandOver(
    state: AgentsState,
    onIntent: (AgentsIntent) -> Unit,
) {
    val link = state.link
    val isReady = link.isWaiting || state.access.consent != null
    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
        if (link.problem != null) {
            Hint(
                tr(link.problem.textKey),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                icon = OnvoIcon.Alert,
                tone = HintTone.Danger,
            )
        }
        OnvoButton(
            tr("agents.connect.copy"),
            { onIntent(AgentsIntent.Hand(Way.Copy)) },
            icon = OnvoIcon.Copy,
            size = ButtonSize.Large,
            fullWidth = true,
            isLoading = link.working == Way.Copy,
            enabled = isReady && link.working != Way.Share,
        )
        OnvoButton(
            tr("agents.connect.share"),
            { onIntent(AgentsIntent.Hand(Way.Share)) },
            icon = OnvoIcon.Share,
            kind = ButtonKind.Secondary,
            size = ButtonSize.Large,
            fullWidth = true,
            isLoading = link.working == Way.Share,
            enabled = isReady && link.working != Way.Copy,
        )
    }
}

@Composable
private fun Note(
    key: String,
    icon: OnvoIcon,
) = Row(
    Modifier.semantics(mergeDescendants = true) {},
    horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
) {
    Icon(icon, label = null, modifier = Modifier.padding(top = 1.dp), size = 18.dp, tint = OnvoTheme.colors.textSecondary)
    Text(tr(key), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
}
