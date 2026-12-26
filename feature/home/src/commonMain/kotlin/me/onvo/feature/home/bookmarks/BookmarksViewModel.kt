package me.onvo.feature.home.bookmarks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import me.onvo.domain.posts.EngagementRepository
import me.onvo.domain.posts.PostsRepository
import me.onvo.shared.posts.PostPlace
import me.onvo.shared.posts.list.PostListModel

/**
 * Saved posts and replies, the newest first. A bookmark that is taken off here keeps its row until
 * the next visit, so that a slip of the finger can be undone.
 */
class BookmarksViewModel(
    posts: PostsRepository,
    engagement: EngagementRepository,
) : ViewModel() {
    val list = PostListModel(viewModelScope, PostPlace.Bookmarks, posts.bookmarks(), posts, engagement)

    init {
        list.load()
    }
}
