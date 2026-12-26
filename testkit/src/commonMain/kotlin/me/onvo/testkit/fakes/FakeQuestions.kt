package me.onvo.testkit.fakes

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import me.onvo.core.error.AppError
import me.onvo.core.paging.Page
import me.onvo.core.paging.PageSource
import me.onvo.core.paging.PagedList
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.posts.PostAttachment
import me.onvo.domain.questions.AnswerDrafts
import me.onvo.domain.questions.AnswerOutcome
import me.onvo.domain.questions.Question
import me.onvo.domain.questions.QuestionDraft
import me.onvo.domain.questions.QuestionsRepository
import me.onvo.domain.questions.SenderLocation

/** The questions of a server that lives in the test. Fill the lists with `received.insert(…)`. */
class FakeQuestions(
    scope: CoroutineScope,
    /** What the server has in the list of sent questions. */
    var onServerSent: List<Question> = emptyList(),
) : QuestionsRepository {
    override val received = PagedList<Question>(scope, PageSource { AppResult.success(Page(emptyList())) }) { it.id }
    override val archived = PagedList<Question>(scope, PageSource { AppResult.success(Page(emptyList())) }) { it.id }
    override val sent = PagedList<Question>(scope, PageSource { AppResult.success(Page(onServerSent)) }) { it.id }
    override val drafts = FakeDrafts()

    /** Answers of the server. Null means that there is no such question. */
    var loads: AppResult<Question?, AppError> = AppResult.success(null)
    var changes: EmptyResult<AppError> = AppResult.success(Unit)
    var asks: EmptyResult<AppError> = AppResult.success(Unit)

    /** One for each attempt, the last one for all further ones. */
    var answers: List<AnswerOutcome> = listOf(AnswerOutcome.Published("900"))
    var location: AppResult<SenderLocation, AppError> = AppResult.failure(AppError.Unknown())

    /** Holds every question and answer back until it is completed. */
    var gate: CompletableDeferred<Unit>? = null

    var loadCount = 0
        private set
    val asked = mutableListOf<QuestionDraft>()
    val published = mutableListOf<Triple<String, String, PostAttachment?>>()
    val seen = mutableListOf<String>()
    val calls = mutableListOf<String>()

    private val lists = listOf(received, archived, sent)

    override fun peek(id: String): Question? = lists.firstNotNullOfOrNull { list -> list.items.firstOrNull { it.id == id } }

    override fun observe(id: String): Flow<Question?> =
        combine(received.state, archived.state, sent.state) { _, _, _ -> peek(id) }.distinctUntilChanged()

    override suspend fun load(id: String): AppResult<Question?, AppError> {
        loadCount += 1
        gate?.await()
        return loads
    }

    override suspend fun markSeen(id: String): EmptyResult<AppError> {
        seen += id
        return changes
    }

    override suspend fun setArchived(
        id: String,
        archived: Boolean,
    ) = change("archive $id $archived")

    override suspend fun delete(id: String) = change("delete $id")

    override suspend fun unsend(id: String) = change("unsend $id")

    override suspend fun setSenderBlocked(
        id: String,
        blocked: Boolean,
    ) = change("block $id $blocked")

    override suspend fun senderLocation(id: String) = location

    override suspend fun ask(draft: QuestionDraft): EmptyResult<AppError> {
        asked += draft
        gate?.await()
        return asks
    }

    override suspend fun answer(
        id: String,
        text: String,
        attachment: PostAttachment?,
    ): AnswerOutcome {
        published += Triple(id, text, attachment)
        gate?.await()
        return answers.getOrElse(published.size - 1) { answers.last() }
    }

    private suspend fun change(call: String): EmptyResult<AppError> {
        calls += call
        gate?.await()
        return changes
    }
}

class FakeDrafts : AnswerDrafts {
    val texts = mutableMapOf<String, String>()

    override suspend fun text(questionId: String): String? = texts[questionId]

    override suspend fun save(
        questionId: String,
        text: String,
    ) {
        if (text.isBlank()) texts.remove(questionId) else texts[questionId] = text
    }
}
