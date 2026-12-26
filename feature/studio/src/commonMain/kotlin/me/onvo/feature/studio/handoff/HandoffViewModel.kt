package me.onvo.feature.studio.handoff

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.core.result.getOrNull
import me.onvo.core.text.Strings
import me.onvo.domain.agents.AgentAccess
import me.onvo.domain.agents.AgentConsent
import me.onvo.domain.agents.AgentLink
import me.onvo.domain.agents.AgentProblem
import me.onvo.domain.agents.AgentType
import me.onvo.domain.agents.AgentsRepository
import me.onvo.domain.build.AgentBriefing
import me.onvo.domain.build.BuildRepository
import me.onvo.domain.games.GameAddress
import me.onvo.feature.studio.plan.PlanPicture
import me.onvo.mvi.MviViewModel

enum class HandoffStage { Loading, Failed, Start, Waiting, Expired, Connected }

/** Nothing in here is a secret: the link with its key never enters the state. */
@Immutable
data class HandoffState(
    val stage: HandoffStage = HandoffStage.Loading,
    val error: AppError? = null,
    /** When the link ends. */
    val until: Instant? = null,
    val isWorking: Boolean = false,
    /** The key of a text. */
    val problem: String? = null,
    /** An agent is connected, but not for this game. */
    val hasOtherAgent: Boolean = false,
    /** The agent got the brief together with its link, so there is nothing left to send. */
    val hasBrief: Boolean = false,
    val hasCopied: Boolean = false,
    /** The version that an agent sent while the sheet was open. */
    val arrived: Int? = null,
    /** What a connected agent gets. There is no key in it. */
    val instructions: String = "",
    val agentType: AgentType? = null,
) {
    val showsAgentPicker: Boolean get() = stage == HandoffStage.Start || stage == HandoffStage.Expired
}

sealed interface HandoffIntent {
    data object Retry : HandoffIntent

    /** The sheet is in front. Copying leads to another app, and coming back asks right away. */
    data class Watch(
        val isInFront: Boolean,
    ) : HandoffIntent

    data object Copy : HandoffIntent

    data object Share : HandoffIntent

    data class ChooseAgent(
        val type: AgentType,
    ) : HandoffIntent

    data object CancelLink : HandoffIntent
}

sealed interface HandoffEffect {
    /** @property until set for a text with a key, which leaves the clipboard then. */
    class Copy(
        val text: String,
        val until: Instant?,
    ) : HandoffEffect

    class Share(
        val text: String,
    ) : HandoffEffect

    data object Connected : HandoffEffect

    data object Arrived : HandoffEffect
}

/** What the sheet is opened with. */
@Immutable
class Handoff(
    val briefing: AgentBriefing,
    val picture: PlanPicture? = null,
)

/**
 * Gives a brief to an AI agent: one that is connected already, or a new one through a link that
 * works once. The link only lives here in memory. It is never stored or logged.
 */
class HandoffViewModel(
    private val handoff: Handoff,
    private val agents: AgentsRepository,
    private val builds: BuildRepository,
    private val clock: Clock = Clock.System,
    private val site: String = GameAddress.SITE,
) : MviViewModel<HandoffState, HandoffIntent, HandoffEffect>(HandoffState()) {
    private val briefing = handoff.briefing
    private var scopes = briefing.scopes(emptyList())
    private var link: AgentLink? = null
    private var access: AgentAccess? = null
    private var watching: Job? = null
    private var copied: Job? = null

    init {
        viewModelScope.launch { load() }
    }

    override fun onIntent(intent: HandoffIntent) {
        when (intent) {
            HandoffIntent.Retry -> viewModelScope.launch { load() }
            is HandoffIntent.Watch -> {
                watching?.cancel()
                if (intent.isInFront) watching = viewModelScope.launch { watch() }
            }
            HandoffIntent.Copy -> viewModelScope.launch { copy() }
            is HandoffIntent.ChooseAgent -> update { if (showsAgentPicker && !isWorking) copy(agentType = intent.type) else this }
            HandoffIntent.Share ->
                viewModelScope.launch {
                    val text = if (access != null) state.value.instructions else message()?.first
                    if (text != null) send(HandoffEffect.Share(text))
                }
            HandoffIntent.CancelLink -> viewModelScope.launch { cancelLink() }
        }
    }

    // Who can build

    private suspend fun load() {
        if (state.value.stage == HandoffStage.Failed) update { copy(stage = HandoffStage.Loading, error = null) }
        val permissions = viewModelScope.async { agents.permissions() }
        when (val connections = agents.load()) {
            is AppResult.Success -> {
                // Without the list of the server the known one is used.
                scopes =
                    briefing.scopes(
                        permissions
                            .await()
                            .getOrNull()
                            ?.templates
                            ?.get("build")
                            .orEmpty(),
                    )
                take(connections.value)
                update { if (stage == HandoffStage.Loading) copy(stage = HandoffStage.Start) else this }
                showInstructions()
            }
            is AppResult.Failure ->
                update {
                    if (stage ==
                        HandoffStage.Loading
                    ) {
                        copy(stage = HandoffStage.Failed, error = connections.error)
                    } else {
                        this
                    }
                }
        }
    }

    /** First for the agent, then for what it makes. */
    private suspend fun watch() {
        val versions =
            viewModelScope.launch {
                builds.newVersions(briefing.game).collect {
                    update { copy(arrived = it) }
                    send(HandoffEffect.Arrived)
                }
            }
        try {
            // Coming back asks right away.
            while (true) {
                if (state.value.stage == HandoffStage.Waiting) {
                    agents.load().getOrNull()?.let(::take)
                    val until = state.value.until
                    if (state.value.stage == HandoffStage.Waiting && until != null && until <= clock.now()) {
                        update { copy(stage = HandoffStage.Expired, hasCopied = false) }
                    }
                }
                delay(3500.milliseconds)
            }
        } finally {
            versions.cancel()
        }
    }

    private fun take(connections: List<AgentAccess>) {
        val now = clock.now()
        update { copy(hasOtherAgent = connections.any { it.isConnected(now) }) }
        val mine = connections.firstOrNull { it.id == link?.id && it.isConnected(now) }
        val found = mine ?: connections.firstOrNull { briefing.canBuild(it, now) } ?: return
        val wasWaiting = state.value.stage == HandoffStage.Waiting
        access = found
        link = null
        update {
            copy(
                stage = HandoffStage.Connected,
                until = null,
                problem = null,
                hasCopied = hasCopied && !wasWaiting,
                hasBrief =
                    hasBrief || wasWaiting,
            )
        }
        showInstructions()
        if (wasWaiting) send(HandoffEffect.Connected)
    }

    // Text

    private fun showInstructions() {
        val lines =
            access?.let { briefing.lines(it.scopes.toSet(), it.accountWide, site) }
                ?: briefing.lines(scopes.toSet(), isAccountWide = false, web = site)
        val text =
            lines.joinToString("\n\n") { line ->
                if (line.key.isEmpty()) line.values["text"].orEmpty() else Strings.text(line.key, Strings.language.value, line.values)
            }
        update { copy(instructions = text) }
    }

    private suspend fun copy() {
        if (access != null) {
            send(HandoffEffect.Copy(state.value.instructions, until = null))
            showCopied(forGood = false)
        } else {
            val (text, until) = message() ?: return
            send(HandoffEffect.Copy(text, until))
            showCopied(forGood = true)
        }
    }

    private fun showCopied(forGood: Boolean) {
        copied?.cancel()
        update { copy(hasCopied = true) }
        if (forGood) return
        copied =
            viewModelScope.launch {
                delay(4.seconds)
                if (isActive) update { copy(hasCopied = false) }
            }
    }

    /**
     * The message with the link, which is used up by the first agent that opens it. A link that
     * still works is used again.
     */
    private suspend fun message(): Pair<String, Instant>? {
        if (state.value.isWorking) return null
        val now = clock.now()
        val old = link
        val end = old?.pendingUntil
        if (old != null && end != null && end - now > 20.seconds) return text(old) to end
        update { copy(isWorking = true, problem = null) }
        // The server clears expired links away by itself and only replaces working ones.
        val replaced = old?.takeIf { end == null || end > now }?.id
        val answer = agents.createLink(AgentConsent.Custom(scopes, briefing.game), replaced, state.value.agentType)
        update { copy(isWorking = false) }
        return when (answer) {
            is AppResult.Success -> {
                val until = answer.value.pendingUntil ?: (clock.now() + 10.minutes)
                link = answer.value
                update { copy(stage = HandoffStage.Waiting, until = until) }
                text(answer.value) to until
            }
            is AppResult.Failure -> {
                val wasReplaced = answer.error.status == 409 && answer.error.refusal?.says("Pending") == true
                if (wasReplaced) changed() else update { copy(problem = AgentProblem.of(answer.error).textKey) }
                null
            }
        }
    }

    private fun text(link: AgentLink): String =
        listOf(Strings.text("agents.message.intro"), link.url, state.value.instructions).joinToString("\n\n")

    /** The link was used or removed in the meantime. */
    private suspend fun changed() {
        link = null
        update { copy(problem = "agents.connect.changed", stage = HandoffStage.Start, until = null, hasCopied = false) }
        load()
    }

    private suspend fun cancelLink() {
        val old = link ?: return
        if (state.value.isWorking) return
        update { copy(isWorking = true, problem = null) }
        val answer = agents.revoke(old.id, onlyPending = true)
        update { copy(isWorking = false) }
        when (answer) {
            is AppResult.Success -> {
                link = null
                update { copy(stage = HandoffStage.Start, until = null, hasCopied = false) }
            }
            is AppResult.Failure ->
                // An agent was faster, or the link is over.
                if (answer.error.status == 404 || answer.error.status == 409) {
                    changed()
                } else {
                    update { copy(problem = AgentProblem.of(answer.error).textKey) }
                }
        }
    }
}
