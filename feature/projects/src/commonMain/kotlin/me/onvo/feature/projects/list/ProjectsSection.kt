package me.onvo.feature.projects.list

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.text.Strings
import me.onvo.design.controls.LocalToasts
import me.onvo.design.theme.LocalBottomInset
import me.onvo.design.theme.LocalTopInset
import me.onvo.domain.build.Project
import me.onvo.domain.build.ProjectBoardState
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.play.PlayRequest
import me.onvo.navigation.AppTab
import me.onvo.navigation.BuildSection
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.LocalSlotScroll
import me.onvo.navigation.Navigator
import me.onvo.navigation.PublicAddress
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import me.onvo.platform.system.Clipboard
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** The projects inside the Build tab. The tab draws the bars and says how much they cover. */
@Composable
fun ProjectsSection() {
    val navigator = LocalNavigator.current
    val isMember by navigator.isMember.collectAsStateWithLifecycle()
    if (isMember) {
        MemberProjects(navigator)
    } else {
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bars()), Alignment.Center) {
            ProjectsSignedOut({ navigator.asMember(SignInReason.Build) {} })
        }
    }
}

@Composable
private fun MemberProjects(navigator: Navigator) {
    val model = koinViewModel<ProjectsViewModel>()
    val state by model.state.collectAsStateWithLifecycle()
    val chosen by navigator.chosen.collectAsStateWithLifecycle()
    val filter by navigator.projectFilter.collectAsStateWithLifecycle()
    val scroll = LocalSlotScroll.current
    val toasts = LocalToasts.current
    val play = koinInject<PlayCenter>()
    val clipboard = koinInject<Clipboard>()
    val address = koinInject<PublicAddress>()
    val grid = rememberLazyGridState()

    LaunchedEffect(model) { model.onIntent(ProjectsIntent.Load) }
    val isEmpty = state.board.phase == ProjectBoardState.Phase.Loaded && state.board.projects.isEmpty()
    LaunchedEffect(navigator, isEmpty) { navigator.tellEmpty(AppTab.Build, isEmpty) }
    LaunchedEffect(model) {
        model.effects.collect { if (it == ProjectsEffect.RefreshFailed) toasts.error(Strings.text("studio.list.failed")) }
    }
    LaunchedEffect(navigator) {
        navigator.retaps(AppTab.Build).collect {
            val isAtTop = !grid.canScrollBackward
            grid.animateScrollToItem(0)
            if (isAtTop) model.onIntent(ProjectsIntent.Refresh)
        }
    }

    fun take(intent: ProjectsIntent) {
        when (intent) {
            is ProjectsIntent.Open -> navigator.choose(Route.Project(intent.project.id, intent.section), intent.project.coverName)
            is ProjectsIntent.Show -> navigator.show(intent.filter)
            is ProjectsIntent.Play -> playNewest(intent.project, navigator, play)
            is ProjectsIntent.CopyLink ->
                intent.project.link?.let {
                    clipboard.copy(address.game(it.id))
                    toasts.success(Strings.text("studio.link.copied"))
                }
            is ProjectsIntent.ShareGame -> intent.project.sharedId?.let { navigator.present(Sheet.ShareGame(it)) }
            is ProjectsIntent.OpenStore -> navigator.open(Route.Game(intent.project.id))
            ProjectsIntent.NewGame -> navigator.present(Sheet.NewGame)
            ProjectsIntent.OpenBuilder -> navigator.show(BuildSection.Create)
            ProjectsIntent.SignIn -> navigator.asMember(SignInReason.Build) {}
            else -> model.onIntent(intent)
        }
    }
    ProjectsScreen(state.copy(filter = filter, chosen = (chosen as? Route.Project)?.id), ::take, bars(), grid) { scroll.offset = it }
}

/** What the bars of the tab cover. */
@Composable
private fun bars() = PaddingValues(top = LocalTopInset.current, bottom = LocalBottomInset.current)

/** What everybody can play opens on its public page. A private version runs alone. */
private fun playNewest(
    project: Project,
    navigator: Navigator,
    play: PlayCenter,
) {
    if (project.latest == 0) return
    if (project.live == project.latest) {
        navigator.open(Route.Game(project.id))
    } else {
        play.open(PlayRequest(project.id, previewVersion = project.latest))
    }
}

/** The game that others can open: the one in the Store, or the one behind the play link. */
internal val Project.sharedId: String? get() = if (live != null) id else link?.id
