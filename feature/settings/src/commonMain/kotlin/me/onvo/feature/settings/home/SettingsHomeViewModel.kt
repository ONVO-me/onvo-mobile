package me.onvo.feature.settings.home

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlin.time.Clock
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.error.isOffline
import me.onvo.core.state.error
import me.onvo.core.state.value
import me.onvo.core.text.Strings
import me.onvo.domain.account.AccountDetails
import me.onvo.domain.account.AccountPreferences
import me.onvo.domain.account.AccountRepository
import me.onvo.domain.account.InboxPreference
import me.onvo.domain.account.PreferencesRepository
import me.onvo.domain.agents.AgentAccess
import me.onvo.domain.agents.AgentsRepository
import me.onvo.domain.membership.Membership
import me.onvo.domain.membership.MembershipRepository
import me.onvo.domain.people.Author
import me.onvo.domain.repository.ThemeRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member
import me.onvo.domain.settings.ThemePreference
import me.onvo.feature.settings.common.SettingsViewModel
import me.onvo.platform.push.PushAccess
import me.onvo.platform.push.PushPermission

@Immutable
data class SettingsHomeState(
    /** Known without the settings, so only the first visit waits. */
    val user: Author? = null,
    /** Newer than [user] right after a change of the name. */
    val account: AccountDetails? = null,
    val error: AppError? = null,
    val isRefreshing: Boolean = false,
    val preferences: AccountPreferences? = null,
    val plan: Membership? = null,
    /** Unknown is not the same as free. */
    val isPlanKnown: Boolean = false,
    val connectedAgents: Int = 0,
    val isAgentWaiting: Boolean = false,
    val theme: ThemePreference = ThemePreference.System,
    val areNotificationsOff: Boolean = false,
    val query: String = "",
    val results: ImmutableList<SettingsEntry> = persistentListOf(),
) {
    val isWaiting: Boolean get() = user == null && account == null && error == null
    val isOffline: Boolean get() = error?.isOffline == true
    val name: String
        get() = listOfNotNull(account?.displayName, user?.displayName, username).firstOrNull { it.isNotBlank() }.orEmpty()
    val username: String? get() = (account?.username ?: user?.username)?.ifBlank { null }
    val avatarUrl: String? get() = if (account != null) account.avatarUrl else user?.avatarUrl
    val isVerified: Boolean get() = account?.isVerified ?: user?.isVerified ?: false
    val needsVerification: Boolean get() = account != null && account.email != null && !account.emailVerified
    val isInboxPaused: Boolean get() = preferences?.get(InboxPreference.Paused) == true
}

sealed interface SettingsHomeIntent {
    data object Refresh : SettingsHomeIntent

    /** Also after a visit to the system settings. */
    data object Look : SettingsHomeIntent

    data class Search(
        val query: String,
    ) : SettingsHomeIntent
}

class SettingsHomeViewModel(
    private val accounts: AccountRepository,
    session: SessionStore,
    preferences: PreferencesRepository,
    private val agents: AgentsRepository,
    private val membership: MembershipRepository,
    themes: ThemeRepository,
    private val push: PushPermission,
    private val clock: Clock,
) : SettingsViewModel<SettingsHomeState, SettingsHomeIntent>(SettingsHomeState()) {
    init {
        session.state.onEach { update { copy(user = it.member?.author) } }.launchIn(viewModelScope)
        accounts.account.onEach { update { copy(account = it.value, error = it.error) } }.launchIn(viewModelScope)
        preferences.preferences.onEach { update { copy(preferences = it.shown) } }.launchIn(viewModelScope)
        membership.status.onEach { update { copy(plan = it.value?.tier, isPlanKnown = it.value != null) } }.launchIn(viewModelScope)
        agents.connections.onEach { count(it.value.orEmpty()) }.launchIn(viewModelScope)
        themes.current.onEach { update { copy(theme = it) } }.launchIn(viewModelScope)
        push.access
            .onEach {
                update {
                    copy(
                        areNotificationsOff = it == PushAccess.Askable || it == PushAccess.Denied,
                    )
                }
            }.launchIn(viewModelScope)
        push.refresh()
        viewModelScope.launch { accounts.load() }
        viewModelScope.launch { membership.refresh(force = false) }
        viewModelScope.launch { if (agents.connections.value.value == null) agents.load() }
    }

    override fun onIntent(intent: SettingsHomeIntent) {
        when (intent) {
            SettingsHomeIntent.Refresh -> refresh()
            SettingsHomeIntent.Look -> push.refresh()
            is SettingsHomeIntent.Search ->
                update { copy(query = intent.query, results = SettingsSearch.find(intent.query, Strings.language.value).toImmutableList()) }
        }
    }

    private fun refresh() {
        viewModelScope.launch {
            update { copy(isRefreshing = true) }
            launch { agents.load() }
            launch { membership.refresh() }
            accounts.load(force = true)
            update { copy(isRefreshing = false) }
        }
    }

    private fun count(all: List<AgentAccess>) {
        val now = clock.now()
        update { copy(connectedAgents = all.count { it.isConnected(now) }, isAgentWaiting = all.any { it.isPending(now) }) }
    }
}
