package me.onvo.feature.compose.outbox

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.onvo.domain.session.SessionStore
import me.onvo.domain.session.member
import me.onvo.domain.stories.StoryProblem
import me.onvo.feature.compose.logic.PublishProblem
import me.onvo.feature.compose.logic.SavedPost
import me.onvo.feature.compose.store.Shelf
import me.onvo.feature.compose.store.Status
import me.onvo.feature.compose.store.isInLine
import me.onvo.feature.compose.story.SavedStory
import me.onvo.feature.compose.story.StoryProblems
import me.onvo.mvi.MviViewModel
import me.onvo.navigation.Handover

/** What stands above the tabs while something is on its way. */
@Immutable
sealed interface OutboxState {
    data object Quiet : OutboxState

    /** @property share from 0 to 1 while a picture goes up. */
    data class Sending(
        val share: Float?,
    ) : OutboxState

    /** No connection. It goes out by itself later. */
    data class Waiting(
        val count: Int,
    ) : OutboxState

    data class PostFailed(
        val id: String,
        val problem: PublishProblem,
    ) : OutboxState

    data class StoryFailed(
        val id: String,
        val problem: StoryProblem,
    ) : OutboxState
}

sealed interface OutboxIntent {
    data object Retry : OutboxIntent

    /** Opens the composer with it. */
    data object Edit : OutboxIntent
}

sealed interface OutboxEffect {
    data class Posted(
        val postId: String?,
        val isQuote: Boolean,
    ) : OutboxEffect

    data object StoryShared : OutboxEffect

    data object OpenPost : OutboxEffect

    data object OpenStory : OutboxEffect
}

/** Lives as long as the app is on screen, and starts what was left over from the last time. */
class OutboxStatusViewModel(
    posts: Shelf<SavedPost>,
    stories: Shelf<SavedStory>,
    private val postOutbox: PostOutbox,
    private val storyOutbox: StoryOutbox,
    session: SessionStore,
    private val reopenedPost: Handover<String>,
    private val reopenedStory: Handover<String>,
) : MviViewModel<OutboxState, OutboxIntent, OutboxEffect>(OutboxState.Quiet) {
    init {
        viewModelScope.launch {
            session.state.map { it.member?.id }.distinctUntilChanged().collect { me ->
                if (me == null) return@collect
                posts.open(me)
                stories.open(me)
                if (posts.entries.value.any { it.isInLine }) postOutbox.wake()
                if (stories.entries.value.any { it.isInLine }) storyOutbox.wake()
            }
        }
        viewModelScope.launch {
            combine(posts.entries, stories.entries, postOutbox.current) { waitingPosts, waitingStories, current ->
                val failedPost = waitingPosts.firstOrNull { it.problem != null }
                val failedStory = waitingStories.firstOrNull { it.status is Status.Failed }
                val inLine = waitingPosts.count { it.isInLine }
                when {
                    current != null -> OutboxState.Sending(current.upload)
                    failedPost != null -> OutboxState.PostFailed(failedPost.id, failedPost.problem ?: PublishProblem.Other)
                    failedStory != null ->
                        OutboxState.StoryFailed(failedStory.id, StoryProblems.read((failedStory.status as Status.Failed).problem))
                    inLine > 0 -> OutboxState.Waiting(inLine)
                    else -> OutboxState.Quiet
                }
            }.collect { next -> update { next } }
        }
        viewModelScope.launch {
            postOutbox.news.collect { if (it is OutboxNews.Posted) send(OutboxEffect.Posted(it.post.postId, it.isQuote)) }
        }
        viewModelScope.launch {
            storyOutbox.news.collect { if (it is StoryNews.Published) send(OutboxEffect.StoryShared) }
        }
    }

    override fun onIntent(intent: OutboxIntent) {
        when (val now = state.value) {
            is OutboxState.PostFailed ->
                if (intent == OutboxIntent.Retry) {
                    postOutbox.retry(now.id)
                } else {
                    reopenedPost.put(now.id)
                    send(OutboxEffect.OpenPost)
                }
            is OutboxState.StoryFailed ->
                if (intent == OutboxIntent.Retry) {
                    storyOutbox.retry(now.id)
                } else {
                    reopenedStory.put(now.id)
                    send(OutboxEffect.OpenStory)
                }
            is OutboxState.Waiting -> postOutbox.wake()
            OutboxState.Quiet, is OutboxState.Sending -> Unit
        }
    }
}
