package me.onvo.presentation.feature.compose

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.result.AppResult
import me.onvo.core.ui.UiText
import me.onvo.domain.feature.feed.Post
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.feature.feed.PostInteractionStore
import me.onvo.domain.repository.FeedRepository

interface QuoteComposerContract {
    data class State(
        val body: String = "",
        val isPosting: Boolean = false,
        val charLimit: Int = ComposerLimits.QUOTE_MAX,
    ) {
        val isOverLimit: Boolean
            get() = ComposerLimits.isOverLimit(body, charLimit)

        val showCharCounter: Boolean
            get() = ComposerLimits.shouldShowCounter(body.length, charLimit)

        val remainingChars: Int
            get() = ComposerLimits.remaining(body, charLimit)

        val canPost: Boolean
            get() = !isPosting && !isOverLimit && body.isNotBlank()
    }

    sealed interface Intent {
        data class BodyChanged(val value: String) : Intent
        data class Submit(val messageId: String) : Intent
        data object Reset : Intent
    }

    sealed interface Effect {
        data class Quoted(val post: Post) : Effect
        data class Error(val message: UiText) : Effect
    }
}

class QuoteComposerViewModel(
    private val feedRepository: FeedRepository,
    private val interactions: PostInteractionStore,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val _state = MutableStateFlow(QuoteComposerContract.State())
    val state: StateFlow<QuoteComposerContract.State> = _state.asStateFlow()

    private val _effect = Channel<QuoteComposerContract.Effect>(Channel.BUFFERED)
    val effect: Flow<QuoteComposerContract.Effect> = _effect.receiveAsFlow()

    fun onIntent(intent: QuoteComposerContract.Intent) {
        if (intent is QuoteComposerContract.Intent.Reset) {
            _state.value = QuoteComposerContract.State()
            return
        }
        if (_state.value.isPosting) return
        when (intent) {
            QuoteComposerContract.Intent.Reset -> Unit
            is QuoteComposerContract.Intent.BodyChanged -> _state.update { it.copy(body = intent.value) }
            is QuoteComposerContract.Intent.Submit -> submit(intent.messageId)
        }
    }

    private fun submit(messageId: String) {
        val draft = _state.value
        if (!draft.canPost || messageId.isBlank()) return
        val session = interactions.sessionVersion
        _state.update { it.copy(isPosting = true) }
        viewModelScope.launch {
            try {
                val result = withContext(dispatchers.io) {
                    feedRepository.quotePost(
                        messageId = messageId,
                        content = PostContent.Text(draft.body),
                    )
                }
                if (session != interactions.sessionVersion) return@launch
                when (result) {
                    is AppResult.Success -> {
                        interactions.publish(result.value, session)
                        _state.value = QuoteComposerContract.State()
                        _effect.send(QuoteComposerContract.Effect.Quoted(result.value))
                    }
                    is AppResult.Failure -> {
                        _effect.send(QuoteComposerContract.Effect.Error(result.error.toComposerUiText()))
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } finally {
                if (session == interactions.sessionVersion) {
                    _state.update { it.copy(isPosting = false) }
                }
            }
        }
    }
}
