package me.onvo.domain.posts

import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import me.onvo.core.paging.PageSource
import me.onvo.core.paging.PagedList
import me.onvo.core.paging.PagedState

/**
 * A list of posts on a screen. It follows every like, save and repost, every edit and every
 * removal, also those made on other screens.
 *
 *     private val list = PostList(viewModelScope, posts.home(), posts, engagement)
 *
 * @param onChange hears about changes before the list applies them. Return true when the screen has
 * dealt with one itself, for example when a feed puts an own new post at its top.
 */
class PostList(
    scope: CoroutineScope,
    source: PageSource<Post>,
    posts: PostsRepository,
    engagement: EngagementRepository,
    private val onChange: PostList.(PostChange) -> Boolean = { false },
) {
    private val list = PagedList(scope, source) { it.id }

    val state: StateFlow<PagedState<Post>> =
        combine(list.state, engagement.engagements) { state, mine -> state.drawnWith(mine) }
            .stateIn(scope, SharingStarted.Eagerly, list.state.value.drawnWith(engagement.engagements.value))

    init {
        // Undispatched, so that nothing announced right after the creation is missed.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            posts.changes.collect { if (!onChange(it)) apply(it) }
        }
    }

    fun load(): Job = list.load()

    fun refresh(): Job = list.refresh()

    fun change(source: PageSource<Post>): Job = list.change(source)

    /** Call when a row appears. */
    fun loadMore(after: Post) {
        // The row on screen may be a copy, and the list knows its own.
        list.items.firstOrNull { it.id == after.id }?.let(list::loadMore)
    }

    fun loadMore(): Job = list.loadMore()

    fun insert(
        post: Post,
        index: Int = 0,
    ) = list.insert(post, index)

    fun remove(messageId: String) = list.remove(messageId)

    /** Brings the rows up to date. New posts are not added: only the screen knows where they belong. */
    fun apply(change: PostChange) {
        for (row in list.items) {
            val next = row.after(change)
            when {
                next == null -> list.remove(row.id)
                next != row -> list.replace(next)
            }
        }
    }

    /** For feeds, which hide what this person is not interested in. */
    fun removePost(postId: String) {
        list.items.filter { it.postId == postId }.forEach { list.remove(it.id) }
    }
}

private fun PagedState<Post>.drawnWith(engagements: Engagements): PagedState<Post> {
    val drawn = items.map(engagements::applyTo)
    val isSame = drawn.indices.all { drawn[it] === items[it] }
    return if (isSame) this else copy(items = drawn.toImmutableList())
}
