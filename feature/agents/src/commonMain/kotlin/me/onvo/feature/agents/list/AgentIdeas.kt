package me.onvo.feature.agents.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.pressableRow
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

private val ideas = listOf("wave", "rally", "skate", "hide")

/** Something to ask a connected agent for. A tap copies it. */
@Composable
internal fun AgentIdeas(onCopy: (String) -> Unit) {
    val colors = OnvoTheme.colors
    var copied by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(copied) {
        if (copied == null) return@LaunchedEffect
        delay(2.seconds)
        copied = null
    }
    GroupedSection(title = tr("agents.start.title"), footer = tr("agents.start.text")) {
        for (idea in ideas) {
            val isCopied = copied == idea
            val text = tr("agents.idea.$idea.text")
            val done = tr("agents.start.copied")
            Row(
                Modifier
                    .fillMaxWidth()
                    .pressableRow(actionLabel = tr("agents.start.copy")) {
                        onCopy(text)
                        copied = idea
                    }.semantics {
                        liveRegion = LiveRegionMode.Polite
                        if (isCopied) stateDescription = done
                    }.padding(horizontal = OnvoSpacing.lg, vertical = 11.dp),
                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        tr("agents.idea.$idea.title"),
                        style = OnvoTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.text,
                    )
                    Text(text, style = OnvoTheme.type.meta, color = colors.textSecondary)
                }
                Icon(
                    if (isCopied) OnvoIcon.Check else OnvoIcon.Copy,
                    label = null,
                    size = 20.dp,
                    tint = if (isCopied) colors.accent else colors.textSecondary,
                )
            }
        }
    }
}
