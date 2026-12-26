package me.onvo.feature.questions.answer

import androidx.compose.runtime.Immutable
import me.onvo.core.error.AppError
import me.onvo.domain.people.Author
import me.onvo.domain.questions.Question
import me.onvo.shared.tools.compose.ComposerAttachment
import me.onvo.shared.tools.compose.TextSpace

/** A public answer while it is written, and its way to the server. */
@Immutable
data class AnswerState(
    val question: Question? = null,
    val me: Author? = null,
    val text: String = "",
    val attachment: ComposerAttachment? = null,
    val phase: Phase = Phase.Editing,
) {
    val isBusy: Boolean get() = phase !is Phase.Editing
    val progress: Float? get() = (phase as? Phase.Uploading)?.share
    val space: TextSpace get() = TextSpace.of(text, Question.ANSWER_LENGTH)

    /** A picture or a game alone is no answer. */
    val canPublish: Boolean get() = !isBusy && question != null && text.isNotBlank() && space !is TextSpace.Over

    sealed interface Phase {
        data object Editing : Phase

        data class Uploading(
            val share: Float,
        ) : Phase

        data object Posting : Phase
    }
}

sealed interface AnswerIntent {
    data class Edit(
        val text: String,
    ) : AnswerIntent

    data class Attach(
        val attachment: ComposerAttachment,
    ) : AnswerIntent

    data object RemoveAttachment : AnswerIntent

    data object Publish : AnswerIntent

    /** The sheet closes or the app goes to the background. */
    data object Save : AnswerIntent
}

sealed interface AnswerEffect {
    data class Published(
        val postId: String,
    ) : AnswerEffect

    /** The question was deleted, taken back or answered somewhere else. */
    data object Gone : AnswerEffect

    /** The game, the film or the song is no longer there. It was taken off. */
    data object AttachmentGone : AnswerEffect

    /** No room for another picture. The plans change that. */
    data class Full(
        val error: AppError,
    ) : AnswerEffect

    data class Failed(
        val error: AppError,
    ) : AnswerEffect
}
