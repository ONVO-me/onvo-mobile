package me.onvo.feature.home.feed

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.PersistentSet
import kotlinx.collections.immutable.persistentSetOf
import me.onvo.core.error.AppError
import me.onvo.core.paging.PagedState
import me.onvo.domain.people.Author
import me.onvo.domain.posts.Post
import me.onvo.navigation.AppLink.HomeFeed
import me.onvo.shared.people.list.SuggestedPeople

@Immutable
data class HomeState(
    /** Null for a guest, who sees the newest public posts. */
    val me: Author? = null,
    val feed: HomeFeed = HomeFeed.ForYou,
    val forYou: PagedState<Post> = PagedState(),
    val following: PagedState<Post> = PagedState(),
    val latest: PagedState<Post> = PagedState(),
    /** A pull or a tap on the tab is under way. */
    val renewing: PersistentSet<HomeFeed> = persistentSetOf(),
    /** Newer posts are ready. They wait until the reader wants them. */
    val newPosts: PersistentSet<HomeFeed> = persistentSetOf(),
    val suggested: SuggestedPeople? = null,
) {
    val isMember: Boolean get() = me != null

    fun posts(feed: HomeFeed): PagedState<Post> = if (feed == HomeFeed.ForYou) forYou else following
}

sealed interface HomeIntent {
    /** A feed came on screen, the first time or again. */
    data class Show(
        val feed: HomeFeed,
    ) : HomeIntent

    data class Refresh(
        val feed: HomeFeed,
    ) : HomeIntent

    data class ShowNewPosts(
        val feed: HomeFeed,
    ) : HomeIntent

    /** The start of a feed is on screen, so new posts may come in without moving anything. */
    data class AtTop(
        val feed: HomeFeed,
        val isAtTop: Boolean,
    ) : HomeIntent

    /** @param reached the last post that was on screen, so that newer ones can be told from known ones. */
    data class AppLeft(
        val reached: String? = null,
    ) : HomeIntent

    data object AppCameBack : HomeIntent
}

sealed interface HomeEffect {
    data class ScrollToTop(
        val feed: HomeFeed,
    ) : HomeEffect

    /** The rows stay when a refresh fails, so somebody has to say it. */
    data class RefreshFailed(
        val error: AppError,
    ) : HomeEffect
}
