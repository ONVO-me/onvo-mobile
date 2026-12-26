package me.onvo.feature.projects.list

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import me.onvo.design.components.LiveDot
import me.onvo.design.components.StatusChip
import me.onvo.design.components.StatusKind
import me.onvo.design.components.isLargeText
import me.onvo.design.text.Label
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.build.Project
import me.onvo.feature.projects.StudioText

/** Where a game stands: draft, live by link, in the Store, and whether something newer waits. */
@Composable
internal fun ProjectStatusMark(
    status: Project.Status,
    modifier: Modifier = Modifier,
    isOnArt: Boolean = false,
) {
    when (status) {
        is Project.Status.Store -> LiveMark(status, status.behind, isOnArt, modifier)
        is Project.Status.Link -> LiveMark(status, status.behind, isOnArt, modifier)
        Project.Status.Approved -> StatusChip(StatusKind.Approved, modifier, isOnArt)
        Project.Status.ChangesRequested -> StatusChip(StatusKind.ChangesRequested, modifier, isOnArt)
        Project.Status.Draft -> StatusChip(StatusKind.Draft, modifier, isOnArt)
    }
}

@Composable
private fun LiveMark(
    status: Project.Status,
    isBehind: Boolean,
    isOnArt: Boolean,
    modifier: Modifier,
) {
    val colors = OnvoTheme.colors
    val dot = if (isOnArt) colors.action else colors.ring
    Row(
        modifier
            .background(if (isOnArt) Color.Black.copy(alpha = 0.62f) else colors.accentSoft, OnvoShape.pill)
            .semantics(mergeDescendants = true) {}
            .heightIn(min = 26.dp)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        Arrangement.spacedBy(6.dp),
        Alignment.CenterVertically,
    ) {
        // Something newer waits: the dot stands still.
        if (isBehind) Box(Modifier.size(7.dp).background(dot, CircleShape)) else LiveDot(color = dot)
        Label(
            StudioText.status(status),
            style = OnvoTheme.type.caption.copy(fontWeight = FontWeight.SemiBold),
            color = if (isOnArt) Color.White else colors.accent,
            maxLines = if (isLargeText()) 3 else 1,
        )
    }
}
