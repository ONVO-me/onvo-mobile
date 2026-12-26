package me.onvo.feature.agents.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.design.components.pressableRow
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.CoverAspect
import me.onvo.design.media.CoverImage
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.agents.state.AgentSummary.Access
import me.onvo.feature.agents.state.AgentSummary.Activity
import me.onvo.feature.agents.state.GamesState
import me.onvo.feature.agents.words

@Composable
internal fun AgentRow(
    item: AgentItem,
    games: GamesState,
    onClick: () -> Unit,
) {
    val colors = OnvoTheme.colors
    val summary = item.summary
    val access = summary.access
    val isOver = summary.activity == Activity.Disconnected
    Row(
        Modifier.fillMaxWidth().pressableRow(onClick = onClick).padding(horizontal = OnvoSpacing.lg, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AgentMark(summary.mark, Modifier.alpha(if (isOver) 0.55f else 1f))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                summary.title.words(),
                style = OnvoTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
                color = if (isOver) colors.textSecondary else colors.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (access is Access.Game) {
                    CoverImage(
                        games.cover(access.id),
                        title = "",
                        modifier = Modifier.width(20.dp).clearAndSetSemantics {},
                        aspect = CoverAspect.Square,
                        radius = 5.dp,
                    )
                }
                Text(
                    access.words(games),
                    style = OnvoTheme.type.meta,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(summary.activity.words(), style = OnvoTheme.type.meta, color = colors.textTertiary)
        }
        Icon(OnvoIcon.ChevronRight, label = null, size = 18.dp, tint = colors.textTertiary)
    }
}
