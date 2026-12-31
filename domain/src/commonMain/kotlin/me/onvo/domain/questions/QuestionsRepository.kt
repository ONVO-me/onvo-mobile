package me.onvo.domain.questions

import kotlinx.coroutines.flow.Flow
import me.onvo.core.error.AppError
import me.onvo.core.error.isOffline
import me.onvo.core.error.status
import me.onvo.core.paging.PagedList
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.posts.PostAttachment

/** The lists of questions. */
enum class QuestionShelf {
    /** Questions that wait for an answer. */
    Received,
    Archive,

    /** Questions the viewer answered, while the answer post is still up. */
    Answered,

    /** Questions the viewer asked. */
    Sent,
}

/**
 * Questions between two people: anonymous or signed, private until they are answered.
 *
 * Changes show at once in every list and are taken back when the server refuses them. To report
 * a question use the reports of posts with its ID. To block a sender with a name use the people.
 *
 * The lists belong to one login. Ask for them again after another account signed in. Everything is
 * meant for the main thread.
 */
interface QuestionsRepository {
    val received: PagedList<Question>
    val archived: PagedList<Question>
    val answered: PagedList<Question> get() = archived
    val sent: PagedList<Question>

    /** Answers that are not published yet. */
    val drafts: AnswerDrafts

    fun list(shelf: QuestionShelf): PagedList<Question> = when (shelf) {
        QuestionShelf.Received -> received
        QuestionShelf.Archive -> archived
        QuestionShelf.Answered -> answered
        QuestionShelf.Sent -> sent
    }

    /** The question as any list has it. */
    fun peek(id: String): Question?

    fun observe(id: String): Flow<Question?>

    /** The value is null when the question was deleted, answered, taken back or never sent to the viewer. */
    suspend fun load(id: String): AppResult<Question?, AppError>

    /** The person who asked sees this with ONVO Plus. Call it only for a question on screen. */
    suspend fun markSeen(id: String): EmptyResult<AppError>

    suspend fun setArchived(
        id: String,
        archived: Boolean,
    ): EmptyResult<AppError>

    suspend fun delete(id: String): EmptyResult<AppError>

    /** Takes a question back before it is answered, with ONVO Plus. A conflict means that it has just been answered. */
    suspend fun unsend(id: String): EmptyResult<AppError>

    /** Takes an answer back with ONVO Plus (`POST /v3/messages/{id}/restore`), returning the question to the inbox. */
    suspend fun restore(id: String): EmptyResult<AppError> = AppResult.Success(Unit)

    /** Blocks the sender of an anonymous question, who stays unknown. Only when [Question.canBlockSender]. */
    suspend fun setSenderBlocked(
        id: String,
        blocked: Boolean,
    ): EmptyResult<AppError>

    /** With ONVO Plus. */
    suspend fun senderLocation(id: String): AppResult<SenderLocation, AppError>

    /**
     * Asks somebody. Works for guests too, who can not attach a picture.
     *
     * Success also when the other side blocked the sender: never say so. Do not repeat a refused
     * question by itself, because refusals add up to a ban. [AskProblem] reads the failure.
     */
    suspend fun ask(draft: QuestionDraft): EmptyResult<AppError>

    /**
     * Publishes the question with its answer. The text is required. The question leaves the lists
     * and its draft is deleted. When the answer of the server gets lost, this looks for the post
     * instead of sending it again.
     */
    suspend fun answer(
        id: String,
        text: String,
        attachment: PostAttachment? = null,
    ): AnswerOutcome
}

data class QuestionDraft(
    /** A username or an account ID. */
    val recipient: String,
    val body: String?,
    val isAnonymous: Boolean = true,
    val attachment: PostAttachment? = null,
    /** The message of the post it asks about. */
    val aboutMessageId: String? = null,
)

sealed interface AnswerOutcome {
    data class Published(
        val postId: String,
    ) : AnswerOutcome

    /** The question was deleted, taken back or answered somewhere else. */
    data object Gone : AnswerOutcome

    /** The game, the film, the song or the upload is no longer there. */
    data object AttachmentGone : AnswerOutcome

    /** Text and attachment stay with the caller. */
    data class Failed(
        val error: AppError,
    ) : AnswerOutcome
}

/** Unfinished answers by question. They outlive the sheet and the app, and end with the login. */
interface AnswerDrafts {
    suspend fun text(questionId: String): String?

    /** A blank text removes the draft. */
    suspend fun save(
        questionId: String,
        text: String,
    )
}

/** Why a question was not delivered. */
enum class AskProblem {
    /** Words the other side or ONVO does not take. */
    Content,

    /** The other side takes no questions, or not from this person. */
    Closed,

    /** Nobody has this name. */
    Unavailable,

    /** Too many questions in a short time. */
    Limited,
    Offline,
    Other,
    ;

    companion object {
        fun of(error: AppError): AskProblem = when (error.status) {
            null -> if (error.isOffline) Offline else Other
            400, 422 -> Content
            403 -> Closed
            404 -> Unavailable
            429 -> Limited
            else -> Other
        }
    }
}
