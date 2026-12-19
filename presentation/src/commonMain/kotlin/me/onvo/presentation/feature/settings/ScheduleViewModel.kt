package me.onvo.presentation.feature.settings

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
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.repository.AccountControls
import me.onvo.domain.repository.DailyWindow
import me.onvo.domain.repository.ScheduleType

/**
 * Schedule row formatted in the user's local time zone while preserving the underlying UTC wire
 * strings for duplicate checking.
 */
data class LocalScheduleWindow(
    val id: String,
    val startLocal: String,
    val endLocal: String,
    val startUtc: String,
    val endUtc: String,
)

data class ScheduleUiState(
    val type: ScheduleType = ScheduleType.Quiet,
    val windows: List<LocalScheduleWindow> = emptyList(),
    val start: LocalWallTime = ScheduleTimeCodec.DefaultStart,
    val end: LocalWallTime = ScheduleTimeCodec.DefaultEnd,
    val offsetMinutes: Int = 0,
    val timeZoneLabel: String = "UTC",
    val busy: Boolean = false,
    val ready: Boolean = false,
) {
    val canAdd: Boolean
        get() = ready &&
            !busy &&
            ScheduleTimeCodec.canAddWindow(
                start = start,
                end = end,
                existingUtcPairs = windows.map { it.startUtc to it.endUtc },
                offsetMinutes = offsetMinutes,
            )
}

sealed interface ScheduleEffect {
    data class Error(val error: AppError) : ScheduleEffect
}

/**
 * ViewModel for Quiet Hours and Auto-Archive schedules (ports iOS `ScheduleView`).
 *
 * Fixes iOS bug #14: displays and edits all schedule times in the user's local time zone,
 * converting to/from UTC `HH:mm` at the API boundary via [ScheduleTimeCodec].
 */
class ScheduleViewModel(
    private val accountControls: AccountControls,
    private val dispatchers: DispatcherProvider,
    private val offsetMinutesProvider: () -> Int = { ScheduleTimeCodec.offsetMinutesAt() },
) : ViewModel() {
    private val _state = MutableStateFlow(ScheduleUiState())
    val state: StateFlow<ScheduleUiState> = _state.asStateFlow()

    private val _effect = Channel<ScheduleEffect>(Channel.BUFFERED)
    val effect: Flow<ScheduleEffect> = _effect.receiveAsFlow()

    fun load(type: ScheduleType) {
        if (_state.value.busy) return
        val offset = offsetMinutesProvider()
        _state.update {
            it.copy(
                type = type,
                offsetMinutes = offset,
                timeZoneLabel = ScheduleTimeCodec.formatUtcOffset(offset),
                busy = true,
            )
        }
        viewModelScope.launch {
            val result = withContext(dispatchers.io) { accountControls.schedules(type) }
            when (result) {
                is AppResult.Success -> {
                    _state.update { current ->
                        current.copy(
                            windows = result.value.map { it.toLocalWindow(offset) },
                            busy = false,
                            ready = true,
                        )
                    }
                }
                is AppResult.Failure -> {
                    _state.update { it.copy(busy = false, ready = false) }
                }
            }
        }
    }

    fun onStartChanged(
        hour: Int,
        minute: Int,
    ) {
        _state.update { it.copy(start = LocalWallTime(hour, minute)) }
    }

    fun onEndChanged(
        hour: Int,
        minute: Int,
    ) {
        _state.update { it.copy(end = LocalWallTime(hour, minute)) }
    }

    fun add() {
        val current = _state.value
        if (!current.canAdd) return
        val startUtc = ScheduleTimeCodec.localToUtc(current.start, current.offsetMinutes)
        val endUtc = ScheduleTimeCodec.localToUtc(current.end, current.offsetMinutes)
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            val result =
                withContext(dispatchers.io) {
                    accountControls.addHours(current.type, startUtc, endUtc)
                }
            when (result) {
                is AppResult.Success -> {
                    val created =
                        LocalScheduleWindow(
                            id = result.value,
                            startLocal = current.start.formatted(),
                            endLocal = current.end.formatted(),
                            startUtc = startUtc,
                            endUtc = endUtc,
                        )
                    _state.update { it.copy(windows = it.windows + created, busy = false) }
                }
                is AppResult.Failure -> {
                    _state.update { it.copy(busy = false) }
                    _effect.send(ScheduleEffect.Error(result.error))
                }
            }
        }
    }

    fun remove(windowId: String) {
        val current = _state.value
        if (current.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            val result = withContext(dispatchers.io) { accountControls.removeHours(windowId) }
            when (result) {
                is AppResult.Success -> {
                    _state.update { state ->
                        state.copy(
                            windows = state.windows.filterNot { it.id == windowId },
                            busy = false,
                        )
                    }
                }
                is AppResult.Failure -> {
                    _state.update { it.copy(busy = false) }
                    _effect.send(ScheduleEffect.Error(result.error))
                }
            }
        }
    }

    private fun DailyWindow.toLocalWindow(offsetMinutes: Int): LocalScheduleWindow {
        val sUtc = start.take(5)
        val eUtc = end.take(5)
        val sLocal = ScheduleTimeCodec.utcToLocal(sUtc, offsetMinutes)?.formatted() ?: sUtc
        val eLocal = ScheduleTimeCodec.utcToLocal(eUtc, offsetMinutes)?.formatted() ?: eUtc
        return LocalScheduleWindow(
            id = id,
            startLocal = sLocal,
            endLocal = eLocal,
            startUtc = sUtc,
            endUtc = eUtc,
        )
    }
}
