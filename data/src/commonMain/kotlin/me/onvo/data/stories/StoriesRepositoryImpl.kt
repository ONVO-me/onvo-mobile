package me.onvo.data.stories

import kotlin.time.Clock
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.TimeSource
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonNull
import me.onvo.core.dispatcher.AppCoroutineScope
import me.onvo.core.error.AppError
import me.onvo.core.error.isNotFound
import me.onvo.core.paging.Page
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.result.map
import me.onvo.data.api.Api
import me.onvo.data.api.ApiRequest
import me.onvo.data.api.jsonBody
import me.onvo.data.posts.repeatable
import me.onvo.data.session.Switches
import me.onvo.data.session.forThisAccount
import me.onvo.data.session.untilAccountChanges
import me.onvo.data.session.withNumber
import me.onvo.domain.media.UploadsRepository
import me.onvo.domain.session.SessionScopedCache
import me.onvo.domain.stories.StoriesRepository
import me.onvo.domain.stories.Story
import me.onvo.domain.stories.StoryComment
import me.onvo.domain.stories.StoryOpening
import me.onvo.domain.stories.StoryParcel
import me.onvo.domain.stories.StoryPublishResult
import me.onvo.domain.stories.StoryPublishing
import me.onvo.domain.stories.StoryTray
import me.onvo.domain.stories.StoryViewer
import me.onvo.domain.stories.oldestFirst

/** @param guestAvatar what the server puts where a story has no picture. */
class StoriesRepositoryImpl(
    private val api: Api,
    appScope: AppCoroutineScope,
    uploads: UploadsRepository,
    private val guestAvatar: () -> String? = { null },
    private val now: () -> Instant = { Clock.System.now() },
    private val clock: TimeSource.WithComparableMarks = TimeSource.Monotonic,
) : StoriesRepository,
    SessionScopedCache {
    /** What is known about the last answer. */
    private data class Loaded(
        val at: ComparableTimeMark? = null,
        /** False when the server had more than fits into one answer. Then stories of a person can be missing. */
        val isComplete: Boolean = false,
        /** Something changed while a viewer was open. */
        val hasMissed: Boolean = false,
        /** How many requests have left. One that has not can still serve everybody who asks. */
        val departures: Int = 0,
    )

    private val scope = appScope.scope
    private val requests = StoryRequests(scope)
    private val loaded = MutableStateFlow(Loaded())
    private val loading = Mutex()
    private val refused = MutableSharedFlow<AppError>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val likes = Switches(scope, PAUSE, clock, send = ::sendLike, changed = ::redrawLike)
    private val shelf = StoryShelf(now) { id -> likes.wanted(id)?.takeIf { likes.isBusy(id) } }
    private val views = StoryViews(scope, requests, now, send = ::sendView, isGone = shelf::isGone)
    private val publisher = StoryPublisher(api, uploads, requests, PublisherTray(), now)

    override val tray: StateFlow<StoryTray> = shelf.tray
    override val failures: SharedFlow<AppError> = refused.asSharedFlow()
    override val publishing: StateFlow<StoryPublishing> = publisher.publishing

    init {
        scope.launch {
            tray.map { all -> all.stories.mapNotNull { it.expiresAt }.minOrNull() }.distinctUntilChanged().collectLatest { end ->
                if (end == null) return@collectLatest
                // A moment later, so that the clock is surely past it.
                delay((end - now()).coerceAtLeast(0.seconds) + 200.milliseconds)
                // There may be others in its place, so the next look asks the server.
                if (shelf.prune()) loaded.update { it.copy(at = null) }
            }
        }
    }

    // Loading

    override suspend fun refresh(reason: StoriesRepository.Reason) {
        // It goes on when the screen that asked is left: others wait for the same answer.
        scope.async { untilAccountChanges { load(reason).let { AppResult.success(Unit) } } }.await()
    }

    private suspend fun load(reason: StoriesRepository.Reason) {
        val isChange = reason == StoriesRepository.Reason.Changed
        // The row behind the viewer must not move. It catches up afterwards.
        if (shelf.isWatched) {
            if (isChange || !tray.value.isLoaded) loaded.update { it.copy(hasMissed = true) }
            return
        }
        val before = loaded.value.departures
        if (!isChange && isFresh) return
        loading.withLock {
            // An answer that was on its way already may not know about the change. The first request
            // that left since does, whoever started it.
            if (loaded.value.departures > before || (!isChange && isFresh)) return
            shelf.begin()
            if (!tray.value.isLoaded) trayPages.cached()?.let { shelf.show(it.items, isFresh = false) }
            fetch { ask -> requests.quiet(ask) }
        }
    }

    private val isFresh: Boolean get() = loaded.value.at?.let { it.elapsedNow() < FRESHNESS } == true && tray.value.error == null

    // Guests read stories without a token. Older servers take theirs for a member with a broken number.
    private val trayPages =
        api.page({ ApiRequest.get("stories", "limit" to 200, "tray" to 1, cached = true) }) {
            it.story(guestAvatar())
        }

    private suspend fun fetch(
        door: suspend (suspend () -> AppResult<Page<Story>, AppError>) -> AppResult<Page<Story>, AppError>,
    ): List<Story>? {
        val answer =
            forThisAccount {
                door {
                    loaded.update { it.copy(departures = it.departures + 1) }
                    trayPages.load(null)
                }
            }
        val page =
            when (answer) {
                is AppResult.Success -> answer.value
                is AppResult.Failure -> return null.also { shelf.fail(answer.error) }
            }
        val saved = page.savedBecause
        if (saved != null) {
            if (!shelf.isWatched) shelf.show(page.items, isFresh = true)
            shelf.fail(saved)
            return null
        }
        loaded.update { it.copy(at = clock.markNow(), isComplete = page.next == null, hasMissed = it.hasMissed || shelf.isWatched) }
        if (shelf.isWatched) shelf.skip() else shelf.show(page.items, isFresh = true)
        return page.items
    }

    override fun peek(id: String): Story? = shelf.story(id)

    override fun observe(id: String): Flow<Story?> = shelf.observe(id)

    // Opening

    override suspend fun open(
        id: String,
        order: List<String>?,
    ): AppResult<StoryOpening, AppError> {
        val known = shelf.story(id)
        val atUnseen = order?.isEmpty() == true
        if (known != null && isEnough(order.orEmpty(), known)) {
            val theirs = order?.takeIf { id in it } ?: shelf.series(known).map { it.id }
            return AppResult.success(opening(known, theirs, atUnseen))
        }
        val ask =
            suspend {
                api.get("stories/$id", "series" to 1) { it.storySeries(guestAvatar()) }
            }
        // Nobody waits long for news of something that could play already.
        val answer = forThisAccount { if (known == null) requests.tapped(ask = ask) else withTimeoutOrNull(PATIENCE) { ask() } }
        val series =
            when (answer) {
                is AppResult.Success -> answer.value

                else -> {
                    val error = (answer as? AppResult.Failure)?.error
                    if (error?.isNotFound == true) shelf.isGone(id)
                    // Without a network, or with a slow one, what is here plays at once.
                    return if (known == null || error?.isNotFound == true) {
                        AppResult.failure(error ?: AppError.Network.Timeout())
                    } else {
                        AppResult.success(opening(known, shelf.series(known).map { it.id }, atUnseen))
                    }
                }
            }
        shelf.visit(series.series + series.story)
        val story = shelf.story(id) ?: series.story
        val theirs =
            when {
                series.series.any { it.id == id } -> series.series.oldestFirst().map { it.id }

                // A story that has ended is for its author alone.
                shelf.isOver(story) -> listOf(id)

                else -> shelf.series(story).map { it.id }
            }
        return AppResult.success(opening(story, theirs, atUnseen))
    }

    /** A row of several people plays as it stands. The stories of one person have to be complete. */
    private fun isEnough(
        order: List<String>,
        story: Story,
    ): Boolean {
        val isListed = story.id in order
        if (isListed && order.any { id -> shelf.story(id)?.let { it.user.id != story.user.id } == true }) return true
        return loaded.value.isComplete && loaded.value.at != null && (isListed || isFresh)
    }

    private fun opening(
        story: Story,
        order: List<String>,
        atUnseen: Boolean,
    ): StoryOpening {
        val unseen = if (atUnseen) order.firstNotNullOfOrNull { id -> shelf.story(id)?.takeIf { !it.seen && !shelf.isOver(it) } } else null
        return StoryOpening(unseen ?: story, order.toImmutableList())
    }

    override fun startWatching(viewer: String) = shelf.startWatching(viewer)

    override fun stopWatching(viewer: String) {
        if (!shelf.stopWatching(viewer) || !loaded.value.hasMissed) return
        loaded.update { it.copy(hasMissed = false) }
        scope.launch { refresh(StoriesRepository.Reason.Changed) }
    }

    override fun saw(
        id: String,
        tells: Boolean,
    ) {
        val story = shelf.story(id)?.takeUnless(shelf::isOver) ?: return
        shelf.saw(id)
        if (tells) views.add(story)
    }

    private suspend fun sendView(id: String): EmptyResult<AppError> = withNumber(id) { api.post("stories/views", jsonBody("id" to it)) }

    // Changing

    override fun setLiked(
        id: String,
        liked: Boolean,
    ) {
        val story = shelf.story(id)?.takeUnless(shelf::isOver) ?: return
        // After news from the server the switch would start from the wrong side.
        if (!likes.isBusy(id)) likes.learn(id, story.liked, clock.markNow())
        likes.set(id, was = story.liked, failed = { if (it.isNotFound) shelf.isGone(id) else refused.tryEmit(it) }) { liked }
    }

    private suspend fun sendLike(
        id: String,
        liked: Boolean,
    ): EmptyResult<AppError> = requests.tapped { api.send(repeatable("stories/$id/likes", body = null, isOn = liked)) }

    private fun redrawLike(id: String) {
        likes.wanted(id)?.let { liked -> shelf.change(id) { it.with(liked) } }
    }

    override suspend fun setCaption(
        id: String,
        caption: String?,
    ): EmptyResult<AppError> {
        val before = shelf.story(id)?.caption
        val text = caption?.trim()?.ifEmpty { null }
        shelf.setCaption(id, text)
        val answer = requests.tapped { api.patch("stories/$id", jsonBody("caption" to (text ?: JsonNull))) }
        if (answer is AppResult.Failure) shelf.setCaption(id, before)
        return answer
    }

    override suspend fun delete(id: String): EmptyResult<AppError> {
        // The ring goes at once and comes back when the server refuses.
        val putBack = shelf.remove(id)
        val answer = withNumber(id) { number -> requests.tapped { api.delete("stories", jsonBody("id" to number)) } }
        // It had ended in the meantime.
        if (answer !is AppResult.Failure || answer.error.isNotFound) return AppResult.success(Unit)
        putBack()
        return answer
    }

    // People and comments

    override suspend fun viewers(id: String): AppResult<ImmutableList<StoryViewer>, AppError> = requests
        .tapped { api.list("stories/viewers", "story_id" to id) { it.storyViewer() } }
        .map { it.toImmutableList() }

    override suspend fun likers(id: String): AppResult<ImmutableList<StoryViewer>, AppError> = requests
        .tapped { api.list("stories/$id/likers") { it.storyViewer() } }
        .map { it.toImmutableList() }

    override suspend fun comments(id: String): AppResult<ImmutableList<StoryComment>, AppError> = requests
        .tapped { api.list("stories/$id/comments") { it.storyComment() } }
        .map { it.toImmutableList() }

    override suspend fun comment(
        id: String,
        body: String,
        parentId: String?,
        replyToId: String?,
        isAnonymous: Boolean,
    ): AppResult<StoryComment, AppError> {
        val request =
            jsonBody(
                "body" to body.trim(),
                "parent_comment_id" to parentId?.toLongOrNull(),
                "reply_to_comment_id" to replyToId?.toLongOrNull(),
                "is_anonymous" to isAnonymous,
            )
        return requests.tapped { api.post("stories/$id/comments", request) { it.storyComment() } }
    }

    override suspend fun deleteComment(commentId: String): EmptyResult<AppError> =
        requests.tapped { api.delete("stories/comments/$commentId") }

    override suspend fun setCommentLiked(
        commentId: String,
        liked: Boolean,
    ): EmptyResult<AppError> = requests.tapped { api.send(repeatable("stories/comments/$commentId/likes", body = null, isOn = liked)) }

    // Publishing

    override suspend fun publish(
        parcel: StoryParcel,
        me: String?,
    ): StoryPublishResult = scope.async { publisher.publish(parcel, me) }.await()

    private inner class PublisherTray : StoryPublisher.Tray {
        override fun isOver(id: String): Boolean = shelf.story(id)?.let(shelf::isOver) == true

        override fun own(me: String?): List<String> = tray.value.stories
            .filter { it.user.id == me }
            .map { it.id }

        override suspend fun delete(id: String) = this@StoriesRepositoryImpl.delete(id)

        override suspend fun fetch(): List<Story>? = this@StoriesRepositoryImpl.fetch { ask -> requests.tapped(ask = ask) }

        override suspend fun refresh() = this@StoriesRepositoryImpl.refresh(StoriesRepository.Reason.Changed)
    }

    override fun clearSession() {
        likes.clear()
        views.clear()
        publisher.clear()
        shelf.clear()
        loaded.value = Loaded()
    }

    private companion object {
        val FRESHNESS = 60.seconds
        val PATIENCE = 3.seconds
        val PAUSE = 300.milliseconds
    }
}
