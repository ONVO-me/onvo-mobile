package me.onvo.feature.studio.importing

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import me.onvo.core.paging.PagedList
import me.onvo.core.paging.PagedState
import me.onvo.design.components.EmptyState
import me.onvo.design.components.ErrorState
import me.onvo.design.components.InlineErrorState
import me.onvo.design.components.pressableRow
import me.onvo.design.controls.SheetHeader
import me.onvo.design.controls.Spinner
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.build.BuildRepository
import me.onvo.domain.build.Project
import me.onvo.feature.studio.readable
import org.koin.compose.viewmodel.koinViewModel

internal class ProjectChoiceViewModel(
    builds: BuildRepository,
) : ViewModel() {
    val projects = PagedList(viewModelScope, builds.projects(), id = Project::id)
}

@Composable
internal fun ColumnScope.ProjectChoiceRoot(onPick: (Project) -> Unit) {
    val model = koinViewModel<ProjectChoiceViewModel>()
    val state by model.projects.state.collectAsStateWithLifecycle()
    LaunchedEffect(model) { model.projects.load() }
    ProjectChoice(state, onPick, { model.projects.refresh() }, { model.projects.loadMore() }) { model.projects.loadMore(it) }
}

/** Which of the own games gets the files. */
@Composable
internal fun ColumnScope.ProjectChoice(
    state: PagedState<Project>,
    onPick: (Project) -> Unit,
    onRetry: () -> Unit,
    onMore: () -> Unit,
    onSeen: (Project) -> Unit,
) {
    SheetHeader(tr("studio.list.title"))
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        val error = state.error
        when {
            state.items.isNotEmpty() -> Unit
            error != null -> item { ErrorState(error, Modifier.padding(top = 40.dp), onRetry = onRetry) }
            state.isEmpty ->
                item {
                    EmptyState(
                        tr("agents.access.chooseGame"),
                        Modifier.padding(top = 24.dp),
                        icon = OnvoIcon.Hammer,
                        message = tr("studio.list.signedOut.body"),
                    )
                }
            else -> items(6) { ProjectLineSkeleton(Modifier.readable().padding(vertical = OnvoSpacing.sm)) }
        }
        items(state.items, key = { it.id }) { project ->
            LaunchedEffect(project.id) { onSeen(project) }
            Box(Modifier.fillMaxWidth().pressableRow { onPick(project) }, Alignment.Center) {
                ProjectLine(project, Modifier.readable().padding(vertical = OnvoSpacing.sm))
            }
        }
        val moreError = state.moreError
        if (moreError != null) {
            item { InlineErrorState(moreError, onRetry = onMore) }
        } else if (state.isLoadingMore) {
            item { Spinner(Modifier.padding(OnvoSpacing.lg)) }
        }
    }
}
