package me.onvo.shared.posts.list

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import me.onvo.domain.posts.FeedVisits

/**
 * Tells [visits] which posts of a list are really on screen.
 *
 * @param isWatched false while something lies over the posts, such as a sheet or another feed. The
 * app in the background and another screen are noticed here.
 */
@Composable
fun TrackPostVisits(
    visits: FeedVisits?,
    list: LazyListState,
    isWatched: Boolean = true,
) {
    if (visits == null) return
    LifecycleResumeEffect(visits, isWatched) {
        visits.isWatched = isWatched
        onPauseOrDispose { visits.isWatched = false }
    }
    LaunchedEffect(visits, list) {
        snapshotFlow { list.layoutInfo }.conflate().collect { layout ->
            val screen = layout.viewportEndOffset - layout.afterContentPadding
            visits.show(
                layout.visibleItemsInfo.mapNotNullTo(hashSetOf()) { row ->
                    PostRow.messageId(row.key)?.takeIf { FeedVisits.isSeen(row.offset, row.size, screen) }
                },
            )
            // A few looks a second are enough, and the frames of a fling stay free.
            delay(150)
        }
    }
}
