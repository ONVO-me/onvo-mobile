package me.onvo.data.posts

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import me.onvo.domain.posts.PostChange

/** Where every part of the app tells what happened to a post. */
class PostNews {
    private val flow = MutableSharedFlow<PostChange>(extraBufferCapacity = 256, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val changes: SharedFlow<PostChange> = flow.asSharedFlow()

    fun tell(change: PostChange) {
        flow.tryEmit(change)
    }
}
