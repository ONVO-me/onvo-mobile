package me.onvo.presentation.feature.messages

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.ui.UiText
import me.onvo.domain.repository.QuestionActions
import me.onvo.domain.repository.SenderRegion

/**
 * Loads on-demand sender location details (`GET messages/:id/sender-location`) for [SenderInfoSheet].
 *
 * Fixes iOS bug #27: surfaces lookup errors cleanly instead of swallowing them with `try?`,
 * and exposes `lat`, `lng`, and `precise` from [SenderRegion].
 */
class SenderInfoViewModel(
    private val questionActions: QuestionActions,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    data class State(
        val messageId: String = "",
        val location: SenderRegion? = null,
        val isLoading: Boolean = false,
        val error: UiText? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    fun bind(messageId: String) {
        if (_state.value.messageId != messageId) {
            _state.value = State(messageId = messageId)
        }
    }

    fun reset() {
        _state.value = State()
    }

    fun loadLocation(messageId: String) {
        bind(messageId)
        if (_state.value.isLoading) return
        _state.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            try {
                when (val result = withContext(dispatchers.io) { questionActions.region(messageId) }) {
                    is AppResult.Success -> {
                        if (_state.value.messageId != messageId) return@launch
                        _state.update {
                            it.copy(
                                location = result.value,
                                isLoading = false,
                                error = null,
                            )
                        }
                    }
                    is AppResult.Failure -> {
                        if (_state.value.messageId != messageId) return@launch
                        _state.update {
                            it.copy(
                                isLoading = false,
                                error = result.error.toLocationError(),
                            )
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (_state.value.messageId == messageId) {
                    _state.update {
                        it.copy(
                            isLoading = false,
                            error = UiText.Resource("inbox.senderInfo.locationError"),
                        )
                    }
                }
            }
        }
    }

    private fun AppError.toLocationError(): UiText = when (this) {
        is AppError.Network.ClientError -> body?.takeIf { it.isNotBlank() }?.let(UiText::DynamicString)
            ?: UiText.Resource("inbox.senderInfo.locationError")
        else -> UiText.Resource("inbox.senderInfo.locationError")
    }
}
