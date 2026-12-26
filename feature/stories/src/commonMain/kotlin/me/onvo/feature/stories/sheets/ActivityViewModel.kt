package me.onvo.feature.stories.sheets

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.launch
import me.onvo.core.state.LoadState
import me.onvo.core.state.begin
import me.onvo.core.state.finish
import me.onvo.core.state.value
import me.onvo.domain.stories.StoriesRepository
import me.onvo.domain.stories.Story
import me.onvo.domain.stories.StoryViewer
import me.onvo.mvi.MviViewModel

/** Who saw and who liked the own story. */
@Immutable
data class ActivityState(
    val story: Story? = null,
    val showsLikes: Boolean = false,
    val viewers: LoadState<ImmutableList<StoryViewer>> = LoadState.Idle,
    val likers: LoadState<ImmutableList<StoryViewer>> = LoadState.Idle,
) {
    val shown: LoadState<ImmutableList<StoryViewer>> get() = if (showsLikes) likers else viewers

    /** Somebody may have looked since the story was loaded. The number is never smaller than the list. */
    val viewerCount: Int get() = maxOf(story?.views ?: 0, viewers.value?.size ?: 0)
    val likeCount: Int get() = maxOf(story?.likes ?: 0, likers.value?.size ?: 0)
    val count: Int get() = if (showsLikes) likeCount else viewerCount

    /** The server sends no more than this. */
    val most: Int get() = if (showsLikes) 100 else 500

    /** People can look without being listed, so a list can be shorter than the number. */
    val hidesSomebody: Boolean get() = shown.value?.let { it.size < minOf(count, most) } == true
    val isCut: Boolean get() = (shown.value?.size ?: 0) >= most
}

sealed interface ActivityIntent {
    data class Choose(
        val showsLikes: Boolean,
    ) : ActivityIntent

    /** Also every few seconds while the sheet is open. */
    data object Load : ActivityIntent
}

class ActivityViewModel(
    private val storyId: String,
    private val stories: StoriesRepository,
) : MviViewModel<ActivityState, ActivityIntent, Nothing>(ActivityState(stories.peek(storyId))) {
    init {
        viewModelScope.launch { stories.observe(storyId).collect { story -> if (story != null) update { copy(story = story) } } }
    }

    override fun onIntent(intent: ActivityIntent) {
        if (intent is ActivityIntent.Choose) update { copy(showsLikes = intent.showsLikes) }
        load(state.value.showsLikes)
    }

    private fun load(likes: Boolean) {
        update { if (likes) copy(likers = likers.begin()) else copy(viewers = viewers.begin()) }
        viewModelScope.launch {
            val answer = if (likes) stories.likers(storyId) else stories.viewers(storyId)
            update { if (likes) copy(likers = likers.finish(answer)) else copy(viewers = viewers.finish(answer)) }
        }
    }
}
