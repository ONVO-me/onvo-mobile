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
import me.onvo.domain.repository.AccountDeletionType
import me.onvo.domain.repository.AuthRepository
import me.onvo.domain.repository.SettingsRepository
import me.onvo.domain.repository.StatusRepository

data class AccountUiState(
    val username: String? = null,
    val email: String? = null,
    val phone: String? = null,
    val gender: GenderSaveTracker = GenderSaveTracker(),
    val loading: Boolean = false,
    val savingGender: Boolean = false,
    val removingAccount: Boolean = false,
)

sealed interface AccountEffect {
    data class Error(val error: AppError) : AccountEffect

    data object AccountRemoved : AccountEffect
}

/**
 * ViewModel for `YourAccountRoot` (ports iOS `AccountView` in `SettingsDetailViews.swift`).
 *
 * Fixes iOS bug #13: tracks persisted gender via [GenderSaveTracker] and updates it on each
 * successful save so reverting to the initial gender value still persists.
 */
class AccountViewModel(
    private val settingsRepository: SettingsRepository,
    private val accountControls: AccountControls,
    private val authRepository: AuthRepository,
    private val statusRepository: StatusRepository,
    private val appEvents: AppEvents,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val _state = MutableStateFlow(AccountUiState())
    val state: StateFlow<AccountUiState> = _state.asStateFlow()

    private val _effect = Channel<AccountEffect>(Channel.BUFFERED)
    val effect: Flow<AccountEffect> = _effect.receiveAsFlow()

    fun load() {
        if (_state.value.loading) return
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            val result = withContext(dispatchers.io) { settingsRepository.fetchSettingsInfo() }
            when (result) {
                is AppResult.Success -> {
                    val user = result.value.user
                    _state.update { current ->
                        current.copy(
                            username = user.username,
                            email = user.email,
                            phone = user.phone,
                            gender = current.gender.hydrate(user.gender),
                            loading = false,
                        )
                    }
                }
                is AppResult.Failure -> {
                    _state.update { it.copy(loading = false) }
                }
            }
        }
    }

    fun onFieldSaved(
        field: AccountField,
        newValue: String,
    ) {
        _state.update { current ->
            when (field) {
                AccountField.Username -> current.copy(username = newValue)
                AccountField.Email -> current.copy(email = newValue)
                AccountField.Phone -> current.copy(phone = newValue)
            }
        }
    }

    fun selectGender(newGender: String) {
        val current = _state.value
        val tracker = if (current.gender.hydrated) current.gender else current.gender.hydrate(current.gender.persisted)
        if (!tracker.shouldSave(newGender) || current.savingGender) {
            _state.update { it.copy(gender = tracker.withSelection(newGender)) }
            return
        }
        _state.update { it.copy(gender = tracker.withSelection(newGender), savingGender = true) }
        viewModelScope.launch {
            val result = withContext(dispatchers.io) { accountControls.saveGender(newGender) }
            when (result) {
                is AppResult.Success -> {
                    _state.update {
                        it.copy(
                            gender = it.gender.onSaveSucceeded(newGender),
                            savingGender = false,
                        )
                    }
                }
                is AppResult.Failure -> {
                    _state.update {
                        it.copy(
                            gender = it.gender.onSaveFailed(),
                            savingGender = false,
                        )
                    }
                    _effect.send(AccountEffect.Error(result.error))
                }
            }
        }
    }

    fun performAccountAction(action: AccountDeletionType) {
        if (_state.value.removingAccount) return
        _state.update { it.copy(removingAccount = true) }
        viewModelScope.launch {
            val result = withContext(dispatchers.io) { settingsRepository.deleteAccount(action) }
            when (result) {
                is AppResult.Success -> {
                    withContext(dispatchers.io) { authRepository.logout() }
                    statusRepository.clear()
                    appEvents.emit(AppEvent.SignedOut)
                    _state.update { it.copy(removingAccount = false) }
                    _effect.send(AccountEffect.AccountRemoved)
                }
                is AppResult.Failure -> {
                    _state.update { it.copy(removingAccount = false) }
                    _effect.send(AccountEffect.Error(result.error))
                }
            }
        }
    }
}
