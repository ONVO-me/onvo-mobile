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
import me.onvo.domain.feature.feed.PostInteractionStore
import me.onvo.domain.repository.FeedRepository

interface EditMessageContract {
    data class State(
        val body: String = "",
        val seededPostId: String? = null,
        val isSaving: Boolean = false,
        val charLimit: Int = ComposerLimits.EDIT_MAX,
    ) {
        val isOverLimit: Boolean
            get() = ComposerLimits.isOverLimit(body, charLimit)

        val showCharCounter: Boolean
            get() = ComposerLimits.shouldShowCounter(body.length, charLimit)

        val remainingChars: Int
            get() = ComposerLimits.remaining(body, charLimit)

        val canSave: Boolean
            get() = !isSaving && !isOverLimit && body.isNotBlank()
    }

    sealed interface Intent {
        data class Seed(val postId: String, val initialBody: String) : Intent
        data class BodyChanged(val value: String) : Intent
        data class Save(val messageId: String) : Intent
        data object Reset : Intent
    }

    sealed interface Effect {
        data class Saved(val post: Post) : Effect
        data class Error(val message: UiText) : Effect
    }
}

class EditMessageViewModel(
    private val feedRepository: FeedRepository,
    private val interactions: PostInteractionStore,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val _state = MutableStateFlow(EditMessageContract.State())
    val state: StateFlow<EditMessageContract.State> = _state.asStateFlow()

    private val _effect = Channel<EditMessageContract.Effect>(Channel.BUFFERED)
    val effect: Flow<EditMessageContract.Effect> = _effect.receiveAsFlow()

    fun onIntent(intent: EditMessageContract.Intent) {
        if (intent is EditMessageContract.Intent.Reset) {
            _state.value = EditMessageContract.State()
            return
        }
        if (_state.value.isSaving) return
        when (intent) {
            EditMessageContract.Intent.Reset -> Unit
            is EditMessageContract.Intent.Seed -> {
                if (_state.value.seededPostId != intent.postId) {
                    _state.update { it.copy(body = intent.initialBody, seededPostId = intent.postId) }
                }
            }
            is EditMessageContract.Intent.BodyChanged -> _state.update { it.copy(body = intent.value) }
            is EditMessageContract.Intent.Save -> save(intent.messageId)
        }
    }

    private fun save(messageId: String) {
        val draft = _state.value
        if (!draft.canSave || messageId.isBlank()) return
        val session = interactions.sessionVersion
        _state.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            try {
                val result = withContext(dispatchers.io) {
                    feedRepository.editMessage(messageId = messageId, body = draft.body)
                }
                if (session != interactions.sessionVersion) return@launch
                when (result) {
                    is AppResult.Success -> {
                        interactions.publish(result.value, session)
                        _effect.send(EditMessageContract.Effect.Saved(result.value))
                    }
                    is AppResult.Failure -> {
                        _effect.send(EditMessageContract.Effect.Error(result.error.toComposerUiText()))
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } finally {
                if (session == interactions.sessionVersion) {
                    _state.update { it.copy(isSaving = false) }
                }
            }
        }
    }
}
