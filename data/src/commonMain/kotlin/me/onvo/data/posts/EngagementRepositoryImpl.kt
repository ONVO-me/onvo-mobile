package me.onvo.data.posts

import kotlin.time.ComparableTimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import me.onvo.core.dispatcher.AppCoroutineScope
import me.onvo.core.error.AppError
import me.onvo.core.error.isNotFound
import me.onvo.core.result.EmptyResult
import me.onvo.data.api.Api
import me.onvo.data.api.jsonBody
import me.onvo.data.session.Switches
import me.onvo.data.session.withNumber
import me.onvo.domain.posts.EngagementFailure
import me.onvo.domain.posts.EngagementKind
import me.onvo.domain.posts.EngagementRepository
import me.onvo.domain.posts.Engagements
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostChange
import me.onvo.domain.posts.get
import me.onvo.domain.session.SessionScopedCache

class EngagementRepositoryImpl(
    private val api: Api,
    appScope: AppCoroutineScope,
    private val news: PostNews,
    clock: TimeSource.WithComparableMarks = TimeSource.Monotonic,
) : EngagementRepository,
    SessionScopedCache {
    private val shown = MutableStateFlow(Engagements())
    private val refused = MutableSharedFlow<EngagementFailure>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val events = FeedEventReporter(appScope.scope) { api.post("feed/events", jsonBody("events" to it)) }
    private val switches = Switches(appScope.scope, clock = clock, send = ::send, changed = ::redraw)

    override val engagements: StateFlow<Engagements> = shown.asStateFlow()
    override val failures: SharedFlow<EngagementFailure> = refused.asSharedFlow()

    override fun toggle(
        kind: EngagementKind,
        post: Post,
    ) = set(kind, post) { !it }

    override fun set(
        kind: EngagementKind,
        post: Post,
        isOn: Boolean,
    ) = set(kind, post) { isOn }

    private fun set(
        kind: EngagementKind,
        post: Post,
        next: (Boolean) -> Boolean,
    ) = switches.set(
        Engagements.Key(post.id, kind),
        was = post.viewer[kind],
        failed = { error ->
            refused.tryEmit(EngagementFailure(kind, post.id, error))
            if (error.isNotFound) news.tell(post.isGone())
        },
        next = next,
    )

    private suspend fun send(
        key: Engagements.Key,
        isOn: Boolean,
    ): EmptyResult<AppError> = withNumber(key.messageId) { id ->
        val body = jsonBody("message_id" to id)
        when (key.kind) {
            EngagementKind.Like -> api.send(repeatable("likes", body, isOn))
            EngagementKind.Save -> api.send(repeatable("bookmarks", body, isOn))
            EngagementKind.Repost -> if (isOn) api.send(repeatable("messages/repost", body)) else api.delete("messages/$id/reposts")
        }
    }

    private fun redraw(key: Engagements.Key) {
        val isOn = switches.wanted(key) ?: return
        shown.update { it.with(key, isOn) }
    }

    /** Ask before a request, for [adopt]. */
    internal fun now(): ComparableTimeMark = switches.now()

    /**
     * A page that was asked for after the last confirmed change is newer than what was tapped here,
     * for example when the same person took a like back on another device. The value stays known:
     * other screens still hold a post from before the change.
     */
    internal fun adopt(
        posts: List<Post>,
        askedAt: ComparableTimeMark,
    ) {
        for (post in posts) {
            for (kind in EngagementKind.entries) switches.learn(Engagements.Key(post.id, kind), post.viewer[kind], askedAt)
        }
    }

    override fun impression(messageId: String) = events.impression(messageId)

    override fun dwell(
        messageId: String,
        milliseconds: Long,
    ) = events.dwell(messageId, milliseconds)

    override fun open(messageId: String) = events.open(messageId)

    override fun flush() = events.flush()

    override fun clearSession() {
        switches.clear()
        shown.value = Engagements()
    }
}

/** The server does not know this message any more. */
internal fun Post.isGone(): PostChange {
    val thread = postId ?: id
    return if (isComment) PostChange.RemovedReply(id, thread) else PostChange.Removed(thread)
}
