package me.onvo.presentation.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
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
import me.onvo.domain.repository.AuthRepository

/**
 * 3-step password reset ViewModel porting iOS `ForgotPasswordSheet.swift`:
 *  1. [ForgotPasswordStep.Request]: send reset code to email/username/phone.
 *  2. [ForgotPasswordStep.Submit]: 8-char uppercase A-Z0-9 code + new/confirm password (>=8, match).
 *  3. [ForgotPasswordStep.Done]: confirmation with return to sign-in.
 */
class ForgotPasswordViewModel(
    private val authRepository: AuthRepository,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val _state = MutableStateFlow(ForgotPasswordUiState())
    val state: StateFlow<ForgotPasswordUiState> = _state.asStateFlow()

    private val _effect = Channel<ForgotPasswordEffect>(Channel.BUFFERED)
    val effect: Flow<ForgotPasswordEffect> = _effect.receiveAsFlow()

    private var activeJob: Job? = null

    fun onIntent(intent: ForgotPasswordIntent) {
        when (intent) {
            is ForgotPasswordIntent.IdentifierChanged -> {
                _state.update { it.copy(identifier = intent.value) }
            }
            is ForgotPasswordIntent.CodeChanged -> {
                val filtered = filterResetCode(intent.value)
                _state.update { it.copy(code = filtered) }
            }
            is ForgotPasswordIntent.NewPasswordChanged -> {
                _state.update { it.copy(newPassword = intent.value) }
            }
            is ForgotPasswordIntent.ConfirmPasswordChanged -> {
                _state.update { it.copy(confirmPassword = intent.value) }
            }
            ForgotPasswordIntent.RequestCodeClicked -> requestReset()
            ForgotPasswordIntent.SubmitResetClicked -> submitReset()
            ForgotPasswordIntent.DifferentAccountClicked -> resetToRequest()
            ForgotPasswordIntent.Reset -> resetAll()
        }
    }

    private fun resetAll() {
        activeJob?.cancel()
        activeJob = null
        _state.value = ForgotPasswordUiState()
    }

    private fun resetToRequest() {
        if (_state.value.working) return
        _state.update {
            it.copy(
                step = ForgotPasswordStep.Request,
                code = "",
                newPassword = "",
                confirmPassword = "",
            )
        }
    }

    private fun requestReset() {
        val current = _state.value
        val account = current.account
        if (current.working || account.isEmpty()) return

        _state.update { it.copy(working = true) }
        activeJob = viewModelScope.launch {
            try {
                withContext(dispatchers.io) {
                    authRepository.requestPasswordReset(account)
                }.onSuccess {
                    _state.update { it.copy(step = ForgotPasswordStep.Submit) }
                }.onFailure {
                    emitToast(AuthToastMessage.Key("auth.reset.errorGeneric"))
                }
            } finally {
                _state.update { it.copy(working = false) }
            }
        }
    }

    private fun submitReset() {
        val current = _state.value
        if (current.working) return

        if (!current.passwordValid) {
            emitToast(AuthToastMessage.Key("auth.reset.errorLength"))
            return
        }
        if (!current.passwordsMatch) {
            emitToast(AuthToastMessage.Key("auth.reset.errorMatch"))
            return
        }
        val resetCode = current.resetCode
        if (current.account.isEmpty() || resetCode.length != ForgotPasswordUiState.RESET_CODE_LENGTH) {
            return
        }

        _state.update { it.copy(working = true) }
        activeJob = viewModelScope.launch {
            try {
                withContext(dispatchers.io) {
                    authRepository.submitPasswordReset(
                        identifier = current.account,
                        code = resetCode,
                        newPassword = current.newPassword,
                    )
                }.onSuccess {
                    _state.update { it.copy(step = ForgotPasswordStep.Done) }
                }.onFailure { error ->
                    emitToast(AuthErrorMapper.mapResetSubmitError(error))
                }
            } finally {
                _state.update { it.copy(working = false) }
            }
        }
    }

    private fun emitToast(message: AuthToastMessage) {
        _effect.trySend(ForgotPasswordEffect.ShowErrorToast(message))
    }
}
