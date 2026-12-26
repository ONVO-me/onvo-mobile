package me.onvo.feature.agents.list

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.onvo.core.result.AppResult
import me.onvo.core.state.error
import me.onvo.core.state.value
import me.onvo.domain.agents.AgentAccess
import me.onvo.domain.agents.AgentConsent
import me.onvo.domain.agents.AgentMessage
import me.onvo.domain.agents.AgentPermission
import me.onvo.domain.agents.AgentProblem
import me.onvo.domain.agents.AgentType
import me.onvo.domain.agents.AgentWords
import me.onvo.domain.agents.AgentsRepository
import me.onvo.feature.agents.access.AccessIntent
import me.onvo.feature.agents.access.AccessModel
import me.onvo.feature.agents.access.AccessState
import me.onvo.feature.agents.state.AgentBoard
import me.onvo.feature.agents.state.AgentChoice
import me.onvo.feature.agents.state.AgentGames
import me.onvo.feature.agents.state.AgentSummary
import me.onvo.feature.agents.state.BoardState
import me.onvo.feature.agents.state.Ending
import me.onvo.feature.agents.state.GamesState
import me.onvo.feature.agents.state.Handed
import me.onvo.feature.agents.state.OwnerCheck
import me.onvo.feature.agents.state.problem
import me.onvo.mvi.MviViewModel

@Immutable
data class AgentItem(
    val agent: AgentAccess,
    val summary: AgentSummary,
)

/** How a message leaves the app. */
enum class Way { Copy, Share }

/** How a connection ends. The texts follow [key]. */
enum class End(
    val key: String,
) {
    Disconnect("disconnect"),
    Cancel("cancel"),
    Remove("remove"),
}

@Immutable
data class DetailsState(
    val item: AgentItem,
    /** What the agent may do, by group. Empty for full access and while the list loads. */
    val permissions: ImmutableList<Pair<String, List<AgentPermission>>> = persistentListOf(),
    val end: End,
    val isAsking: Boolean = false,
    val isEnding: Boolean = false,
    val problem: AgentProblem? = null,
)

@Immutable
data class AgentsState(
    /** Null until the list arrived once. */
    val connected: ImmutableList<AgentItem>? = null,
    val pending: ImmutableList<AgentItem> = persistentListOf(),
    val ended: ImmutableList<AgentItem> = persistentListOf(),
    val isRefreshing: Boolean = false,
    /** Why there is nothing to show, or why the list is old. */
    val problem: AgentProblem? = null,
    val games: GamesState = GamesState(),
    val access: AccessState = AccessState(),
    val link: LinkState = LinkState(),
    /** The sheet for one more agent. */
    val isConnecting: Boolean = false,
    /** The sheet with the address for apps. */
    val showsAddress: Boolean = false,
    val address: String = "",
    val isAddressCopied: Boolean = false,
    val details: DetailsState? = null,
) {
    /** At least one agent can build games, so ideas for one make sense. */
    val canBuild: Boolean
        get() = connected.orEmpty().any { it.agent.accountWide || "games:stage" in it.agent.scopes }
}

/** Handing the message over, and waiting for the agent. */
@Immutable
data class LinkState(
    val agentType: AgentType? = null,
    val isWaiting: Boolean = false,
    /** The message is still here and can be copied again. After a restart of the app it is not. */
    val isInHand: Boolean = false,
    val until: Instant? = null,
    val hasExpired: Boolean = false,
    /** An app that got the address is expected. */
    val expectsApp: Boolean = false,
    val working: Way? = null,
    val problem: AgentProblem? = null,
    val isAskingToCancel: Boolean = false,
    val isCanceling: Boolean = false,
)

sealed interface AgentsIntent {
    /** The page can be seen and asks for news until [Hide]. */
    data object Show : AgentsIntent

    data object Hide : AgentsIntent

    data object Refresh : AgentsIntent

    data class Access(
        val intent: AccessIntent,
    ) : AgentsIntent

    data class Hand(
        val way: Way,
    ) : AgentsIntent

    data class ChooseAgent(
        val type: AgentType,
    ) : AgentsIntent

    data class AskToCancelLink(
        val isAsking: Boolean,
    ) : AgentsIntent

    data object CancelLink : AgentsIntent

    data class Connect(
        val isOpen: Boolean,
    ) : AgentsIntent

    data class ShowAddress(
        val isOpen: Boolean,
    ) : AgentsIntent

    data object CopyAddress : AgentsIntent

    data object OpenGuide : AgentsIntent

    /** Null closes the details. */
    data class Open(
        val id: String?,
    ) : AgentsIntent

    data class AskToEnd(
        val isAsking: Boolean,
    ) : AgentsIntent

    data object EndAccess : AgentsIntent

    data class OpenProject(
        val game: String,
        val version: Int?,
    ) : AgentsIntent

    data class CopyIdea(
        val text: String,
    ) : AgentsIntent
}

sealed interface AgentsEffect {
    /** The message is a secret until its link ends. */
    data class CopySecret(
        val message: AgentMessage,
        val isAgain: Boolean,
    ) : AgentsEffect

    data class Share(
        val message: AgentMessage,
    ) : AgentsEffect

    data class Copy(
        val text: String,
    ) : AgentsEffect

    data object Arrived : AgentsEffect

    data class Done(
        val textKey: String,
    ) : AgentsEffect

    data class OpenPage(
        val path: String,
    ) : AgentsEffect

    data class OpenProject(
        val game: String,
        val version: Int?,
    ) : AgentsEffect
}

class AgentsViewModel(
    private val board: AgentBoard,
    private val games: AgentGames,
    private val owner: OwnerCheck,
    private val repository: AgentsRepository,
    private val clock: Clock = Clock.System,
) : MviViewModel<AgentsState, AgentsIntent, AgentsEffect>(AgentsState(address = repository.mcpUrl)) {
    private val access = AccessModel(viewModelScope, board, games, AgentChoice.Kind.Full)
    private var watching: Job? = null
    private var openId: String? = null

    init {
        access.load()
        viewModelScope.launch { board.state.collect(::show) }
        viewModelScope.launch { games.state.collect { update { copy(games = it) } } }
        viewModelScope.launch {
            access.state.collect { next ->
                update {
                    // Another choice deserves another try.
                    copy(access = next, link = if (next.choice != access.choice) link.copy(problem = null) else link)
                }
            }
        }
        viewModelScope.launch {
            board.state.map { it.arrivals }.distinctUntilChanged().drop(1).collect {
                update { copy(link = link.copy(agentType = null), isConnecting = false, showsAddress = false, isAddressCopied = false) }
                send(AgentsEffect.Arrived)
            }
        }
    }

    private fun show(board: BoardState) {
        val catalog = board.catalog.value

        fun items(agents: List<AgentAccess>) = agents.map { AgentItem(it, AgentSummary.of(it, catalog, board.now)) }.toImmutableList()
        update {
            copy(
                connected = if (board.agents.value == null) null else items(board.connected),
                pending = items(board.pending),
                ended = items(board.ended),
                problem = board.error?.let { problem(it) },
                link =
                    link.copy(
                        isWaiting = board.hasLink,
                        isInHand = board.message != null,
                        until = board.linkUntil,
                        hasExpired = board.ending == Ending.Expired,
                        expectsApp = board.appUntil != null,
                        isAskingToCancel = link.isAskingToCancel && board.hasLink,
                    ),
                // A link that waits can turn into an agent while its details are open.
                details = details?.let { open -> details(openId, board, open) ?: open },
            )
        }
        val named =
            board.agents.value
                .orEmpty()
                .mapNotNull { it.gameId }
        if (named.isNotEmpty() &&
            games.state.value.projects
                .let { it.value != null || it.error != null }
        ) {
            viewModelScope.launch { games.name(named) }
        }
    }

    private fun details(
        id: String?,
        board: BoardState,
        old: DetailsState?,
    ): DetailsState? {
        val agent = board.agents.value?.firstOrNull { it.id == id } ?: return null
        val catalog = board.catalog.value
        val allowed = if (agent.accountWide) emptyList() else catalog?.permissions.orEmpty().filter { it.id in agent.scopes }
        val end =
            when {
                agent.isConnected(board.now) -> End.Disconnect
                agent.isPending(board.now) -> End.Cancel
                else -> End.Remove
            }
        return DetailsState(
            item = AgentItem(agent, AgentSummary.of(agent, catalog, board.now)),
            permissions = allowed.groupBy { it.category }.toList().toImmutableList(),
            end = end,
            // The question was about something else when the state changed under it.
            isAsking = old?.isAsking == true && old.end == end,
            isEnding = old?.isEnding == true,
            problem = old?.problem,
        )
    }

    override fun onIntent(intent: AgentsIntent) {
        when (intent) {
            AgentsIntent.Show -> if (watching?.isActive != true) watching = viewModelScope.launch { board.watch() }
            AgentsIntent.Hide -> watching?.cancel()
            AgentsIntent.Refresh -> refresh()
            is AgentsIntent.Access -> access.onIntent(intent.intent)
            is AgentsIntent.Hand -> hand(intent.way)
            is AgentsIntent.ChooseAgent ->
                update {
                    if (link.working == null && !link.isWaiting) copy(link = link.copy(agentType = intent.type)) else this
                }
            is AgentsIntent.AskToCancelLink -> update { copy(link = link.copy(isAskingToCancel = intent.isAsking)) }
            AgentsIntent.CancelLink -> cancelLink()
            is AgentsIntent.Connect -> update { copy(isConnecting = intent.isOpen) }
            is AgentsIntent.ShowAddress -> update { copy(showsAddress = intent.isOpen, isAddressCopied = false) }
            AgentsIntent.CopyAddress -> {
                board.expectApp()
                update { copy(isAddressCopied = true) }
                send(AgentsEffect.Copy(repository.mcpUrl))
            }
            AgentsIntent.OpenGuide -> send(AgentsEffect.OpenPage("docs/mcp"))
            is AgentsIntent.Open -> {
                openId = intent.id
                update { copy(details = details(intent.id, board.state.value, null)) }
            }
            is AgentsIntent.AskToEnd -> update { copy(details = details?.copy(isAsking = intent.isAsking)) }
            AgentsIntent.EndAccess -> endAccess()
            is AgentsIntent.OpenProject -> {
                update { copy(details = null) }
                send(AgentsEffect.OpenProject(intent.game, intent.version))
            }
            is AgentsIntent.CopyIdea -> send(AgentsEffect.Copy(AgentWords.start(intent.text)))
        }
    }

    private fun refresh() {
        if (state.value.isRefreshing) return
        update { copy(isRefreshing = true) }
        viewModelScope.launch {
            board.load()
            if (games.state.value.projects.error != null) games.load()
            board.loadCatalog()
            update { copy(isRefreshing = false) }
        }
    }

    private fun hand(way: Way) {
        if (state.value.link.working != null) return
        val now = clock.now()
        val message = board.state.value.message
        if (message != null && now >= message.until) {
            // The choice on this page can be a new one by now, so an old link is never renewed with it unasked.
            viewModelScope.launch { board.load() }
            return
        }
        // A waiting link keeps the access it was made with.
        val consent =
            board.state.value.pending
                .firstOrNull()
                ?.renewedConsent(now) ?: access.consent
        if (message == null && consent == null) return
        update { copy(link = link.copy(working = way, problem = null)) }
        viewModelScope.launch {
            val answer =
                when {
                    message != null -> Handed.Ready(message, isAgain = true)
                    consent is AgentConsent.Full && !owner.confirm() -> Handed.Busy
                    consent != null -> board.makeMessage(consent, state.value.link.agentType)
                    else -> Handed.Busy
                }
            update { copy(link = link.copy(working = null)) }
            when (answer) {
                is Handed.Ready ->
                    send(
                        when (way) {
                            Way.Copy -> AgentsEffect.CopySecret(answer.message, answer.isAgain)
                            Way.Share -> AgentsEffect.Share(answer.message)
                        },
                    )
                is Handed.Refused -> update { copy(link = link.copy(problem = problem(answer.error, answer.wasReplacement))) }
                Handed.Busy -> Unit
            }
        }
    }

    private fun cancelLink() {
        val id = board.state.value.linkId ?: return
        if (state.value.link.isCanceling) return
        update { copy(link = link.copy(isCanceling = true, isAskingToCancel = false, problem = null)) }
        viewModelScope.launch {
            val answer = board.cancelLink(id)
            update {
                copy(
                    link =
                        link.copy(
                            isCanceling = false,
                            problem = (answer as? AppResult.Failure)?.let { problem(it.error, replacing = true) },
                        ),
                )
            }
            if (answer is AppResult.Success) send(AgentsEffect.Done("agents.end.canceled"))
        }
    }

    private fun endAccess() {
        val open = state.value.details ?: return
        if (open.isEnding) return
        val id = open.item.agent.id
        update { copy(details = details?.copy(isAsking = false, isEnding = true, problem = null)) }
        viewModelScope.launch {
            val answer = if (open.end == End.Cancel) board.cancelLink(id) else board.disconnect(id)
            when (answer) {
                is AppResult.Success -> {
                    if (openId == id) update { copy(details = null) }
                    send(
                        AgentsEffect.Done(
                            when (open.end) {
                                End.Disconnect -> "agents.end.disconnected"
                                End.Cancel -> "agents.end.canceled"
                                End.Remove -> "agents.end.removed"
                            },
                        ),
                    )
                }
                is AppResult.Failure ->
                    update {
                        copy(details = details?.copy(isEnding = false, problem = problem(answer.error, replacing = true)))
                    }
            }
        }
    }
}
