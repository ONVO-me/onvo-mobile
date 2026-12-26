package me.onvo.feature.projects.builds

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import me.onvo.design.components.FlowLayout
import me.onvo.design.components.isLargeText
import me.onvo.design.components.pressableRow
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.build.GameBuild
import me.onvo.domain.build.Project
import me.onvo.feature.projects.StudioText

/** One version: number, where it is played, when it came and for how many it is. [onOpen] is null when a parent takes the taps. */
@Composable
internal fun BuildRow(
    build: GameBuild,
    project: Project,
    onOpen: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = OnvoTheme.colors
    val isLarge = isLargeText()
    val state = @Composable { BuildStateMark(project.state(build)) }
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onOpen == null) Modifier else Modifier.pressableRow(onClick = onOpen))
            .semantics(mergeDescendants = true) {}
            .heightIn(min = 60.dp)
            .padding(horizontal = OnvoSpacing.lg, vertical = 10.dp),
        Arrangement.spacedBy(OnvoSpacing.sm),
        Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            FlowLayout(spacing = 6.dp, lineSpacing = 0.dp) {
                Text(tr("studio.build.version", "version" to build.version), style = OnvoTheme.type.callout, color = colors.text)
                if (build.version == project.latest) {
                    Text(
                        tr("studio.build.latest"),
                        Modifier.align(Alignment.CenterVertically),
                        style = OnvoTheme.type.caption,
                        color = colors.textSecondary,
                    )
                }
            }
            Text(
                StudioText.joined(StudioText.date(build.createdAt), StudioText.capacity(build.manifest)),
                style = OnvoTheme.type.meta,
                color = colors.textSecondary,
            )
            if (isLarge) state()
        }
        if (!isLarge) state()
        Icon(OnvoIcon.ChevronRight, null, size = 18.dp, tint = colors.textTertiary)
    }
}

/** Where a version can be played. */
@Composable
internal fun BuildStateMark(
    state: Project.VersionState,
    modifier: Modifier = Modifier,
) {
    val colors = OnvoTheme.colors
    val (ink, surface) =
        when (state) {
            Project.VersionState.StoreAndLink,
            Project.VersionState.Store,
            Project.VersionState.Link,
            Project.VersionState.Approved,
            -> colors.accent to colors.accentSoft
            Project.VersionState.ChangesRequested -> colors.danger to colors.dangerSoft
            Project.VersionState.Private -> colors.textSecondary to colors.fill
        }
    Label(
        StudioText.state(state),
        modifier.background(surface, OnvoShape.pill).padding(horizontal = 10.dp, vertical = 4.dp),
        style = OnvoTheme.type.caption.copy(fontWeight = FontWeight.SemiBold),
        color = ink,
    )
}
