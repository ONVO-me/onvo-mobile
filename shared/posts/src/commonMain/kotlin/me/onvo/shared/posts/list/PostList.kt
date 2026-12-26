package me.onvo.shared.posts.list

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import me.onvo.core.paging.PagedState
import me.onvo.domain.posts.FeedVisits
import me.onvo.domain.posts.Post
import me.onvo.shared.posts.desk.PostDesk
import me.onvo.shared.posts.desk.PostDeskState

/**
 * A page of posts, with the sheets that its cards open. Pull to refresh belongs to the page around it.
 *
 * ```kotlin
 * PostList(state.posts, viewModel.events) { EmptyState(…) }
 * ```
 *
 * @param header rows above the posts.
 * @param visits learns what the person really looks at, see [PostListModel.visits].
 * @param isWatched false while this list is not the one on screen.
 */
@Composable
fun PostList(
    state: PagedState<Post>,
    events: PostListEvents,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(),
    visits: FeedVisits? = null,
    isWatched: Boolean = true,
    header: LazyListScope.() -> Unit = {},
    extra: Map<Int, @Composable LazyItemScope.() -> Unit> = emptyMap(),
    empty: @Composable () -> Unit = { NoPosts() },
) {
    val desk = remember { PostDeskState() }
    PostDesk(desk) {
        LazyColumn(modifier.fillMaxSize(), listState, contentPadding) {
            header()
            postItems(state, events, extra, empty)
        }
        TrackPostVisits(visits, listState, isWatched && !desk.isBusy)
    }
}
