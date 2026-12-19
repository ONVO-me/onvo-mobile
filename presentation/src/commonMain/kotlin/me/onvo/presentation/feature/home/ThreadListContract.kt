package me.onvo.presentation.feature.home

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import me.onvo.core.ui.UiText
import me.onvo.domain.feature.feed.Post

/** Source backing the shared [ThreadListViewModel] / `ThreadFeed` composable. */
sealed interface ThreadListSource {
    data object Bookmarks : ThreadListSource

    data class Category(
        val slug: String,
    ) : ThreadListSource
}

interface ThreadListContract {
    data class State(
        val source: ThreadListSource? = null,
        val isLoading: Boolean = false,
        val isRefreshing: Boolean = false,
        val isLoadingMore: Boolean = false,
        val posts: ImmutableList<Post> = persistentListOf(),
        val hasMore: Boolean = false,
        val error: UiText? = null,
        val loadMoreError: UiText? = null,
        val hasLoadedOnce: Boolean = false,
    )

    sealed interface Intent {
        data class Load(
            val source: ThreadListSource,
        ) : Intent

        data object Refresh : Intent

        data object LoadMore : Intent

        data object RetryLoadMore : Intent

        data class LikeToggled(
            val postId: String,
        ) : Intent

        data class BookmarkToggled(
            val postId: String,
        ) : Intent

        data class RepostToggled(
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
    }

    sealed interface Effect {
        data class ShowError(
            val message: UiText,
        ) : Effect
    }
}
