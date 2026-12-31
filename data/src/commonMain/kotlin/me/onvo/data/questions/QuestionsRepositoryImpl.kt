package me.onvo.data.questions

import io.ktor.http.HttpMethod
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.io.files.Path
import me.onvo.core.error.AppError
import me.onvo.core.error.isOffline
import me.onvo.core.error.status
import me.onvo.core.paging.PagedList
import me.onvo.core.paging.PagedPhase
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.result.getOrElse
import me.onvo.core.result.getOrNull
import me.onvo.core.result.map
import me.onvo.core.result.onFailure
import me.onvo.core.result.onSuccess
import me.onvo.data.api.Api
import me.onvo.data.api.ApiRequest
import me.onvo.data.api.Auth
import me.onvo.data.api.jsonBody
import me.onvo.data.posts.fields
import me.onvo.data.session.AccountFile
import me.onvo.data.session.LoginScope
import me.onvo.data.session.PerLogin
import me.onvo.data.session.withNumber
import me.onvo.domain.posts.PostAttachment
import me.onvo.domain.posts.PostChange
import me.onvo.domain.posts.PostsRepository
import me.onvo.domain.questions.AnswerDrafts
import me.onvo.domain.questions.AnswerOutcome
import me.onvo.domain.questions.Question
import me.onvo.domain.questions.QuestionDraft
import me.onvo.domain.questions.QuestionsRepository
import me.onvo.domain.questions.SenderLocation
import me.onvo.domain.session.SessionStore

/**
 * @param token the account that is signed in now, see `accountOf`.
 * @param folder for unfinished answers. Private to the app and outside of backups.
 * @param scope lives as long as the app, on the main thread.
 */
class QuestionsRepositoryImpl(
    private val api: Api,
    session: SessionStore,
    token: () -> String?,
    private val posts: PostsRepository,
    folder: Path?,
    io: CoroutineDispatcher,
    scope: CoroutineScope,
) : QuestionsRepository {
    private inner class Lists(
        val login: LoginScope,
    ) {
        val received = list("posts/inbox")
        val archived = list("posts/inbox", "archived" to 1)
        val answered = list("posts/inbox", "answered" to 1)
        val sent = list("posts/sent")
        val drafts = AnswerDraftsImpl(login, file)

        init {
            login.scope.launch { drafts.open() }
        }

        private fun list(
            path: String,
            vararg query: Pair<String, Any?>,
        ) = PagedList(
            login.scope,
            api.page({ cursor -> ApiRequest.get(path, *query, "cursor" to cursor, "limit" to PAGE, cached = cursor == null) }) {
                it.question()
            },
        ) { it.id }

        fun each(change: (PagedList<Question>) -> Unit) = listOf(received, archived, answered, sent).forEach(change)

        fun peek(id: String) = received.find(id) ?: archived.find(id) ?: answered.find(id) ?: sent.find(id)

        /** The question was answered or is gone. */
        suspend fun forget(id: String) {
            received.remove(id)
            archived.remove(id)
            drafts.save(id, "")
        }
    }

    private val file = AccountFile(folder, io)
    private val logins = PerLogin(session, token, scope) { Lists(it) }
    private val lists: Lists get() = logins.current

    override val received: PagedList<Question> get() = lists.received
    override val archived: PagedList<Question> get() = lists.archived
    override val answered: PagedList<Question> get() = lists.answered
    override val sent: PagedList<Question> get() = lists.sent
    override val drafts: AnswerDrafts get() = lists.drafts

    override fun peek(id: String): Question? = lists.peek(id)

    override fun observe(id: String): Flow<Question?> {
        val lists = lists
        return combine(lists.received.state, lists.archived.state, lists.answered.state, lists.sent.state) { _, _, _, _ ->
            lists.peek(id)
        }.distinctUntilChanged()
    }

    override suspend fun load(id: String): AppResult<Question?, AppError> {
        val lists = lists
        val question = api.list("posts/inbox", "message_id" to id) { it.question() }.map { rows -> rows.firstOrNull { it.id == id } }
        if (question is AppResult.Success) {
            val value = question.value
            if (value != null) lists.each { list -> if (list.find(id) != null) list.replace(value) }
        }
        return question
    }

    override suspend fun markSeen(id: String): EmptyResult<AppError> {
        val list = listOf(lists.received, lists.archived).firstOrNull { it.find(id) != null }
        val question = list?.find(id)
        if (question?.isSeen == true) return AppResult.success(Unit)
        val send = suspend { change("messages/seen", id) }
        return if (list == null || question == null) send() else list.replace(question.copy(isSeen = true), send)
    }

    override suspend fun setArchived(
        id: String,
        archived: Boolean,
    ): EmptyResult<AppError> {
        val lists = lists
        val (from, to) = if (archived) lists.received to lists.archived else lists.archived to lists.received
        val question = from.find(id)
        return from.remove(id) { change(if (archived) "messages/archive" else "messages/unarchive", id) }.onSuccess {
            // A folder that nobody opened yet loads it by itself.
            if (question != null && to.state.value.phase == PagedPhase.Loaded) to.insertByDate(question.copy(isArchived = archived))
        }
    }

    /** A question older than everything loaded comes with its page, unless there is none. */
    private fun PagedList<Question>.insertByDate(question: Question) {
        val place = items.indexOfFirst { it.createdAt < question.createdAt }
        if (place >= 0) {
            insert(question, place)
        } else if (!state.value.hasMore) {
            insert(question, items.size)
        }
    }

    override suspend fun delete(id: String): EmptyResult<AppError> {
        val lists = lists
        val list = if (lists.archived.find(id) != null) lists.archived else lists.received
        return list
            .remove(id) {
                withNumber(id) { api.delete("messages", jsonBody("ids" to listOf(it))) }
            }.onSuccess { lists.forget(id) }
    }

    override suspend fun unsend(id: String): EmptyResult<AppError> {
        val sent = lists.sent
        return sent
            .remove(id) { api.post("messages/$id/unsend") }
            // It has just been answered, so its row says something else now.
            .onFailure { if (it.status == 409) sent.refresh() }
    }

    override suspend fun restore(id: String): EmptyResult<AppError> {
        val lists = lists
        return api.post("messages/$id/restore").onSuccess {
            lists.answered.remove(id)
            lists.received.refresh()
            if (lists.answered.state.value.phase == PagedPhase.Loaded) lists.answered.refresh()
        }
    }

    override suspend fun setSenderBlocked(
        id: String,
        blocked: Boolean,
    ): EmptyResult<AppError> {
        val lists = lists
        val question = lists.peek(id) ?: load(id).getOrElse { return AppResult.failure(it) }
        val key = question?.takeIf { it.canBlockSender }?.senderKey ?: return AppResult.failure(AppError.Local.NotFound(id))
        lists.showBlocked(key, blocked)
        return api
            .send(
                ApiRequest(
                    HttpMethod.Post,
                    "mutes",
                    body = jsonBody("target_vuse" to key, "action" to if (blocked) "mute" else "unmute"),
                    isRepeatable = true,
                ),
            ).onFailure { lists.showBlocked(key, question.isSenderBlocked) }
            .onSuccess {
                // Only the server can group message-specific handles by sender.
                // The short label is for display, never for a blocking decision.
                if (lists.received.items.isNotEmpty()) lists.received.refresh()
                if (lists.archived.items.isNotEmpty()) lists.archived.refresh()
            }
    }

    /** Optimistically update the question while the block request is in flight. */
    private fun Lists.showBlocked(
        key: String,
        isBlocked: Boolean,
    ) = each { list ->
        list.items.filter { it.senderKey == key }.forEach { list.replace(it.copy(isSenderBlocked = isBlocked)) }
    }

    override suspend fun senderLocation(id: String): AppResult<SenderLocation, AppError> =
        api.get("messages/$id/sender-location") { it.senderLocation() }

    override suspend fun ask(draft: QuestionDraft): EmptyResult<AppError> {
        val body =
            jsonBody(
                "recipient" to draft.recipient,
                "body" to draft.body?.trim()?.ifEmpty { null },
                "is_anonymous" to draft.isAnonymous,
                "quote_message_id" to draft.aboutMessageId?.toLongOrNull(),
                *draft.attachment.fields(),
            )
        val lists = lists
        return api.post("messages", body, auth = Auth.AnonOrUser).onSuccess {
            if (lists.login.account != null && !lists.sent.state.value.isFirstLoad) lists.sent.refresh()
        }
    }

    override suspend fun answer(
        id: String,
        text: String,
        attachment: PostAttachment?,
    ): AnswerOutcome {
        val lists = lists
        val number = id.toLongOrNull() ?: return AnswerOutcome.Gone
        val body = jsonBody("message_id" to number, "body" to text.trim(), *attachment.fields())
        val answer = api.post("messages/reply", body) { it.id("post_id") }
        val post =
            when (answer) {
                is AppResult.Success -> answer.value
                is AppResult.Failure -> {
                    val error = answer.error
                    // The server has no key that tells a second attempt from a second answer.
                    val mayHaveArrived = error.isOffline || error is AppError.Network.ServerError || error is AppError.Network.Serialization
                    if (!mayHaveArrived) return refused(lists, id, error, attachment != null)
                    published(lists, id) ?: return AnswerOutcome.Failed(error)
                }
            }
        lists.forget(id)
        lists.login.scope.launch { posts.load(post).getOrNull()?.let { posts.announce(PostChange.Arrived(it)) } }
        return AnswerOutcome.Published(post)
    }

    /** Looks for the post twice, because it may still be on its way into the lists. */
    private suspend fun published(
        lists: Lists,
        id: String,
    ): String? {
        val me = lists.login.account ?: return null
        repeat(2) { attempt ->
            if (attempt > 0) delay(2.seconds)
            posts
                .byUser(me)
                .load(null)
                .getOrNull()
                ?.items
                ?.firstOrNull { it.question?.id == id }
                ?.postId
                ?.let { return it }
        }
        return null
    }

    /** "Not found" is the answer for the question and for what is attached, so this asks which. */
    private suspend fun refused(
        lists: Lists,
        id: String,
        error: AppError,
        hasAttachment: Boolean,
    ): AnswerOutcome {
        val isAboutOne = error.status == 404 || (hasAttachment && error.status in setOf(409, 422))
        if (!isAboutOne) return AnswerOutcome.Failed(error)
        val question = load(id).getOrElse { return AnswerOutcome.Failed(error) }
        return when {
            question == null -> {
                lists.forget(id)
                AnswerOutcome.Gone
            }
            hasAttachment -> AnswerOutcome.AttachmentGone
            else -> AnswerOutcome.Failed(error)
        }
    }

    private suspend fun change(
        path: String,
        id: String,
    ): EmptyResult<AppError> = withNumber(id) {
        api.send(ApiRequest(HttpMethod.Post, path, body = jsonBody("ids" to listOf(it)), isRepeatable = true))
    }

    private companion object {
        const val PAGE = 20
    }
}

private fun PagedList<Question>.find(id: String): Question? = items.firstOrNull { it.id == id }
