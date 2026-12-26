package me.onvo.feature.questions.question

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import me.onvo.core.result.AppResult
import me.onvo.core.result.getOrNull
import me.onvo.domain.questions.Question
import me.onvo.domain.questions.QuestionsRepository
import me.onvo.domain.questions.SenderHint
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member
import me.onvo.feature.questions.question.QuestionState.Phase
import me.onvo.mvi.MviViewModel

/**
 * From a list the question is there at once, from a push or a link it loads first. The page keeps
 * what it found for as long as it is open: archiving or answering takes the question out of the
 * lists behind it.
 */
class QuestionViewModel(
    private val id: String,
    private val questions: QuestionsRepository,
    session: SessionStore,
) : MviViewModel<QuestionState, QuestionIntent, Nothing>(
        QuestionState(phase = questions.peek(id)?.let(Phase::Shown) ?: Phase.Loading),
    ) {
    private var loading: Job? = null

    init {
        questions
            .observe(id)
            .filterNotNull()
            .onEach { update { copy(phase = Phase.Shown(it)) } }
            .launchIn(viewModelScope)
        session.state
            .onEach { now ->
                update { copy(me = now.member?.author, hasPlus = now.member?.permissions?.isPlus == true) }
            }.launchIn(viewModelScope)
        // The hints and the receipts come with the question, so a new plan needs a new answer.
        session.state
            .map { it.member?.permissions?.isPlus == true }
            .distinctUntilChanged()
            .drop(1)
            .onEach { load() }
            .launchIn(viewModelScope)
        if (state.value.question == null) load()
    }

    override fun onIntent(intent: QuestionIntent) {
        when (intent) {
            QuestionIntent.Retry -> load()
            QuestionIntent.Looked -> look()
            is QuestionIntent.Reveal -> update { copy(isRevealed = intent.shown) }
            QuestionIntent.OpenHints -> locate()
        }
    }

    private fun load() {
        if (loading?.isActive == true) return
        if (state.value.question == null) update { copy(phase = Phase.Loading) }
        loading =
            viewModelScope.launch {
                val next =
                    when (val answer = questions.load(id)) {
                        is AppResult.Failure -> Phase.Failed(answer.error)
                        is AppResult.Success -> (answer.value ?: findSent())?.let(Phase::Shown) ?: Phase.Gone
                    }
                // A failed or late answer never takes away what somebody is reading.
                if (next is Phase.Shown || state.value.question == null) update { copy(phase = next) }
            }
    }

    /** The server only finds received questions by their ID. A sent one is in the list of sent ones. */
    private suspend fun findSent(): Question? {
        questions.sent.load().join()
        return questions.peek(id)
    }

    private fun look() {
        val question = state.value.question ?: return
        if (question.wasSent || question.isSeen) return
        viewModelScope.launch { questions.markSeen(id) }
    }

    private fun locate() {
        val now = state.value
        // The map is a bonus: without an answer, the words say it all.
        if (now.place != null || now.question?.hint !is SenderHint.Revealed) return
        viewModelScope.launch {
            questions.senderLocation(id).getOrNull()?.let { update { copy(place = it) } }
        }
    }
}
