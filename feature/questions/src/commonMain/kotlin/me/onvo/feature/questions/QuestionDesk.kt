package me.onvo.feature.questions

import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.error.isOffline
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.posts.PostChange
import me.onvo.domain.posts.PostMedia
import me.onvo.domain.posts.PostsRepository
import me.onvo.domain.questions.QuestionsRepository
import me.onvo.navigation.PublicAddress
import me.onvo.navigation.ShareItem
import me.onvo.shared.people.toSharePerson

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
    private val posts: PostsRepository? = null,
    private val address: PublicAddress? = null,
) {
    /**
     * After publishing an answer, fetches the created post in a scope that outlives the question page,
     * waits at least 450ms for the answer sheet to finish dismissing, then presents the share sheet
     * (or falls back to a toast offering to view the post).
     */
    fun afterAnswerPublished(
        postId: String,
        onShare: (ShareItem) -> Unit,
        onFallback: () -> Unit,
    ) {
        scope.launch {
            val started = TimeSource.Monotonic.markNow()
            val stored = posts?.let { (it.load(postId) as? AppResult.Success)?.value }
            if (stored != null) posts?.announce(PostChange.Arrived(stored))
            val remainingMs = 450L - started.elapsedNow().inWholeMilliseconds
            if (remainingMs > 0L) delay(remainingMs)
            val author = stored?.author
            val postUrl = stored?.postId?.takeIf { it.isNotBlank() }?.let { address?.post(it) }
            val picture =
                when (val media = stored?.media) {
                    is PostMedia.Image -> media.url.takeIf { it.isNotBlank() }
                    is PostMedia.Drawing -> media.url.takeIf { it.isNotBlank() }
                    is PostMedia.Game -> media.ref.image
                    is PostMedia.Movie -> media.poster ?: media.backdrop
                    is PostMedia.Song -> media.artwork
                    else -> null
                }
            if (stored != null && author != null && postUrl != null) {
                onShare(
                    ShareItem(
                        kind = ShareItem.Kind.Post,
                        author = author.toSharePerson(),
                        url = postUrl,
                        text = stored.body,
                        question = stored.question?.body,
                        picture = picture,
                    ),
                )
            } else {
                onFallback()
            }
        }
    }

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
