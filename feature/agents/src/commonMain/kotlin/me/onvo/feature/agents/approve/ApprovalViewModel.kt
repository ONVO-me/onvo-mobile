package me.onvo.feature.agents.approve

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.domain.agents.AgentConsent
import me.onvo.domain.agents.AgentProblem
import me.onvo.domain.agents.AgentRequest
import me.onvo.domain.agents.AgentReturn
import me.onvo.domain.agents.AgentsRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.me
import me.onvo.feature.agents.access.AccessIntent
import me.onvo.feature.agents.access.AccessModel
import me.onvo.feature.agents.access.AccessState
import me.onvo.feature.agents.state.AgentBoard
import me.onvo.feature.agents.state.AgentGames
import me.onvo.feature.agents.state.OwnerCheck
import me.onvo.feature.agents.state.problem
import me.onvo.mvi.MviViewModel

@Immutable
data class ApprovalState(
    val step: Step = Step.Loading,
    val username: String? = null,
    val access: AccessState = AccessState(),
    val answering: Answer? = null,
    /** Why the answer did not arrive. */
    val problem: AgentProblem? = null,
) {
    enum class Answer { Allow, Refuse }

    sealed interface Step {
        data object Loading : Step

        data class Question(
            val request: AgentRequest,
        ) : Step

        /** It started on a computer, whose browser has to get the answer. */
        data object OnComputer : Step

        /** The answer would go to an address this app does not know. */
        data object Elsewhere : Step

        data object Expired : Step

        data class Failed(
            val problem: AgentProblem,
        ) : Step
    }

    val canAllow: Boolean get() = answering == null && access.consent != null
}

sealed interface ApprovalIntent {
    data object Retry : ApprovalIntent

    data class Access(
        val intent: AccessIntent,
    ) : ApprovalIntent

    data object Allow : ApprovalIntent

    data object Refuse : ApprovalIntent
}

sealed interface ApprovalEffect {
    /** [url] leads back to the app that asked. Null when it must not be opened. */
    data class Answered(
        val url: String?,
        val isAllowed: Boolean,
    ) : ApprovalEffect
}

/**
 * An app asks for access. The question comes from a link, so nothing in it is taken for granted:
 * the name is only what the app calls itself, the answer goes back to known addresses alone, and
 * no access is chosen beforehand.
 */
class ApprovalViewModel(
    private val id: String,
    private val repository: AgentsRepository,
    private val board: AgentBoard,
    games: AgentGames,
    session: SessionStore,
    private val owner: OwnerCheck,
) : MviViewModel<ApprovalState, ApprovalIntent, ApprovalEffect>(ApprovalState(username = session.me?.username)) {
    private val access = AccessModel(viewModelScope, board, games, start = null)

    init {
        viewModelScope.launch { access.state.collect { update { copy(access = it) } } }
        load()
    }

    override fun onIntent(intent: ApprovalIntent) {
        when (intent) {
            ApprovalIntent.Retry -> load()
            is ApprovalIntent.Access ->
                if (state.value.answering == null) {
                    update { copy(problem = null) }
                    access.onIntent(intent.intent)
                }
            ApprovalIntent.Allow -> access.consent?.let(::answer)
            ApprovalIntent.Refuse -> answer(null)
        }
    }

    private fun load() {
        update { copy(step = ApprovalState.Step.Loading) }
        viewModelScope.launch {
            val step =
                when (val answer = repository.request(id)) {
                    is AppResult.Failure -> failed(answer.error)
                    is AppResult.Success ->
                        when {
                            answer.value.isLocal -> ApprovalState.Step.OnComputer
                            !AgentReturn.isKnown(answer.value.destination) -> ApprovalState.Step.Elsewhere
                            else -> ApprovalState.Step.Question(answer.value).also { access.load() }
                        }
                }
            update { copy(step = step) }
        }
    }

    private fun failed(error: AppError) = if (error.status == 404) ApprovalState.Step.Expired else ApprovalState.Step.Failed(problem(error))

    private fun answer(consent: AgentConsent?) {
        if (state.value.answering != null || state.value.step !is ApprovalState.Step.Question) return
        val isAllowed = consent != null
        update { copy(answering = if (isAllowed) ApprovalState.Answer.Allow else ApprovalState.Answer.Refuse, problem = null) }
        viewModelScope.launch {
            if (consent is AgentConsent.Full && !owner.confirm()) return@launch update { copy(answering = null) }
            when (val answer = repository.answer(id, consent)) {
                is AppResult.Success -> {
                    if (isAllowed) board.expectApp()
                    update { copy(answering = null) }
                    send(ApprovalEffect.Answered(answer.value.takeIf(AgentReturn::canOpen), isAllowed))
                }
                // Too late: the question goes away as well.
                is AppResult.Failure ->
                    if (answer.error.status == 404) {
                        update { copy(answering = null, step = ApprovalState.Step.Expired) }
                    } else {
                        update { copy(answering = null, problem = problem(answer.error)) }
                    }
            }
        }
    }
}
