package me.onvo.presentation.feature.social

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
import me.onvo.core.result.onFailure
import me.onvo.core.result.onSuccess
import me.onvo.core.ui.UiText
import me.onvo.domain.repository.ReportTarget
import me.onvo.domain.repository.ReportingRepository

enum class ReportReason(
    val wireKey: String,
    val labelKey: String,
) {
    Spam("spam", "report.reason.spam"),
    Harassment("harassment", "report.reason.harassment"),
    Hate("hate", "report.reason.hate"),
    Nudity("nudity", "report.reason.nudity"),
    Violence("violence", "report.reason.violence"),
    Other("other", "report.reason.other"),
}

interface ReportSheetContract {
    data class State(
        val reason: ReportReason = ReportReason.Spam,
        val note: String = "",
        val isSubmitting: Boolean = false,
    )

    sealed interface Intent {
        data class ReasonSelected(
            val reason: ReportReason,
        ) : Intent

        data class NoteChanged(
            val note: String,
        ) : Intent

        data class Submit(
            val target: ReportTarget,
            val targetId: String,
        ) : Intent

        data object Reset : Intent
    }

    sealed interface Effect {
        data object Submitted : Effect

        data class Failed(
            val message: UiText,
        ) : Effect
    }
}

class ReportSheetViewModel(
    private val repository: ReportingRepository,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val _state = MutableStateFlow(ReportSheetContract.State())
    val state: StateFlow<ReportSheetContract.State> = _state.asStateFlow()

    private val _effect = Channel<ReportSheetContract.Effect>(Channel.BUFFERED)
    val effect: Flow<ReportSheetContract.Effect> = _effect.receiveAsFlow()

    fun onIntent(intent: ReportSheetContract.Intent) {
        when (intent) {
            is ReportSheetContract.Intent.ReasonSelected ->
                _state.update { it.copy(reason = intent.reason) }
            is ReportSheetContract.Intent.NoteChanged ->
                _state.update { it.copy(note = intent.note.take(MAX_NOTE_LENGTH)) }
            is ReportSheetContract.Intent.Submit -> submit(intent.target, intent.targetId)
            ReportSheetContract.Intent.Reset -> _state.value = ReportSheetContract.State()
        }
    }

    private fun submit(
        target: ReportTarget,
        targetId: String,
    ) {
        val current = _state.value
        if (current.isSubmitting) return
        _state.update { it.copy(isSubmitting = true) }
        val normalizedNote = current.note.trim().ifEmpty { null }
        viewModelScope.launch {
            withContext(dispatchers.io) {
                repository.report(
                    target = target,
                    targetId = targetId,
                    reason = current.reason.wireKey,
                    note = normalizedNote,
                )
            }.onSuccess {
                _state.update { it.copy(isSubmitting = false) }
                _effect.send(ReportSheetContract.Effect.Submitted)
            }.onFailure {
                _state.update { it.copy(isSubmitting = false) }
                _effect.send(ReportSheetContract.Effect.Failed(UiText.Resource("report.error")))
            }
        }
    }

    companion object {
        const val MAX_NOTE_LENGTH = 1000
    }
}
