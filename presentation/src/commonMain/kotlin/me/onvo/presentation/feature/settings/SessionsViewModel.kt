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
import me.onvo.domain.events.AppEvent
import me.onvo.domain.events.AppEvents
import me.onvo.domain.repository.AccountControls
import me.onvo.domain.repository.AuthRepository
import me.onvo.domain.repository.DeviceSession
import me.onvo.domain.repository.StatusRepository

data class SessionsUiState(
    val devices: List<DeviceSession> = emptyList(),
    val loading: Boolean = false,
    val revokingIds: Set<String> = emptySet(),
)

sealed interface SessionsEffect {
    data class Error(val error: AppError) : SessionsEffect

    data object SignedOut : SessionsEffect
}

/**
 * ViewModel for `SessionsRoot` (ports iOS `SessionsView` + `mainsa` per-device working guard).
 */
class SessionsViewModel(
    private val accountControls: AccountControls,
    private val authRepository: AuthRepository,
    private val statusRepository: StatusRepository,
    private val appEvents: AppEvents,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val _state = MutableStateFlow(SessionsUiState())
    val state: StateFlow<SessionsUiState> = _state.asStateFlow()

    private val _effect = Channel<SessionsEffect>(Channel.BUFFERED)
    val effect: Flow<SessionsEffect> = _effect.receiveAsFlow()

    private var loadGeneration: Long = 0L

    fun load() {
        val generation = ++loadGeneration
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            val result = withContext(dispatchers.io) { accountControls.devices() }
            if (generation != loadGeneration) return@launch
            val rows = (result as? AppResult.Success)?.value.orEmpty()
            _state.update { it.copy(devices = rows, loading = false) }
        }
    }

    fun revoke(device: DeviceSession) {
        val current = _state.value
        if (device.id in current.revokingIds) return
        if (device.current) {
            _state.update { it.copy(revokingIds = it.revokingIds + device.id) }
            viewModelScope.launch {
                withContext(dispatchers.io) { authRepository.logout() }
                statusRepository.clear()
                appEvents.emit(AppEvent.SignedOut)
                _state.update { it.copy(revokingIds = it.revokingIds - device.id) }
                _effect.send(SessionsEffect.SignedOut)
            }
            return
        }

        val index = current.devices.indexOfFirst { it.id == device.id }
        if (index < 0) return
        val updated = current.devices.toMutableList().apply { removeAt(index) }
        _state.update { it.copy(devices = updated, revokingIds = it.revokingIds + device.id) }
        viewModelScope.launch {
            val result = withContext(dispatchers.io) { accountControls.revoke(device.id) }
            when (result) {
                is AppResult.Success -> {
                    _state.update { it.copy(revokingIds = it.revokingIds - device.id) }
                }
                is AppResult.Failure -> {
                    _state.update { state ->
                        val restored = state.devices.toMutableList()
                        restored.add(index.coerceAtMost(restored.size), device)
                        state.copy(devices = restored, revokingIds = state.revokingIds - device.id)
                    }
                    _effect.send(SessionsEffect.Error(result.error))
                }
            }
        }
    }
}
