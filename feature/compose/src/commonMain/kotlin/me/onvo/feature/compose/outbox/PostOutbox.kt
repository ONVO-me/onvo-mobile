package me.onvo.feature.compose.outbox

import androidx.compose.runtime.Immutable
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.onvo.core.error.AppError
import me.onvo.core.error.retryAfter
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.domain.media.UploadKind
import me.onvo.domain.media.UploadsRepository
import me.onvo.domain.posts.Category
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostAttachment
import me.onvo.domain.posts.PostChange
import me.onvo.domain.posts.PostDraft
import me.onvo.domain.posts.PostsRepository
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.me
import me.onvo.feature.compose.logic.PublishProblem
import me.onvo.feature.compose.logic.SavedCard
import me.onvo.feature.compose.logic.SavedPost
import me.onvo.feature.compose.logic.SavedUpload
import me.onvo.feature.compose.logic.SentPost
import me.onvo.feature.compose.store.Saved
import me.onvo.feature.compose.store.Shelf
import me.onvo.feature.compose.store.Status
import me.onvo.feature.compose.store.isInLine

/** Wakes the outbox when the app is closed or the phone is back online. */
fun interface OutboxRunner {
    fun schedule()
}

/** The post that is on its way now. */
@Immutable
data class Sending(
    val id: String,
    /** From 0 to 1 while its picture goes up. Null while the post itself is sent. */
    val upload: Float? = null,
)

sealed interface OutboxNews {
    data class Posted(
        val post: Post,
        val isQuote: Boolean,
    ) : OutboxNews

    data class Failed(
        val id: String,
        val problem: PublishProblem,
    ) : OutboxNews

    /** Nothing is lost: it goes out once there is a connection. */
    data class Waiting(
        val id: String,
    ) : OutboxNews
}

/**
 * Sends finished posts one after another, also when the composer is closed. They lie on the [shelf]
 * until the server has them, so a crash, a dead battery or a tunnel only delays them.
 */
class PostOutbox(
    private val shelf: Shelf<SavedPost>,
    private val posts: PostsRepository,
    private val uploads: UploadsRepository,
    private val session: SessionStore,
    private val scope: CoroutineScope,
    private val runner: OutboxRunner,
    private val now: () -> Instant = { Clock.System.now() },
) {
    private val sending = MutableStateFlow<Sending?>(null)
    val current: StateFlow<Sending?> = sending.asStateFlow()

    private val newsFlow = MutableSharedFlow<OutboxNews>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val news: SharedFlow<OutboxNews> = newsFlow.asSharedFlow()

    private val line = Mutex()

    /** Puts a finished post in line. */
    suspend fun send(entry: Saved<SavedPost>) {
        shelf.put(entry.copy(status = Status.Queued))
        wake()
    }

    /** Tries a failed one again. */
    fun retry(id: String) {
        scope.launch {
            shelf.update(id) { if (it.status is Status.Failed) it.copy(status = Status.Queued) else it }
            wake()
        }
    }

    /** Sends what waits, for the start of the app. */
    fun wake() {
        // First for the system: the app can be gone a moment from now.
        runner.schedule()
        scope.launch { drain() }
    }

    /** Returns false when it has to try again later. */
    suspend fun drain(): Boolean = line.withLock {
        val me = session.me ?: return false
        shelf.open(me.id)
        var next = nextInLine()
        while (next != null) {
            val isOver =
                try {
                    Delivery(next.id, me.id).run()
                } finally {
                    sending.value = null
                }
            if (!isOver) {
                newsFlow.tryEmit(OutboxNews.Waiting(next.id))
                return false
            }
            next = nextInLine()
        }
        true
    }

    /** The oldest first. */
    private fun nextInLine(): Saved<SavedPost>? = shelf.entries.value.lastOrNull { it.isInLine }

    private inner class Delivery(
        private val id: String,
        private val me: String,
    ) {
        private var uploadedAgain = false
        private var sentAgain = false
        private var waits = 0

        /** False when there is no connection. The entry stays in line. */
        suspend fun run(): Boolean {
            while (true) {
                val entry = shelf[id] ?: return true
                val since = (entry.status as? Status.Sending)?.since?.let(Instant::fromEpochMilliseconds)
                val goesOn = if (since != null) settle(entry.content, since) else attempt(entry.content)
                if (goesOn != Step.Again) return goesOn == Step.Over
            }
        }

        private suspend fun attempt(content: SavedPost): Step {
            val picture =
                (content.card as? SavedCard.Picture)?.let {
                    when (val answer = upload(it, content.quote != null)) {
                        is AppResult.Success -> it.copy(upload = answer.value)
                        is AppResult.Failure -> return uploadRefused(answer.error)
                    }
                }
            val ready = if (picture == null) content else content.copy(card = picture)
            sending.value = Sending(id)
            shelf.update(id) { it.copy(content = ready, status = Status.Sending(now().toEpochMilliseconds())) } ?: return Step.Over
            return when (val answer = publish(ready)) {
                is AppResult.Success -> posted(answer.value, ready)
                is AppResult.Failure -> refused(answer.error, ready)
            }
        }

        private suspend fun upload(
            picture: SavedCard.Picture,
            isQuote: Boolean,
        ): AppResult<SavedUpload, AppError> {
            picture.upload?.let { return AppResult.Success(it) }
            sending.value = Sending(id, 0f)
            val bytes = shelf.read(picture.file) ?: return AppResult.Failure(AppError.Local.NotFound(picture.file))
            val answer =
                uploads.upload(bytes, if (isQuote) UploadKind.ReplyMedia else UploadKind.MessageMedia) { share ->
                    sending.value = Sending(id, share)
                }
            return when (answer) {
                is AppResult.Success -> AppResult.Success(SavedUpload(answer.value))
                is AppResult.Failure -> answer
            }
        }

        private suspend fun publish(content: SavedPost): AppResult<Post, AppError> {
            val body = content.text.trim()
            val card = content.card
            val quote = content.quote
            if (quote != null) return posts.quote(quote.message, body, (card as? SavedCard.Picture)?.attachment)
            return posts.create(
                PostDraft(
                    body = body.ifEmpty { null },
                    attachment =
                        when (card) {
                            null -> null
                            is SavedCard.Picture -> card.attachment
                            is SavedCard.Game -> PostAttachment.Game(card.game.ref.share)
                            is SavedCard.Catalog -> PostAttachment.Catalog(card.pick.reference)
                        },
                    // Without a choice the server guesses from the text, which says little about a game.
                    category = content.topic ?: Category.Gaming.takeIf { card is SavedCard.Game },
                    audience = content.audience,
                ),
            )
        }

        private val SavedCard.Picture.attachment: PostAttachment.Photo?
            get() = upload?.let { PostAttachment.Photo(it.file, isDrawing = look == SavedCard.Picture.Look.Drawing) }

        private suspend fun refused(
            error: AppError,
            content: SavedPost,
        ): Step {
            if (SentPost.mayHaveArrived(error)) return Step.Again
            if (error.status == 429 && rest(error)) return Step.Again
            if (PublishProblem.isLostUpload(error, content.card) && !uploadedAgain) {
                uploadedAgain = true
                shelf.update(id) { it.copy(content = it.content.copy(card = it.content.card.withoutUpload()), status = Status.Queued) }
                return Step.Again
            }
            return failed(PublishProblem.of(error, content.card, isQuote = content.quote != null))
        }

        private suspend fun uploadRefused(error: AppError): Step {
            if (error.status == 429 && rest(error)) return Step.Again
            val problem = PublishProblem.ofUpload(error)
            return if (problem == PublishProblem.Offline) Step.Later else failed(problem)
        }

        /** Each further attempt counts too, so there are only a few. */
        private suspend fun rest(error: AppError): Boolean {
            if (waits++ >= MOST_WAITS) return false
            shelf.update(id) { it.copy(status = Status.Queued) }
            delay((error.retryAfter ?: DEFAULT_WAIT).coerceIn(1.seconds, LONGEST_WAIT))
            return true
        }

        /** The answer got lost. Looks for the post, and sends it again only when it surely never arrived. */
        private suspend fun settle(
            content: SavedPost,
            since: Instant,
        ): Step {
            sending.value = Sending(id)
            val sent = SentPost(me, content, since)
            var looks = 0
            while (true) {
                when (val answer = posts.byUser(me).load(null)) {
                    is AppResult.Failure -> return Step.Later
                    is AppResult.Success -> {
                        // Rows of the last visit say nothing about a post that was sent since.
                        if (answer.value.savedBecause != null) return Step.Later
                        sent.find(answer.value.items)?.let {
                            posts.announce(PostChange.Arrived(it))
                            return posted(it, content)
                        }
                    }
                }
                looks++
                val left: Duration = SETTLED - (now() - since)
                if (looks > 1 && left <= Duration.ZERO) break
                // The post may still be on its way into the lists.
                delay(if (looks == 1) SECOND_LOOK else left.coerceAtLeast(500.milliseconds))
            }
            if (sentAgain) return failed(PublishProblem.Other)
            sentAgain = true
            shelf.update(id) { it.copy(status = Status.Queued) }
            return Step.Again
        }

        private suspend fun posted(
            post: Post,
            content: SavedPost,
        ): Step {
            shelf.remove(id)
            newsFlow.tryEmit(OutboxNews.Posted(post, isQuote = content.quote != null))
            return Step.Over
        }

        private suspend fun failed(problem: PublishProblem): Step {
            shelf.update(id) { it.copy(status = Status.Failed(problem.name)) }
            newsFlow.tryEmit(OutboxNews.Failed(id, problem))
            return Step.Over
        }
    }

    private enum class Step { Again, Later, Over }

    private companion object {
        val SECOND_LOOK = 2.seconds

        /** After this time a post that is not in the lists was never made. */
        val SETTLED = 20.seconds
        val DEFAULT_WAIT = 10.seconds
        val LONGEST_WAIT = 60.seconds
        const val MOST_WAITS = 2

        fun SavedCard?.withoutUpload(): SavedCard? = if (this is SavedCard.Picture) copy(upload = null) else this
    }
}

/** Why it was not sent, for an entry that needs the person. */
val Saved<*>.problem: PublishProblem?
    get() =
        (status as? Status.Failed)?.let { failed ->
            PublishProblem.entries.firstOrNull { it.name == failed.problem }
                ?: PublishProblem.Other
        }
