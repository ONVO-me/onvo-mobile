package me.onvo.feature.agents.connect

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.onvo.core.format.OnvoFormat
import me.onvo.design.components.ActionRow
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.InfoNote
import me.onvo.design.components.RowAccessory
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.Spinner
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.agents.list.AgentsIntent
import me.onvo.feature.agents.list.AgentsState

/** For apps that connect through an address and ask for approval by themselves. The content of a tall sheet. */
@Composable
internal fun ColumnScope.AddressSheet(
    state: AgentsState,
    onIntent: (AgentsIntent) -> Unit,
) {
    val colors = OnvoTheme.colors
    SheetHeader(tr("agents.mcp.title"))
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(OnvoSpacing.page),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg),
    ) {
        Text(tr("agents.mcp.text"), style = OnvoTheme.type.callout, color = colors.textSecondary)
        SelectionContainer(Modifier.fillMaxWidth().background(colors.fill, OnvoShape.lg)) {
            Text(
                OnvoFormat.leftToRight(state.address),
                Modifier.padding(horizontal = OnvoSpacing.lg, vertical = 14.dp),
                style = OnvoTheme.type.callout,
                color = colors.text,
            )
        }
        OnvoButton(
            tr(if (state.isAddressCopied) "agents.brief.copied" else "agents.mcp.copy"),
            { onIntent(AgentsIntent.CopyAddress) },
            icon = if (state.isAddressCopied) OnvoIcon.Check else OnvoIcon.Copy,
            size = ButtonSize.Large,
            fullWidth = true,
        )
        AnimatedVisibility(state.link.expectsApp) {
            Row(
                Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spinner()
                Text(tr("agents.mcp.waiting"), style = OnvoTheme.type.callout, color = colors.text)
            }
        }
        InfoNote(tr("agents.mcp.after") + " " + tr("agents.mcp.browser"))
        GroupedSection(isRaised = true) {
            ActionRow(
                tr("agents.mcp.guide"),
                { onIntent(AgentsIntent.OpenGuide) },
                icon = OnvoIcon.Book,
                accessory = RowAccessory.External,
            )
        }
    }
}
