package me.onvo.feature.extras.comments

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import me.onvo.core.paging.PageSource
import me.onvo.domain.posts.EngagementRepository
import me.onvo.domain.posts.PostsRepository
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import me.onvo.shared.posts.PostPlace
import me.onvo.shared.posts.list.PostListModel

/** What this person wrote below posts, the newest first. */
class MyCommentsViewModel(
    posts: PostsRepository,
    engagement: EngagementRepository,
    session: SessionStore,
) : ViewModel() {
    /** After a cold start the page can be there before the account is known. */
    private val own =
        PageSource { cursor ->
            val me = session.state.filterIsInstance<SessionState.Member>().first()
            posts.comments(me.id).load(cursor)
        }

    val list = PostListModel(viewModelScope, PostPlace.MyComments, own, posts, engagement)

    init {
        list.load()
    }
}
