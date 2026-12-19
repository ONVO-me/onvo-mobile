package me.onvo.presentation.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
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
import me.onvo.domain.repository.UserRepository

/**
 * Single account field edited via `EditFieldRoot` (ports iOS `EditFieldView.swift`).
 */
enum class AccountField {
    Username,
    Email,
    Phone,
}

data class EditFieldUiState(
    val field: AccountField = AccountField.Username,
    val initial: String = "",
    val value: String = "",
    val available: Boolean? = null,
    val checking: Boolean = false,
    val saving: Boolean = false,
) {
    val canSave: Boolean
        get() = !saving &&
            value.isNotEmpty() &&
            value != initial &&
            !(this.field == AccountField.Username && (available == false || checking))
}

sealed interface EditFieldEffect {
    data class Saved(val newValue: String) : EditFieldEffect

    data class Error(val error: AppError) : EditFieldEffect
}

/**
 * ViewModel for `EditFieldRoot` (username, email, phone).
 *
 * Mirrors iOS `EditFieldView.swift` with a 300 ms debounced username availability check via
 * `UserRepository.checkUsernameAvailable`, cancelling any in-flight check on every keystroke.
 */
class EditFieldViewModel(
    private val userRepository: UserRepository,
    private val dispatchers: DispatcherProvider,
    private val debounceMs: Long = SettingsLogic.USERNAME_CHECK_DEBOUNCE_MS,
) : ViewModel() {
    private val _state = MutableStateFlow(EditFieldUiState())
    val state: StateFlow<EditFieldUiState> = _state.asStateFlow()

    private val _effect = Channel<EditFieldEffect>(Channel.BUFFERED)
    val effect: Flow<EditFieldEffect> = _effect.receiveAsFlow()

    private var usernameCheckJob: Job? = null

    fun init(
        field: AccountField,
        initial: String,
    ) {
        usernameCheckJob?.cancel()
        _state.value =
            EditFieldUiState(
                field = field,
                initial = initial,
                value = initial,
            )
    }

    fun onValueChanged(newValue: String) {
        val current = _state.value
        if (current.value == newValue) return

        usernameCheckJob?.cancel()
        if (current.field != AccountField.Username || newValue.isEmpty() || newValue == current.initial) {
            _state.update { it.copy(value = newValue, available = null, checking = false) }
            return
        }

        _state.update { it.copy(value = newValue, available = null, checking = true) }
        usernameCheckJob =
            viewModelScope.launch {
                delay(debounceMs)
                val result =
                    withContext(dispatchers.io) {
                        userRepository.checkUsernameAvailable(newValue)
                    }
                val isAvailable = (result as? AppResult.Success)?.value
                _state.update { state ->
                    if (state.value != newValue) {
                        state
                    } else {
                        state.copy(available = isAvailable, checking = false)
                    }
                }
            }
    }

    fun save() {
        val current = _state.value
        if (!current.canSave) return

        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val result =
                withContext(dispatchers.io) {
                    when (current.field) {
                        AccountField.Username -> userRepository.updateUsername(current.value)
                        AccountField.Email -> userRepository.updateEmail(current.value)
                        AccountField.Phone -> userRepository.updatePhone(current.value)
                    }
                }
            when (result) {
                is AppResult.Success -> {
                    withContext(dispatchers.io) {
                        userRepository.fetchCurrentUser()
                    }
                    _state.update { it.copy(saving = false, initial = current.value) }
                    _effect.send(EditFieldEffect.Saved(current.value))
                }
                is AppResult.Failure -> {
                    _state.update { it.copy(saving = false) }
                    _effect.send(EditFieldEffect.Error(result.error))
                }
            }
        }
    }
}
