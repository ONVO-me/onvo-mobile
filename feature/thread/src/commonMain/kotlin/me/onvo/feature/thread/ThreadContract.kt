package me.onvo.feature.thread

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import me.onvo.core.error.AppError
import me.onvo.domain.people.Author
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostDraft
import me.onvo.domain.posts.PostThread

@Immutable
data class ThreadState(
    /** Null for a guest, who reads only. */
    val me: Author? = null,
    val thread: PostThread? = null,
    val phase: ThreadPhase = ThreadPhase.Loading,
    /** The replies are loaded, and not only the post that was known from a list. */
    val hasReplies: Boolean = false,
    val rows: ImmutableList<ReplyLine> = persistentListOf(),
    /** Loaded replies that wait behind "Show more". */
    val hidden: Int = 0,
    val hasMore: Boolean = false,
    val isLoadingMore: Boolean = false,
    val moreFailed: Boolean = false,
    val isRefreshing: Boolean = false,
    val sort: ReplySort = ReplySort.Oldest,
    /** The first of the replies that came while somebody was reading further up. */
    val firstNew: String? = null,
    val writing: ReplyWriting = ReplyWriting(),
) {
    val post: Post? get() = thread?.post
    val replyCount: Int get() = thread?.replies?.size ?: 0
    val canSend: Boolean get() = thread != null && writing.isReady
}

sealed interface ThreadPhase {
    data object Loading : ThreadPhase

    data object Loaded : ThreadPhase

    /** Deleted, or not for this person. */
    data object Unavailable : ThreadPhase

    data class Failed(
        val error: AppError,
    ) : ThreadPhase
}

/** The order of the answers to the post. What stands below an answer is always read from the oldest on. */
enum class ReplySort(
    val key: String,
) {
    Oldest("posts.sort.oldest"),
    Newest("posts.sort.newest"),
    Top("posts.sort.top"),
}

/** The unsent reply: its text, whom it answers, and under which name. */
@Immutable
data class ReplyWriting(
    val text: String = "",
    /** Null for the post itself. */
    val target: Post? = null,
    /** Every visit starts with the own name. */
    val isAnonymous: Boolean = false,
    /** Grows when the text changes without anybody typing, so that the field takes it over. */
    val revision: Int = 0,
) {
    val left: Int get() = PostDraft.MAX_LENGTH - text.trim().length
    val isReady: Boolean get() = text.isNotBlank() && left >= 0
}

sealed interface ThreadIntent {
    /** The page came on screen, the first time or again. */
    data class Appeared(
        val isAtEnd: Boolean,
    ) : ThreadIntent

    data object Left : ThreadIntent

    data object Refresh : ThreadIntent

    data object LoadMore : ThreadIntent

    data object ShowMore : ThreadIntent

    /** Opens or closes the replies below an answer. */
    data class Turn(
        val id: String,
    ) : ThreadIntent

    data class Sort(
        val sort: ReplySort,
    ) : ThreadIntent

    data object SawNew : ThreadIntent

    data class Write(
        val text: String,
    ) : ThreadIntent

    /** Null answers the post itself. */
    data class Answer(
        val reply: Post?,
    ) : ThreadIntent

    data object SwitchIdentity : ThreadIntent

    data object Send : ThreadIntent

    data class Retry(
        val id: String,
    ) : ThreadIntent

    /** The text of a reply that is not sent after all returns to the field. */
    data class TakeBack(
        val id: String,
    ) : ThreadIntent
}

sealed interface ThreadEffect {
    /** @property highlights tints the row for a moment. */
    data class ScrollTo(
        val rowId: String,
        val highlights: Boolean = false,
    ) : ThreadEffect

    data object OpenKeyboard : ThreadEffect

    data object Sent : ThreadEffect

    /** The post is gone or was hidden from here. */
    data object Close : ThreadEffect

    /** What is on screen stays, so somebody has to say that it is old. */
    data class RefreshFailed(
        val error: AppError,
    ) : ThreadEffect
}
