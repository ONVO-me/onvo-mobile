package me.onvo.feature.projects.builds

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.paging.PagedPhase
import me.onvo.design.components.InfoNote
import me.onvo.design.components.LoadMoreEffect
import me.onvo.design.components.LoadMoreFooter
import me.onvo.design.components.SkeletonRow
import me.onvo.design.components.SwipeAction
import me.onvo.design.components.SwipeActions
import me.onvo.design.components.SwipeTone
import me.onvo.design.components.skeleton
import me.onvo.design.controls.SheetHeader
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.projects.project.ProjectIntent
import me.onvo.feature.projects.project.ProjectSheet
import me.onvo.feature.projects.project.ProjectState

/** Every version of a game, newest first. A swipe plays one, or copies the link it is on. */
@Composable
internal fun ColumnScope.HistorySheet(
    state: ProjectState,
    onIntent: (ProjectIntent) -> Unit,
) {
    val project = state.project ?: return
    val builds = state.model.builds
    val list = rememberLazyListState()
    LoadMoreEffect(list, builds) { onIntent(ProjectIntent.LoadMoreBuilds) }
    SheetHeader(tr("studio.build.history"))
    LazyColumn(Modifier.fillMaxWidth().weight(1f), list, PaddingValues(bottom = OnvoSpacing.xl)) {
        items(builds.items, { it.version }) { build ->
            val swipes =
                buildList {
                    if (project.link?.version == build.version) {
                        add(SwipeAction(tr("studio.link.copy"), OnvoIcon.Copy) { onIntent(ProjectIntent.CopyLink) })
                    }
                    add(
                        SwipeAction(
                            tr("studio.project.preview"),
                            OnvoIcon.Play,
                            SwipeTone.Action,
                        ) { onIntent(ProjectIntent.PlayVersion(build.version)) },
                    )
                }
            SwipeActions(
                Modifier.animateItem(),
                end = swipes.toImmutableList(),
                surface = OnvoTheme.colors.sheet,
                onClick = { onIntent(ProjectIntent.Open(ProjectSheet.Version(build.version))) },
            ) { BuildRow(build, project, null) }
        }
        when {
            builds.items.isNotEmpty() -> item("more") { LoadMoreFooter(builds, { onIntent(ProjectIntent.LoadMoreBuilds) }) }
            builds.phase is PagedPhase.Failed ->
                item("failed") {
                    InfoNote(
                        tr("studio.build.failed"),
                        Modifier.padding(OnvoSpacing.page),
                        OnvoIcon.Alert,
                        actionTitle = tr("timeline.retry"),
                    ) {
                        onIntent(ProjectIntent.RetryBuilds)
                    }
                }
            else -> items(4) { Box(Modifier.skeleton().padding(vertical = 4.dp), Alignment.CenterStart) { SkeletonRow() } }
        }
    }
}
