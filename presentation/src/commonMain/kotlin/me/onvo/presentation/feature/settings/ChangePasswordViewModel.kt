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
import me.onvo.domain.repository.SettingsRepository

data class ChangePasswordUiState(
    val current: String = "",
    val newPassword: String = "",
    val confirm: String = "",
    val working: Boolean = false,
)

sealed interface ChangePasswordEffect {
    data object ValidationTooShort : ChangePasswordEffect

    data object ValidationMismatch : ChangePasswordEffect

    data object Success : ChangePasswordEffect

    data class ApiError(val error: AppError) : ChangePasswordEffect
}

/**
 * ViewModel for `ChangePasswordRoot` (ports iOS `ChangePasswordView`).
 */
class ChangePasswordViewModel(
    private val settingsRepository: SettingsRepository,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val _state = MutableStateFlow(ChangePasswordUiState())
    val state: StateFlow<ChangePasswordUiState> = _state.asStateFlow()

    private val _effect = Channel<ChangePasswordEffect>(Channel.BUFFERED)
    val effect: Flow<ChangePasswordEffect> = _effect.receiveAsFlow()

    fun onCurrentChanged(value: String) {
        _state.update { it.copy(current = value) }
    }

    fun onNewPasswordChanged(value: String) {
        _state.update { it.copy(newPassword = value) }
    }

    fun onConfirmChanged(value: String) {
        _state.update { it.copy(confirm = value) }
    }

    fun submit() {
        val current = _state.value
        if (current.working) return

        when (SettingsLogic.validatePasswordChange(current.newPassword, current.confirm)) {
            SettingsLogic.PasswordValidationError.TooShort -> {
                viewModelScope.launch { _effect.send(ChangePasswordEffect.ValidationTooShort) }
                return
            }
            SettingsLogic.PasswordValidationError.Mismatch -> {
                viewModelScope.launch { _effect.send(ChangePasswordEffect.ValidationMismatch) }
                return
            }
            null -> Unit
        }

        _state.update { it.copy(working = true) }
        viewModelScope.launch {
            val result =
                withContext(dispatchers.io) {
                    settingsRepository.changePassword(current.current, current.newPassword)
                }
            when (result) {
                is AppResult.Success -> {
                    _state.value = ChangePasswordUiState()
                    _effect.send(ChangePasswordEffect.Success)
                }
                is AppResult.Failure -> {
                    _state.update { it.copy(working = false) }
                    _effect.send(ChangePasswordEffect.ApiError(result.error))
                }
            }
        }
    }
}
