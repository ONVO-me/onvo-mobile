package me.onvo.feature.projects

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.EntryProviderScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.result.map
import me.onvo.core.text.Strings
import me.onvo.domain.agents.AgentsRepository
import me.onvo.domain.build.EditStore
import me.onvo.domain.build.ProjectBoard
import me.onvo.domain.games.GamesRepository
import me.onvo.domain.media.UploadKind
import me.onvo.domain.media.UploadsRepository
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.session.SessionScopedCache
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.feature.projects.list.ProjectsSection
import me.onvo.feature.projects.list.ProjectsViewModel
import me.onvo.feature.projects.project.ProjectModels
import me.onvo.feature.projects.project.ProjectRoot
import me.onvo.feature.projects.project.ProjectServices
import me.onvo.feature.projects.project.ProjectViewModel
import me.onvo.navigation.Feature
import me.onvo.navigation.PublicAddress
import me.onvo.navigation.Route
import me.onvo.navigation.Slot
import me.onvo.platform.network.NetworkStatus
import org.koin.core.module.dsl.viewModel
import org.koin.core.scope.Scope
import org.koin.dsl.binds
import org.koin.dsl.module

/** The games of a creator: the list in the Build tab, and the page of each with its editors, versions and releases. */
object ProjectsFeature : Feature {
    override val modules = listOf(projectsModule)

    override val slots = mapOf<Slot, @Composable () -> Unit>(Slot.BuildProjects to { ProjectsSection() })

    override fun EntryProviderScope<Route>.screens() {
        entry<Route.Project> { ProjectRoot(it) }
    }
}

private val projectsModule =
    module {
        single<EditStore> { openEditStore() }
        single {
            val session = get<SessionStore>()
            ProjectBoard(
                builds = get(),
                store = get(),
                scope = mainScope(),
                account = { (session.state.value as? SessionState.Member)?.id },
            )
        } binds arrayOf(ProjectBoard::class, SessionScopedCache::class)
        single { ProjectModels(services(), mainScope()) } binds
            arrayOf(ProjectModels::class, SessionScopedCache::class)
        viewModel {
            val games = get<GamesRepository>()
            ProjectsViewModel(
                board = get(),
                cards = { ids ->
                    games.loadCards(ids)
                    ids.mapNotNull(games::peek)
                },
                isOnline = get<NetworkStatus>().isOnline,
            )
        }
        viewModel { (target: Route.Project) ->
            ProjectViewModel(target, get(), get(), get<NetworkStatus>().isOnline, get<PlayCenter>().stage, get<PublicAddress>()::game)
        }
    }

/** Lives as long as the app. The shared state of the projects is only touched on the main thread. */
private fun Scope.mainScope() = CoroutineScope(SupervisorJob() + get<DispatcherProvider>().main)

private fun Scope.services(): ProjectServices {
    val games = get<GamesRepository>()
    val agents = get<AgentsRepository>()
    val uploads = get<UploadsRepository>()
    return ProjectServices(
        board = get(),
        builds = get(),
        card = games::load,
        agents = agents::connections,
        upload = { picture, onProgress -> uploads.upload(picture, UploadKind.GameImage, onProgress).map { it.id } },
        untitled = { Strings.text("studio.new.untitled", it.wire) },
    )
}

/** Edits and picked pictures on this phone. They are not part of a backup. */
internal expect fun Scope.openEditStore(): EditStore
