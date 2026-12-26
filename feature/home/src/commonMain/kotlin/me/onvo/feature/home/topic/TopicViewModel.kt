package me.onvo.feature.home.topic

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.paging.PageSource
import me.onvo.core.paging.PagedState
import me.onvo.domain.posts.Category
import me.onvo.domain.posts.EngagementRepository
import me.onvo.domain.posts.Post
import me.onvo.domain.posts.PostsRepository
import me.onvo.mvi.MviViewModel
import me.onvo.shared.posts.PostPlace
import me.onvo.shared.posts.list.PostListModel

@Immutable
data class TopicState(
    /** Null for an address that names no topic of ours. */
    val topic: Category? = null,
    /** The ones to choose from. A link can lead to one that the app does not offer, which then comes first. */
    val topics: ImmutableList<Category> = persistentListOf(),
    val posts: PagedState<Post> = PagedState(),
    /** The posts on screen are still those of the topic before. */
    val isChanging: Boolean = false,
    val isRefreshing: Boolean = false,
)

sealed interface TopicIntent {
    data class Choose(
        val topic: Category,
    ) : TopicIntent

    data object Refresh : TopicIntent
}

sealed interface TopicEffect {
    data object ScrollToTop : TopicEffect

    data class RefreshFailed(
        val error: AppError,
    ) : TopicEffect
}

/** The newest posts about one topic. The chips change the page in place, so the way back stays one step long. */
class TopicViewModel(
    slug: String,
    private val posts: PostsRepository,
    engagement: EngagementRepository,
) : MviViewModel<TopicState, TopicIntent, TopicEffect>(opening(Category.of(slug.lowercase()))) {
    val list =
        PostListModel(
            viewModelScope,
            PostPlace.Topic,
            state.value.topic?.let(posts::category) ?: PageSource.fixed(emptyList()),
            posts,
            engagement,
        )

    init {
        list.state.onEach { update { copy(posts = it) } }.launchIn(viewModelScope)
        list.load()
    }

    override fun onIntent(intent: TopicIntent) {
        when (intent) {
            is TopicIntent.Choose -> choose(intent.topic)
            TopicIntent.Refresh -> refresh()
        }
    }

    private fun choose(topic: Category) {
        if (topic == state.value.topic) return
        update { copy(topic = topic, isChanging = true) }
        send(TopicEffect.ScrollToTop)
        viewModelScope.launch {
            list.change(posts.category(topic)).join()
            // A slower answer to an earlier tap says nothing about this one.
            if (state.value.topic == topic) update { copy(isChanging = false) }
        }
    }

    private fun refresh() {
        if (state.value.topic == null || state.value.isRefreshing) return
        update { copy(isRefreshing = true) }
        viewModelScope.launch {
            list.refresh().join()
            update { copy(isRefreshing = false) }
            list.state.value.refreshError
                ?.let { send(TopicEffect.RefreshFailed(it)) }
        }
    }

    private companion object {
        fun opening(topic: Category?): TopicState {
            val offered = Category.featured
            val topics = if (topic == null || topic in offered) offered else listOf(topic) + offered
            return TopicState(topic, topics.toImmutableList())
        }
    }
}
