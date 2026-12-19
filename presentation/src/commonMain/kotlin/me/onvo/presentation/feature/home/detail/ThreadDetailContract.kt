package me.onvo.presentation.feature.home.detail

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import me.onvo.core.ui.UiText
import me.onvo.domain.feature.feed.Post
import me.onvo.domain.feature.feed.PostThread

sealed interface ThreadLoadState {
    data object Loading : ThreadLoadState

    data object Loaded : ThreadLoadState

    /** HTTP 404 or 403 — thread deleted, private, or inaccessible. */
    data object Gone : ThreadLoadState

    data class Failed(
        val message: UiText,
    ) : ThreadLoadState
}

/**
 * Optimistic reply rendered immediately while in flight (dimmed at 0.45 opacity),
 * switching to an inline error + Retry/Cancel row on failure.
 */
data class PendingReply(
    val id: String,
    val body: String,
    val parentMessageId: String?,
    val isAnonymous: Boolean = false,
    val failed: Boolean = false,
)

/** A flattened reply tree node (confirmed or optimistic pending) with nesting depth capped at 2. */
sealed interface ReplyEntry {
    val id: String
    val depth: Int
    val isPending: Boolean

    data class Confirmed(
        val post: Post,
        override val depth: Int,
    ) : ReplyEntry {
        override val id: String = "r-${post.id}"
        override val isPending: Boolean = false
    }

    data class Pending(
        val pending: PendingReply,
        override val depth: Int,
    ) : ReplyEntry {
        override val id: String = "p-${pending.id}"
        override val isPending: Boolean = true
    }
}

/** Snapshot of the signed-in viewer used for ownership checks and pending reply previews. */
data class ThreadViewerIdentity(
    val userId: String? = null,
    val displayName: String? = null,
    val username: String? = null,
    val avatarUrl: String? = null,
    val guestAvatarUrl: String? = null,
)

interface ThreadDetailContract {
    data class State(
        val postId: String = "",
        val loadState: ThreadLoadState = ThreadLoadState.Loading,
        val isRefreshing: Boolean = false,
        val thread: PostThread? = null,
        val focusMessageId: String? = null,
        val sentMessageId: String? = null,
        val pending: ImmutableList<PendingReply> = persistentListOf(),
        val replyEntries: ImmutableList<ReplyEntry> = persistentListOf(),
        val replyingTo: Post? = null,
        val isAnonymousReply: Boolean = false,
        val isSending: Boolean = false,
        val viewer: ThreadViewerIdentity = ThreadViewerIdentity(),
    ) {
        val targetEntryId: String?
            get() {
                val targetId = sentMessageId ?: focusMessageId ?: return null
                val key = "r-$targetId"
                return key.takeIf { replyEntries.any { entry -> entry.id == key } }
            }

        val isOwnAnswer: Boolean
            get() {
                val answerAuthorId = thread?.root?.authorId ?: return false
                val viewerId = viewer.userId ?: return false
                return viewerId.isNotBlank() && answerAuthorId == viewerId
            }
    }

    sealed interface Intent {
        data class Load(
            val postId: String,
            val focusMessageId: String? = null,
            val force: Boolean = false,
        ) : Intent

        data object Refresh : Intent

        data object ToggleLike : Intent

        data object ToggleBookmark : Intent

        data object ToggleRepost : Intent

        data class SetReplyingTo(
            val post: Post?,
        ) : Intent

        data class SetAnonymousReply(
            val anonymous: Boolean,
        ) : Intent

        data class SendReply(
            val body: String,
        ) : Intent

        data class RetryPending(
            val pendingId: String,
        ) : Intent

        data class CancelPending(
            val pendingId: String,
        ) : Intent

        data class ApplyUpdatedPost(
            val post: Post,
        ) : Intent
    }

    sealed interface Effect {
        data class ShowError(
            val message: UiText,
        ) : Effect

        data object FocusComposer : Effect
    }
}
