package me.onvo.feature.questions.question

import androidx.compose.runtime.Immutable
import me.onvo.core.error.AppError
import me.onvo.domain.people.Author
import me.onvo.domain.questions.Question
import me.onvo.domain.questions.SenderLocation

/** One question, received or sent. */
@Immutable
data class QuestionState(
    val phase: Phase = Phase.Loading,
    /** A covered question was opened. Only for this visit: the next one starts covered again. */
    val isRevealed: Boolean = false,
    /** Plus shows hints about a sender, whether a question was read, and takes questions back. */
    val hasPlus: Boolean = false,
    val me: Author? = null,
    /** Roughly where the question came from. A bonus for the sheet with the hints. */
    val place: SenderLocation? = null,
) {
    val question: Question? get() = (phase as? Phase.Shown)?.question

    /** The question may be harmful, so nothing of it is drawn or read aloud. */
    val isCovered: Boolean get() = question?.isFlagged == true && !isRevealed

    sealed interface Phase {
        data object Loading : Phase

        data class Failed(
            val error: AppError,
        ) : Phase

        /** Deleted, taken back, answered, or never for this account. */
        data object Gone : Phase

        data class Shown(
            val question: Question,
        ) : Phase
    }
}

val Question.wasSent: Boolean get() = sent != null

sealed interface QuestionIntent {
    data object Retry : QuestionIntent

    /** The question was on screen long enough to be read. */
    data object Looked : QuestionIntent

    data class Reveal(
        val shown: Boolean,
    ) : QuestionIntent

    /** The sheet with the hints about the sender opened. */
    data object OpenHints : QuestionIntent
}
