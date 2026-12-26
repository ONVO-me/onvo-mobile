package me.onvo.feature.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.posts.Category
import me.onvo.shared.people.leftToRight

/** Two topics beside each other, or one below the other when the text is large. */
@Composable
internal fun TopicTiles(
    topics: List<Category>,
    modifier: Modifier = Modifier,
    onOpen: (Category) -> Unit,
) {
    val columns = if (LocalDensity.current.fontScale >= LARGE_TEXT) 1 else 2
    Column(modifier, verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
        for (row in topics.chunked(columns)) {
            Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm)) {
                for (topic in row) TopicTile(topic, Modifier.weight(1f)) { onOpen(topic) }
            }
        }
    }
}

@Composable
private fun TopicTile(
    topic: Category,
    modifier: Modifier,
    onClick: () -> Unit,
) = Row(
    modifier
        .pressable(role = Role.Button, onClick = onClick)
        .background(OnvoTheme.colors.card, OnvoShape.lg)
        .heightIn(min = 56.dp)
        .padding(horizontal = 14.dp, vertical = OnvoSpacing.sm),
    Arrangement.spacedBy(OnvoSpacing.sm),
    Alignment.CenterVertically,
) {
    Icon(topic.icon, null, size = 20.dp, tint = OnvoTheme.colors.textSecondary)
    Text(tr("topic.${topic.slug}"), style = OnvoTheme.type.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

/** A topic among the results. */
@Composable
internal fun TopicRow(
    topic: Category,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) = ResultRow(modifier, onClick, tr("topic.${topic.slug}"), tr("search.topicPosts")) { Badge(topic.icon) }

/** The address somebody pasted. */
@Composable
internal fun LinkRow(
    address: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) = ResultRow(modifier, onClick, tr("search.link.open"), address.leftToRight()) { Badge(OnvoIcon.Link) }

@Composable
private fun Badge(icon: OnvoIcon) = Box(Modifier.size(46.dp).background(OnvoTheme.colors.fill, OnvoShape.pill), Alignment.Center) {
    Icon(icon, null, size = 20.dp, tint = OnvoTheme.colors.text)
}

@Composable
private fun ResultRow(
    modifier: Modifier,
    onClick: () -> Unit,
    title: String,
    detail: String,
    leading: @Composable RowScope.() -> Unit,
) = Row(
    modifier
        .pressable(role = Role.Button, onClick = onClick)
        .fillMaxWidth()
        .heightIn(min = 64.dp)
        .padding(vertical = OnvoSpacing.sm),
    Arrangement.spacedBy(OnvoSpacing.md),
    Alignment.CenterVertically,
) {
    leading()
    Column(Modifier.weight(1f)) {
        Text(title, style = OnvoTheme.type.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            detail,
            style = OnvoTheme.type.meta,
            color = OnvoTheme.colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    Icon(OnvoIcon.ChevronRight, null, size = 16.dp, tint = OnvoTheme.colors.textTertiary)
}

private const val LARGE_TEXT = 1.5f
