package me.onvo.design.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.motion.AnimatedCount
import me.onvo.design.text.Label
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/**
 * The heading of a page section.
 *
 *     SectionHeader(tr("games.topRated"), actionTitle = tr("games.seeAll"), onAction = open)
 *
 * TalkBack adds the title to [actionTitle], so that ten "See all" on a page can be told apart.
 * [trailing] takes the place of the action, for a button.
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    count: Int? = null,
    actionTitle: String? = null,
    onAction: () -> Unit = {},
    trailing: (@Composable () -> Unit)? = null,
) {
    val end: (@Composable () -> Unit)? =
        trailing ?: actionTitle?.let { { SectionLink(it, title, onAction) } }
    if (isLargeText()) {
        Column(modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.sm)) {
            Heading(title, subtitle, count, Modifier)
            end?.invoke()
        }
    } else {
        Row(modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md), Alignment.CenterVertically) {
            Heading(title, subtitle, count, Modifier.weight(1f))
            end?.invoke()
        }
    }
}

@Composable
private fun Heading(
    title: String,
    subtitle: String?,
    count: Int?,
    modifier: Modifier,
) {
    val colors = OnvoTheme.colors
    val type = OnvoTheme.type
    Column(modifier.semantics(mergeDescendants = true) { heading() }, Arrangement.spacedBy(2.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, Modifier.weight(1f, fill = false).alignByBaseline(), style = type.title2, color = colors.text)
            if (count != null) {
                AnimatedCount(count, Modifier.alignByBaseline(), type.callout, colors.textTertiary)
            }
        }
        if (subtitle != null) Text(subtitle, style = type.meta, color = colors.textSecondary)
    }
}

@Composable
private fun SectionLink(
    title: String,
    section: String,
    onClick: () -> Unit,
) {
    val colors = OnvoTheme.colors
    Row(
        // The touch area is taller than this, without pushing the section away.
        Modifier.pressable(onClick = onClick).named("$title, $section").heightIn(min = 30.dp),
        Arrangement.spacedBy(2.dp),
        Alignment.CenterVertically,
    ) {
        Label(title, Modifier.clearAndSetSemantics {}, OnvoTheme.type.label, colors.textSecondary)
        Icon(OnvoIcon.ChevronRight, null, size = 16.dp.besideText(), tint = colors.textSecondary)
    }
}
