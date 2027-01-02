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
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.domain.build.Project
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.play.PlayRequest
import me.onvo.navigation.AppLink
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

/** The creator's projects page pushed from Build / Games. */
@Composable
fun ProjectsSection() {
    val navigator = LocalNavigator.current
    val isMember by navigator.isMember.collectAsStateWithLifecycle()
    OnvoPage(
        topBar = {
            OnvoTopBar(
                title = tr("studio.list.title"),
                onBack = navigator::back,
                isLarge = false,
                actions = {
                    if (isMember) {
                        IconButton(
                            icon = OnvoIcon.Plus,
                            label = tr("studio.list.new"),
                            onClick = { navigator.present(Sheet.NewGame) },
                        )
                    }
                },
            )
        },
    ) { padding ->
        if (isMember) {
            MemberProjects(navigator, padding)
        } else {
            Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding), Alignment.Center) {
                ProjectsSignedOut({ navigator.asMember(SignInReason.Build) {} })
            }
        }
    }
}

@Composable
private fun MemberProjects(
    navigator: Navigator,
    padding: PaddingValues,
) {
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
    LaunchedEffect(model) {
        model.effects.collect { if (it == ProjectsEffect.RefreshFailed) toasts.error(Strings.text("studio.list.failed")) }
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
            ProjectsIntent.OpenBuilder -> navigator.open(Route.Create)
            ProjectsIntent.SignIn -> navigator.asMember(SignInReason.Build) {}
            else -> model.onIntent(intent)
        }
    }
    ProjectsScreen(
        state = state.copy(filter = filter, chosen = (chosen as? Route.Project)?.id),
        onIntent = ::take,
        padding = padding,
        grid = grid,
        onAnalytics = { navigator.open(Route.Analytics(null)) },
        onOpenStore = { navigator.open(AppLink.Store(category = null)) },
        onOpenAgents = { navigator.open(Route.Settings(AppLink.SettingsSection.Agents)) },
    ) { scroll.offset = it }
}

/** What everybody can play opens on its public page. A private version runs alone. */
private fun playNewest(
    project: Project,
    navigator: Navigator,
    play: PlayCenter,
) {
    if (project.latest == 0) return
    val address = project.playId(project.latest)
    if (address != null) {
        navigator.open(Route.Game(address))
    } else {
        play.open(PlayRequest(project.id, previewVersion = project.latest))
    }
}
