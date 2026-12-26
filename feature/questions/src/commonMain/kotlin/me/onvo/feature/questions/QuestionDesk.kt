package me.onvo.feature.questions

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.error.isOffline
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.questions.QuestionsRepository

/** What came of a change, for the one message that people see. */
sealed interface QuestionOutcome {
    /** Archived. The message offers to take it back. */
    data class Archived(
        val id: String,
    ) : QuestionOutcome

    data object SenderBlocked : QuestionOutcome

    data object SenderUnblocked : QuestionOutcome

    data object Unsent : QuestionOutcome

    data class Refused(
        val error: AppError,
    ) : QuestionOutcome {
        /** Without a connection that is what to say. Everything else would only puzzle. */
        val isOffline: Boolean get() = error.isOffline

        /** Taking it back came too late. */
        val isAnswered: Boolean get() = error.status == 409
    }
}

/**
 * Changes of a question that go on when its page is closed: archiving and deleting close the page
 * with the tap, long before the server has answered.
 */
class QuestionDesk(
    private val questions: QuestionsRepository,
    private val scope: CoroutineScope,
) {
    fun setArchived(
        id: String,
        archived: Boolean,
        tell: (QuestionOutcome) -> Unit,
    ) = change(tell, { QuestionOutcome.Archived(id).takeIf { archived } }) { questions.setArchived(id, archived) }

    fun delete(
        id: String,
        tell: (QuestionOutcome) -> Unit,
    ) = change(tell, { null }) { questions.delete(id) }

    fun unsend(
        id: String,
        tell: (QuestionOutcome) -> Unit,
    ) = change(tell, { QuestionOutcome.Unsent }) { questions.unsend(id) }

    fun setSenderBlocked(
        id: String,
        blocked: Boolean,
        tell: (QuestionOutcome) -> Unit,
    ) = change(tell, { if (blocked) QuestionOutcome.SenderBlocked else QuestionOutcome.SenderUnblocked }) {
        questions.setSenderBlocked(id, blocked)
    }

    private fun change(
        tell: (QuestionOutcome) -> Unit,
        done: () -> QuestionOutcome?,
        send: suspend () -> EmptyResult<AppError>,
    ) {
        scope.launch {
            when (val answer = send()) {
                is AppResult.Success -> done()?.let(tell)
                is AppResult.Failure -> tell(QuestionOutcome.Refused(answer.error))
            }
        }
    }
}
