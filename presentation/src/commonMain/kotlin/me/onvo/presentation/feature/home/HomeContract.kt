package me.onvo.presentation.feature.home

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import me.onvo.core.ui.UiText
import me.onvo.domain.feature.feed.Post

interface HomeContract {
    data class State(
        val isLoading: Boolean = false,
        val isRefreshing: Boolean = false,
        val isLoadingMore: Boolean = false,
        val posts: ImmutableList<Post> = persistentListOf(),
        val hasMore: Boolean = false,
        val error: UiText? = null,
        val loadMoreError: UiText? = null,
        val isTrending: Boolean = false,
        val usingExplore: Boolean = false,
        val hasLoadedOnce: Boolean = false,
    )

    sealed interface Intent {
        data class VisiblePosts(
            val ids: Set<String>,
        ) : Intent

        /** Records that a feed card entered the viewport (batches seen/impression at 8). */
        data class CardAppeared(
            val postId: String,
        ) : Intent

        /** Flushes any buffered seen/impression post IDs (called on screen leave/dispose). */
        data object FlushSeen : Intent

        data object Refresh : Intent

        data object LoadMore : Intent

        /** Explicitly retries a failed pagination page without losing cursor position. */
        data object RetryLoadMore : Intent

        data class PostClicked(
            val postId: String,
            val messageId: String? = null,
        ) : Intent

        data class AuthorClicked(
            val userId: String,
        ) : Intent

        data class LikeToggled(
            val postId: String,
        ) : Intent

        data class BookmarkToggled(
            val postId: String,
        ) : Intent

        data class RepostToggled(
            val postId: String,
        ) : Intent

        data class ShareClicked(
            val postId: String,
        ) : Intent

        data class PostDeleted(
            val postId: String,
        ) : Intent

        data class PostUpdated(
            val post: Post,
        ) : Intent

        data class AuthorMuted(
            val authorId: String,
        ) : Intent

        data class ReplyAdded(
            val postId: String,
        ) : Intent

        data object ComposeClicked : Intent
    }

    sealed interface Effect {
        data class NavigateToPostDetails(
            val postId: String,
            val messageId: String? = null,
        ) : Effect

        data class NavigateToProfile(
            val userId: String,
        ) : Effect

        data object NavigateToCompose : Effect

        data class ShowShareSheet(
            val postId: String,
        ) : Effect

        data class ShowError(
            val message: UiText,
        ) : Effect
    }
}
