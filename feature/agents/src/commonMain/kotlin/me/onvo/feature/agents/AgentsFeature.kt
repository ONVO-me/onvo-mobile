package me.onvo.feature.agents

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.map
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member
import me.onvo.feature.agents.approve.ApprovalRoot
import me.onvo.feature.agents.approve.ApprovalViewModel
import me.onvo.feature.agents.authorize.AuthorizeRoot
import me.onvo.feature.agents.authorize.AuthorizeViewModel
import me.onvo.feature.agents.list.AgentsSectionRoot
import me.onvo.feature.agents.list.AgentsViewModel
import me.onvo.feature.agents.state.AgentBoard
import me.onvo.feature.agents.state.AgentGameSource
import me.onvo.feature.agents.state.AgentGames
import me.onvo.feature.agents.state.DeviceOwnerCheck
import me.onvo.feature.agents.state.OwnerCheck
import me.onvo.feature.agents.state.RepositoryGames
import me.onvo.navigation.Feature
import me.onvo.navigation.Sheet
import me.onvo.navigation.SheetScope
import me.onvo.navigation.SheetStyle
import me.onvo.navigation.Slot
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** Lets AI agents and other ONVO apps work for this account. */
object AgentsFeature : Feature {
    override val modules =
        listOf(
            module {
                single {
                    val session = get<SessionStore>()
                    // It lives as long as the app, so that a copied message still waits after a look around.
                    AgentBoard(get(), session.state.map { it.member?.id }, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))
                }
                single<AgentGameSource> { RepositoryGames(get(), get()) }
                single<OwnerCheck> { DeviceOwnerCheck(get()) }
                factory { AgentGames(get()) }
                viewModel { AgentsViewModel(get(), get(), get(), get()) }
                viewModel { (id: String) -> ApprovalViewModel(id, get(), get(), get(), get(), get()) }
                viewModel { (url: String) -> AuthorizeViewModel(url, get(), get(), get()) }
            },
        )

    override fun SheetScope.sheets() {
        sheet<Sheet.AgentRequest> { Column(Modifier.fillMaxSize()) { ApprovalRoot(it.id) } }
        sheet<Sheet.Authorize>(SheetStyle.Fitted) { Column { AuthorizeRoot(it.url) } }
    }

    override val slots = mapOf<Slot, @Composable () -> Unit>(Slot.SettingsAgents to { AgentsSectionRoot() })
}
