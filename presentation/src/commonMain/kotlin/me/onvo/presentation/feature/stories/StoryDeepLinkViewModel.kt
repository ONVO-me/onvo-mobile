package me.onvo.presentation.feature.stories

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.feature.stories.Story
import me.onvo.domain.repository.StoriesRepository

/**
 * Loading state for a deep-linked story (from push notifications or `https://onvo.me/story/{id}`).
 *
 * Fixes iOS bug #18: a 404 / expired / deleted story transitions to [NotFound] so the UI shows
 * a clear localized error screen instead of silently dismissing.
 */
sealed interface StoryDeepLinkState {
    data object Loading : StoryDeepLinkState

    data class Ready(
        val story: Story,
    ) : StoryDeepLinkState

    data object NotFound : StoryDeepLinkState

    data class Failed(
        val error: AppError,
    ) : StoryDeepLinkState
}

class StoryDeepLinkViewModel(
    private val storiesRepository: StoriesRepository,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val _state = MutableStateFlow<StoryDeepLinkState>(StoryDeepLinkState.Loading)
    val state: StateFlow<StoryDeepLinkState> = _state.asStateFlow()

    private var loadJob: Job? = null

    fun load(storyId: String) {
        loadJob?.cancel()
        _state.value = StoryDeepLinkState.Loading
        loadJob = viewModelScope.launch {
            try {
                when (val result = withContext(dispatchers.io) { storiesRepository.fetchStory(storyId) }) {
                    is AppResult.Success -> {
                        val story = result.value
                        _state.value = if (story != null) {
                            StoryDeepLinkState.Ready(story)
                        } else {
                            StoryDeepLinkState.NotFound
                        }
                    }

                    is AppResult.Failure -> {
                        val err = result.error
                        _state.value = if (err.isNotFoundError()) {
                            StoryDeepLinkState.NotFound
                        } else {
                            StoryDeepLinkState.Failed(err)
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (t: Throwable) {
                _state.value = StoryDeepLinkState.Failed(AppError.Unknown(t))
            }
        }
    }

    private fun AppError.isNotFoundError(): Boolean = when (this) {
        is AppError.Local.NotFound -> true
        is AppError.Network.ClientError -> statusCode == 404 || statusCode == 410
        else -> false
    }
}
