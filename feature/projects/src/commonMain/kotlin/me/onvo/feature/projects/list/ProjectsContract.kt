package me.onvo.feature.projects.list

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import me.onvo.domain.build.Project
import me.onvo.domain.build.ProjectBoardState
import me.onvo.navigation.AppLink.ProjectFilter
import me.onvo.navigation.AppLink.ProjectSection

/** What the Store says about a published game. */
@Immutable
data class ProjectNumbers(
    val plays: Int?,
    /** Null without a vote. */
    val rating: Double?,
)

@Immutable
data class ProjectsState(
    val board: ProjectBoardState = ProjectBoardState(),
    val filter: ProjectFilter = ProjectFilter.All,
    val search: String = "",
    val isOnline: Boolean = true,
    val isRefreshing: Boolean = false,
    val numbers: ImmutableMap<String, ProjectNumbers> = persistentMapOf(),
    /** The game whose page stands beside the list. */
    val chosen: String? = null,
) {
    val inFilter: List<Project> get() = board.projects.filter { filter.holds(it) }
    val found: List<Project> get() = inFilter.filter { it.matches(search) }

    /** Counts appear when every page is here. Before that they would only be a part. */
    fun count(filter: ProjectFilter): Int = if (board.isComplete) board.projects.count { filter.holds(it) } else 0

    /** For a filter without games: what could be next there. Games with a version are one step away. */
    val suggested: List<Project>
        get() {
            val open = board.projects.filter { if (filter == ProjectFilter.Live) it.place == Project.Place.Drafts else it.live == null }
            return open.sortedByDescending { it.latest > 0 }.take(MOST_SUGGESTED)
        }

    private companion object {
        const val MOST_SUGGESTED = 3
    }
}

private fun ProjectFilter.holds(project: Project): Boolean = when (this) {
    ProjectFilter.All -> true
    ProjectFilter.Drafts -> project.place == Project.Place.Drafts
    ProjectFilter.Live -> project.place == Project.Place.Link
    ProjectFilter.Published -> project.place == Project.Place.Store
}

sealed interface ProjectsIntent {
    /** The list is on screen. */
    data object Load : ProjectsIntent

    data object Refresh : ProjectsIntent

    data class Search(
        val text: String,
    ) : ProjectsIntent

    data class Show(
        val filter: ProjectFilter,
    ) : ProjectsIntent

    data class Open(
        val project: Project,
        val section: ProjectSection? = null,
    ) : ProjectsIntent

    /** Plays the newest version. */
    data class Play(
        val project: Project,
    ) : ProjectsIntent

    data class CopyLink(
        val project: Project,
    ) : ProjectsIntent

    data class ShareGame(
        val project: Project,
    ) : ProjectsIntent

    data class OpenStore(
        val project: Project,
    ) : ProjectsIntent

    data object NewGame : ProjectsIntent

    data object OpenBuilder : ProjectsIntent

    data object SignIn : ProjectsIntent
}

sealed interface ProjectsEffect {
    data object RefreshFailed : ProjectsEffect
}
