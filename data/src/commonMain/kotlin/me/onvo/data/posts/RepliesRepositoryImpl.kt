package me.onvo.data.posts

import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.onvo.core.dispatcher.AppCoroutineScope
import me.onvo.core.error.isNotFound
import me.onvo.core.error.retryAfter
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.core.result.getOrNull
import me.onvo.data.api.Api
import me.onvo.data.api.jsonBody
import me.onvo.data.session.untilAccountChanges
import me.onvo.domain.people.Author
import me.onvo.domain.posts.PendingReply
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostChange
import me.onvo.domain.posts.RepliesRepository
import me.onvo.domain.posts.ReplyDraft
import me.onvo.domain.session.SessionGeneration
import me.onvo.domain.session.SessionScopedCache

/** @param me whoever is signed in, which decides whose drafts are shown. */
class RepliesRepositoryImpl(
    private val api: Api,
    appScope: AppCoroutineScope,
    private val news: PostNews,
    me: () -> Author?,
    private val now: () -> Instant = { Clock.System.now() },
) : RepliesRepository,
    SessionScopedCache {
    private data class Waiting(
        val reply: PendingReply,
        /** It answers the post itself, which then counts one more. */
        val isFirstLevel: Boolean,
        val login: Long,
        /** The connection broke after the request left, so the server may have it. */
        val mayHaveArrived: Boolean = false,
    )

    private val waiting = MutableStateFlow<List<Waiting>>(emptyList())
    private val guests = MutableStateFlow<ImmutableSet<String>>(persistentSetOf())
    private val drafts = ReplyDrafts { me()?.id }
    private val wake = Channel<Unit>(Channel.CONFLATED)

    override val ownGuestReplies: StateFlow<ImmutableSet<String>> = guests.asStateFlow()

    init {
        // One request at a time: the server allows five in ten seconds, refused ones included.
        appScope.scope.launch {
            for (signal in wake) {
                while (true) deliver(next() ?: break)
            }
        }
    }

    override fun pending(postId: String): Flow<ImmutableList<PendingReply>> =
        waiting.map { all -> all.map { it.reply }.filter { it.postId == postId }.toImmutableList() }.distinctUntilChanged()

    @OptIn(ExperimentalUuidApi::class)
    override fun send(
        post: Post,
        body: String,
        author: Author,
        target: Post?,
    ) {
        val text = body.trim()
        if (text.isEmpty()) return
        val answered = target?.takeIf { it.id != post.id }
        val reply = PendingReply(Uuid.random().toString(), post.postId ?: post.id, (answered ?: post).id, text, author, now())
        waiting.update { it + Waiting(reply, isFirstLevel = answered == null, login = SessionGeneration.current) }
        wake.trySend(Unit)
    }

    override fun retry(id: String) {
        change(id) { if (it.hasFailed) it.copy(state = PendingReply.State.Waiting) else it }
        wake.trySend(Unit)
    }

    override fun cancel(id: String): PendingReply? {
        val reply = waiting.value.firstOrNull { it.reply.id == id }?.reply
        remove(id)
        return reply
    }

    override fun draft(postId: String): ReplyDraft = drafts.draft(postId)

    override fun keep(
        postId: String,
        draft: ReplyDraft,
    ) = drafts.keep(postId, draft)

    private fun next(): Waiting? {
        val next = waiting.value.filter { it.reply.state == PendingReply.State.Waiting }.minByOrNull { it.reply.writtenAt } ?: return null
        change(next.reply.id) { it.copy(state = PendingReply.State.Sending) }
        return next
    }

    private suspend fun deliver(item: Waiting) {
        val reply = item.reply
        if (item.login != SessionGeneration.current) return
        if (item.mayHaveArrived) find(reply)?.let { return arrived(item, it) }
        val body =
            jsonBody(
                "body" to reply.body,
                "parent_message_id" to reply.parentId.toLongOrNull().takeUnless { item.isFirstLevel },
                "is_anonymous" to true.takeIf { reply.isAnonymous },
            )
        val answer = untilAccountChanges { api.post("posts/${reply.postId}/replies", body) { it.post() } } ?: return
        val error = (answer as? AppResult.Failure)?.error ?: return arrived(item, answer.getOrNull() ?: return)
        val status = error.status
        val isUnclear = status == null || status >= 500
        if (isUnclear) find(reply)?.let { return arrived(item, it) }
        if (item.login != SessionGeneration.current) return
        val retryAt = if (status == 429) now() + (error.retryAfter ?: 10.seconds) else null
        waiting.update { all ->
            all.map {
                if (it.reply.id != reply.id) return@map it
                it.copy(reply = it.reply.copy(state = PendingReply.State.Failed(error, retryAt)), mayHaveArrived = isUnclear)
            }
        }
        if (error.isNotFound) news.tell(PostChange.ThreadChanged(reply.postId))
    }

    /**
     * Looks through the thread for a reply whose answer got lost on the way. An anonymous reply can
     * not be recognized: there the person decides whether to try again.
     */
    private suspend fun find(reply: PendingReply): Post? {
        if (reply.isAnonymous) return null
        // Clocks of phones and servers are never quite the same.
        val earliest = reply.writtenAt - 20.seconds
        var cursor: String? = null
        repeat(FIND_PAGES) {
            val page = untilAccountChanges { api.thread(reply.postId, cursor) }?.getOrNull() ?: return null
            page.messages
                .firstOrNull {
                    it.isComment &&
                        it.author?.id == reply.author.id &&
                        it.parentId == reply.parentId &&
                        it.body?.trim() == reply.body &&
                        it.createdAt >= earliest
                }?.let { return it }
            cursor = page.next ?: return null
        }
        return null
    }

    private fun arrived(
        item: Waiting,
        stored: Post,
    ) {
        if (item.login != SessionGeneration.current) return
        if (item.reply.isAnonymous) guests.update { (it + stored.id).toImmutableSet() }
        // The stored reply first: the row must not disappear for a moment.
        news.tell(PostChange.Arrived(stored))
        if (item.isFirstLevel) news.tell(PostChange.Replied(item.reply.postId, 1))
        remove(item.reply.id)
    }

    private fun change(
        id: String,
        edit: (PendingReply) -> PendingReply,
    ) = waiting.update { all -> all.map { if (it.reply.id == id) it.copy(reply = edit(it.reply)) else it } }

    private fun remove(id: String) = waiting.update { all -> all.filter { it.reply.id != id } }

    /** What still waits must not go out under the next name, so it becomes a draft of its writer again. */
    override fun clearSession() {
        val unsent = waiting.value
        waiting.value = emptyList()
        guests.value = persistentSetOf()
        // A draft has no sender, so an anonymous text would go out under the person's own name.
        unsent
            .map { it.reply }
            .filterNot { it.isAnonymous }
            .sortedBy { it.writtenAt }
            .forEach { drafts.putBack(it.author.id, it.postId, it.body) }
    }

    private companion object {
        const val FIND_PAGES = 10
    }
}
