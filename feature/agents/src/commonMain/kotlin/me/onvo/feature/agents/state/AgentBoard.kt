package me.onvo.feature.agents.state

import androidx.compose.runtime.Immutable
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.state.LoadState
import me.onvo.core.state.begin
import me.onvo.core.state.finish
import me.onvo.core.state.isLoading
import me.onvo.core.state.value
import me.onvo.domain.agents.AgentAccess
import me.onvo.domain.agents.AgentConsent
import me.onvo.domain.agents.AgentMessage
import me.onvo.domain.agents.AgentPermissions
import me.onvo.domain.agents.AgentType
import me.onvo.domain.agents.AgentsRepository

/** How the last wait for an agent ended. */
sealed interface Ending {
    data class Connected(
        val id: String,
    ) : Ending

    data object Expired : Ending
}

@Immutable
data class BoardState(
    val agents: LoadState<List<AgentAccess>> = LoadState.Idle,
    /** Why the last refresh of [agents] failed. The list from before stays. */
    val error: AppError? = null,
    val catalog: LoadState<AgentPermissions> = LoadState.Idle,
    /** The text for the agent that is awaited. */
    val message: AgentMessage? = null,
    /** Until when an app that got the MCP address is expected. */
    val appUntil: Instant? = null,
    val ending: Ending? = null,
    /** Counts agents that arrived while somebody waited for one. */
    val arrivals: Int = 0,
    /** When the lists below were sorted. */
    val now: Instant = Instant.DISTANT_PAST,
) {
    private val all: List<AgentAccess> get() = agents.value.orEmpty()
    val connected: List<AgentAccess> get() = all.filter { it.isConnected(now) }
    val pending: List<AgentAccess> get() = all.filter { it.isPending(now) }
    val ended: List<AgentAccess> get() = all.filter { !it.isConnected(now) && !it.isPending(now) }

    /** There is a link that an agent can still use. */
    val hasLink: Boolean get() = message != null || pending.isNotEmpty()

    /** Somebody is about to paste something. The list has to be watched closely. */
    val isWaiting: Boolean get() = hasLink || appUntil != null

    val linkId: String? get() = message?.linkId ?: pending.firstOrNull()?.id
    val linkUntil: Instant? get() = message?.until ?: pending.firstOrNull()?.pendingUntil
}

/** What came out of asking for a message. */
sealed interface Handed {
    data class Ready(
        val message: AgentMessage,
        val isAgain: Boolean,
    ) : Handed

    data class Refused(
        val error: AppError,
        val wasReplacement: Boolean,
    ) : Handed

    /** Another tap is making one. */
    data object Busy : Handed
}

/**
 * The agents of this login, and the link that waits for one. It outlives the screens, so a
 * message that was copied is still the same after a look around the app.
 *
 * Use it on the main thread.
 */
class AgentBoard(
    private val repository: AgentsRepository,
    /** Who is signed in. The ticket of a waiting link belongs to that login. */
    owner: Flow<String?>,
    private val scope: CoroutineScope,
    private val clock: Clock = Clock.System,
) {
    private val current = MutableStateFlow(BoardState())
    val state: StateFlow<BoardState> = current.asStateFlow()

    /** The agents from before the wait. Null until the first list, whose agents are no news. */
    private var known: Set<String>? = null
    private var hasSeenLink = false

    /**
     * Links that waited the last time. After a restart of the app the message is gone, but an
     * agent that uses one of them still arrived.
     */
    private var waiting = emptySet<String>()
    private var isMaking = false

    init {
        scope.launch { repository.connections.collect(::settle) }
        scope.launch { owner.distinctUntilChanged().drop(1).collect { end() } }
    }

    suspend fun load() {
        val answer = repository.load()
        current.update { it.copy(error = (answer as? AppResult.Failure)?.error) }
        settle(repository.connections.value)
    }

    suspend fun loadCatalog() {
        if (state.value.catalog.let { it.value != null || it.isLoading }) return
        current.update { it.copy(catalog = it.catalog.begin()) }
        val answer = repository.permissions()
        current.update { it.copy(catalog = it.catalog.finish(answer)) }
    }

    /** Loads now, and then again and again while a screen is looking. */
    suspend fun watch() {
        load()
        state.map { it.isWaiting }.distinctUntilChanged().collectLatest { isWaiting ->
            while (true) {
                delay(if (isWaiting) CLOSE else RELAXED)
                load()
            }
        }
    }

    private fun settle(agents: LoadState<List<AgentAccess>>) {
        val now = clock.now()
        val old = current.value
        val next = old.copy(agents = agents, now = now)
        if (agents.value == null) {
            current.value = next
            return
        }
        val message = old.message
        val isExpecting = message != null || old.appUntil != null
        val arrived =
            next.connected.firstOrNull { it.id == message?.linkId }
                ?: next.connected.firstOrNull { it.id in waiting || (isExpecting && known?.contains(it.id) == false) }
        val link = message?.let { agents.value?.firstOrNull { agent -> agent.id == it.linkId } }
        current.value =
            when {
                arrived != null ->
                    next.copy(
                        message = null,
                        appUntil = null,
                        ending = Ending.Connected(arrived.id),
                        arrivals = old.arrivals + 1,
                    )
                message != null && (now >= message.until || link?.sessionEnded == true || (hasSeenLink && link == null)) ->
                    next.copy(message = null, ending = Ending.Expired)
                else -> next
            }.let { if (it.appUntil != null && now >= it.appUntil) it.copy(appUntil = null) else it }
        if (link != null) hasSeenLink = true
        known = known.orEmpty() + current.value.connected.map { it.id }
        waiting = current.value.pending.mapTo(HashSet()) { it.id }
    }

    /**
     * The message for one agent. While one waits it is the same message. After a restart, when the
     * ticket is gone, a new link takes the place of the old one with the same access.
     */
    suspend fun makeMessage(
        consent: AgentConsent,
        agentType: AgentType? = null,
    ): Handed {
        val now = clock.now()
        current.value.message
            ?.takeIf { now < it.until }
            ?.let { return Handed.Ready(it, isAgain = true) }
        // A second tap while the first is on its way must not make a second link.
        if (isMaking) return Handed.Busy
        isMaking = true
        try {
            val old = current.value.pending.firstOrNull()
            val answer = repository.createLink(old?.renewedConsent(now) ?: consent, old?.id, old?.agentType ?: agentType)
            return when (answer) {
                is AppResult.Failure -> {
                    if (answer.error.status == 409) load()
                    Handed.Refused(answer.error, wasReplacement = old != null)
                }
                is AppResult.Success -> {
                    val message = AgentMessage.of(answer.value, clock.now())
                    known = connectedIds()
                    hasSeenLink = false
                    current.update { it.copy(message = message, ending = null) }
                    scope.launch { load() }
                    Handed.Ready(message, isAgain = false)
                }
            }
        } finally {
            isMaking = false
        }
    }

    /** The MCP address was copied, or an app was approved: it may connect within the next two minutes. */
    fun expectApp() {
        known = connectedIds()
        current.update { it.copy(appUntil = clock.now() + 2.minutes, ending = null) }
    }

    /** Nothing is lost when the agent was faster: its access stays, and the list shows it. */
    suspend fun cancelLink(id: String): EmptyResult<AppError> {
        val answer = repository.revoke(id, onlyPending = true)
        if (answer is AppResult.Failure) {
            if (answer.error.status != 404) return answer
            load()
            if (current.value.connected.any { it.id == id }) return AppResult.Failure(AppError.Network.Conflict())
        }
        forget(id)
        return AppResult.Success(Unit)
    }

    suspend fun disconnect(id: String): EmptyResult<AppError> {
        val answer = repository.revoke(id)
        if (answer is AppResult.Success) forget(id)
        return answer
    }

    private fun connectedIds(): Set<String>? = current.value
        .takeIf { it.agents.value != null }
        ?.connected
        ?.mapTo(HashSet()) { it.id }

    private fun forget(id: String) {
        waiting = waiting - id
        if (current.value.message?.linkId == id) current.update { it.copy(message = null) }
    }

    /** The login is over. */
    private fun end() {
        known = null
        waiting = emptySet()
        hasSeenLink = false
        current.update { BoardState(agents = repository.connections.value, arrivals = it.arrivals, now = clock.now()) }
    }

    companion object {
        val CLOSE = 3.5.seconds
        val RELAXED = 1.minutes
    }
}
