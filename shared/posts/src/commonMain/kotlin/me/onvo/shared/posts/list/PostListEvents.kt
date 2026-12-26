package me.onvo.shared.posts.list

import androidx.compose.runtime.Immutable
import me.onvo.domain.posts.Post

/** What a list of posts asks its view model for. [PostListModel.events] has the answers. */
@Immutable
class PostListEvents(
    /** A row came on screen. */
    val onShown: (Post) -> Unit = {},
    /** The first page failed. */
    val onRetry: () -> Unit = {},
    /** A later page failed. */
    val onRetryMore: () -> Unit = {},
)
