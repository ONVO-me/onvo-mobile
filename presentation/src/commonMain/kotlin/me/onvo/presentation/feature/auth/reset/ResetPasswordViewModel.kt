@file:Suppress("DEPRECATION")

package me.onvo.presentation.feature.auth.reset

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
import me.onvo.domain.usecase.auth.ChangePasswordUseCase
import me.onvo.domain.usecase.auth.RequestPasswordResetUseCase
import me.onvo.domain.usecase.auth.SubmitResetCodeUseCase

internal fun normalizeResetCode(value: String): String =
    value.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(8)

@Deprecated("Replaced by ForgotPasswordUiState / ForgotPasswordIntent / ForgotPasswordEffect.")
interface ResetPasswordContract {
    enum class Step { RequestIdentifier, SubmitCode, ChangePassword, Done }

    data class State(
        val step: Step = Step.RequestIdentifier,
        val identifier: String = "",
        val code: String = "",
        val newPassword: String = "",
        val confirmPassword: String = "",
        val isLoading: Boolean = false,
        val error: UiText? = null,
    ) {
        val canContinue: Boolean
            get() =
                when (step) {
                    Step.RequestIdentifier -> identifier.isNotBlank()
                    Step.SubmitCode -> code.length == 8
                    Step.ChangePassword ->
                        newPassword.length in 8..256 && newPassword == confirmPassword
                    Step.Done -> true
                }
    }

    sealed interface Intent {
        data class IdentifierChanged(
            val v: String,
        ) : Intent

        data class CodeChanged(
            val v: String,
        ) : Intent

        data class NewPasswordChanged(
            val v: String,
        ) : Intent

        data class ConfirmPasswordChanged(
            val v: String,
        ) : Intent

        data object Next : Intent

        data object Back : Intent

        /** RN parity (`modals/Login.jsx:169`): "Resend code" link in step 1. */
        data object ResendCodeClicked : Intent
    }

    sealed interface Effect {
        data object NavigateToLogin : Effect

        data class ShowError(
            val message: UiText,
        ) : Effect

        /** Toast/snackbar feedback when a fresh code has been requested. */
        data object CodeResent : Effect
    }
}

@Deprecated("Replaced by ForgotPasswordViewModel in me.onvo.presentation.feature.auth.")
class ResetPasswordViewModel(
    private val requestReset: RequestPasswordResetUseCase,
    private val submitCode: SubmitResetCodeUseCase,
    private val changePassword: ChangePasswordUseCase,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val _state = MutableStateFlow(ResetPasswordContract.State())
    val state: StateFlow<ResetPasswordContract.State> = _state.asStateFlow()
    private val _effect = Channel<ResetPasswordContract.Effect>(Channel.BUFFERED)
    val effect: Flow<ResetPasswordContract.Effect> = _effect.receiveAsFlow()

    fun onIntent(intent: ResetPasswordContract.Intent) = when (intent) {
        is ResetPasswordContract.Intent.IdentifierChanged -> _state.update { it.copy(identifier = intent.v) }
        is ResetPasswordContract.Intent.CodeChanged ->
            _state.update {
                it.copy(code = normalizeResetCode(intent.v))
            }
        is ResetPasswordContract.Intent.NewPasswordChanged -> _state.update { it.copy(newPassword = intent.v) }
        is ResetPasswordContract.Intent.ConfirmPasswordChanged -> _state.update { it.copy(confirmPassword = intent.v) }
        ResetPasswordContract.Intent.Next -> advance()
        ResetPasswordContract.Intent.Back -> back()
        ResetPasswordContract.Intent.ResendCodeClicked -> resendCode()
    }

    /**
     * Step-aware back: from a mid-flow step (SubmitCode/ChangePassword) go to the
     * previous step; from the first step (or Done) leave the reset flow entirely.
     * (Was: always collapsed the whole flow back to login.)
     */
    private fun back() {
        if (_state.value.isLoading) return
        val current = _state.value.step
        if (current == ResetPasswordContract.Step.RequestIdentifier || current == ResetPasswordContract.Step.Done) {
            viewModelScope.launch { _effect.send(ResetPasswordContract.Effect.NavigateToLogin) }
        } else {
            _state.update { it.copy(step = previousStep(current)) }
        }
    }

    private fun previousStep(current: ResetPasswordContract.Step) = when (current) {
        ResetPasswordContract.Step.SubmitCode -> ResetPasswordContract.Step.RequestIdentifier
        ResetPasswordContract.Step.ChangePassword -> ResetPasswordContract.Step.SubmitCode
        else -> ResetPasswordContract.Step.RequestIdentifier
    }

    /**
     * RN parity (`modals/Login.jsx:102-107`): the "Resend code" footer link
     * (visible in step 1) re-fires `requestReset(data.id)` with the same
     * identifier the user already entered. We surface success as a transient
     * `CodeResent` effect for snackbar/toast feedback; on failure we route
     * through the same `ShowError` channel as the rest of the flow.
     */
    private fun resendCode() {
        if (_state.value.isLoading) return
        val identifier = _state.value.identifier.trim()
        if (identifier.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            val result = withContext(dispatchers.io) { requestReset(identifier) }
            _state.update { it.copy(isLoading = false) }
            result
                .onSuccess { _effect.send(ResetPasswordContract.Effect.CodeResent) }
                .onFailure { _effect.send(ResetPasswordContract.Effect.ShowError(UiText.Resource("error_reset_failed"))) }
        }
    }

    private fun advance() {
        val s = _state.value
        if (!s.canContinue || s.isLoading) return
        if (s.step == ResetPasswordContract.Step.Done) {
            viewModelScope.launch { _effect.send(ResetPasswordContract.Effect.NavigateToLogin) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            val result =
                withContext(dispatchers.io) {
                    when (s.step) {
                        ResetPasswordContract.Step.RequestIdentifier -> requestReset(s.identifier.trim())
                        ResetPasswordContract.Step.SubmitCode -> submitCode(s.code)
                        ResetPasswordContract.Step.ChangePassword -> changePassword(s.newPassword)
                        ResetPasswordContract.Step.Done ->
                            me.onvo.core.result.AppResult
                                .success(Unit)
                    }
                }
            result
                .onSuccess {
                    _state.update {
                        if (s.step == ResetPasswordContract.Step.ChangePassword)
                            ResetPasswordContract.State(step = ResetPasswordContract.Step.Done)
                        else it.copy(step = nextStep(s.step), isLoading = false)
                    }
                }
                .onFailure {
                    val badCode = it is me.onvo.core.error.AppError.Auth.InvalidCredentials
                    _state.update {
                        if (badCode && s.step == ResetPasswordContract.Step.ChangePassword)
                            it.copy(isLoading = false, step = ResetPasswordContract.Step.SubmitCode, code = "")
                        else it.copy(isLoading = false)
                    }
                    _effect.send(ResetPasswordContract.Effect.ShowError(UiText.Resource("error_reset_failed")))
                }
        }
    }

    private fun nextStep(current: ResetPasswordContract.Step) = when (current) {
        ResetPasswordContract.Step.RequestIdentifier -> ResetPasswordContract.Step.SubmitCode
        ResetPasswordContract.Step.SubmitCode -> ResetPasswordContract.Step.ChangePassword
        ResetPasswordContract.Step.ChangePassword -> ResetPasswordContract.Step.Done
        ResetPasswordContract.Step.Done -> ResetPasswordContract.Step.Done
    }
}
