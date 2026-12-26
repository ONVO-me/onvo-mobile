package me.onvo.shared.posts.list

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import me.onvo.core.paging.PageSource
import me.onvo.core.paging.PagedPhase
import me.onvo.core.paging.PagedState
import me.onvo.domain.posts.EngagementRepository
import me.onvo.domain.posts.FeedVisits
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostChange
import me.onvo.domain.posts.PostList
import me.onvo.domain.posts.PostsRepository
import me.onvo.shared.posts.PostPlace

/**
 * The posts of one screen, for its view model. It follows every change made elsewhere in the app
 * and knows what [place] does with new and with hidden posts.
 *
 * ```kotlin
 * private val posts = PostListModel(viewModelScope, PostPlace.Bookmarks, repository.bookmarks(), repository, engagement)
 * val state = posts.state
 * init { posts.load() }
 * ```
 */
class PostListModel(
    scope: CoroutineScope,
    val place: PostPlace,
    source: PageSource<Post>,
    posts: PostsRepository,
    engagement: EngagementRepository,
) {
    private val list = PostList(scope, source, posts, engagement)
    private var hidden = HiddenPosts()

    val state: StateFlow<PagedState<Post>> = list.state

    /** What the person really looks at. Null where nothing learns from it. */
    val visits: FeedVisits? = if (place.reportsVisits) FeedVisits(engagement) else null

    /** For [PostList] and [postItems]. */
    val events = PostListEvents(onShown = ::loadMore, onRetry = { load() }, onRetryMore = { loadMore() })

    init {
        // Undispatched, so that nothing announced right after the creation is missed.
        scope.launch(start = CoroutineStart.UNDISPATCHED) { posts.changes.collect(::follow) }
    }

    /** Loads the first page once. Safe to call on every appearance. */
    fun load(): Job = list.load()

    fun refresh(): Job = if (state.value.phase == PagedPhase.Loaded) list.refresh() else list.load()

    /** Shows other posts in the same place, such as another topic or a new ranking. */
    fun change(source: PageSource<Post>): Job {
        hidden = HiddenPosts()
        return list.change(source)
    }

    /** Call when a row appears. */
    fun loadMore(after: Post) = list.loadMore(after)

    /** Tries the page that failed again. */
    fun loadMore(): Job = list.loadMore()

    private fun follow(change: PostChange) {
        when (change) {
            is PostChange.Hidden -> if (place.removesHidden) hide(change.postId)
            is PostChange.Shown -> show(change.postId)
            is PostChange.Arrived -> add(change.post)
            else -> Unit
        }
    }

    private fun hide(postId: String) {
        hidden = hidden.hiding(postId, state.value.items)
        list.removePost(postId)
    }

    private fun show(postId: String) {
        for (row in hidden.rowsOf(postId)) list.insert(row.post, row.indexIn(state.value.items))
        hidden = hidden.without(postId)
    }

    /** The own new post goes on top of "For you" and of the own profile. */
    private fun add(post: Post) {
        if (state.value.phase != PagedPhase.Loaded || post.isComment) return
        val belongsHere = place == PostPlace.Home || (place is PostPlace.Profile && place.userId == post.author?.id)
        if (belongsHere) list.insert(post)
    }
}

/** Rows that were hidden, with the row that stood above each of them, for "Undo". */
internal class HiddenPosts(
    private val rows: Map<String, List<Row>> = emptyMap(),
) {
    class Row(
        val post: Post,
        private val above: String?,
    ) {
        fun indexIn(items: List<Post>): Int = above?.let { id -> items.indexOfFirst { it.id == id } }?.takeIf { it >= 0 }?.plus(1) ?: 0
    }

    fun hiding(
        postId: String,
        items: List<Post>,
    ): HiddenPosts {
        val found =
            items
                .withIndex()
                .filter { it.value.postId == postId }
                .map { (index, post) -> Row(post, items.getOrNull(index - 1)?.id) }
        return HiddenPosts(rows + (postId to rows[postId].orEmpty() + found))
    }

    fun rowsOf(postId: String): List<Row> = rows[postId].orEmpty()

    fun without(postId: String) = HiddenPosts(rows - postId)
}
