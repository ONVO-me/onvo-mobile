@file:Suppress("DEPRECATION")

package me.onvo.presentation.feature.auth.login

import androidx.lifecycle.SavedStateHandle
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
import me.onvo.core.result.onFailure
import me.onvo.core.result.onSuccess
import me.onvo.core.ui.UiText
import me.onvo.domain.feature.auth.AuthStrategy
import me.onvo.domain.repository.AuthRepository
import me.onvo.domain.usecase.auth.LoginUseCase
import me.onvo.presentation.feature.auth.login.LoginContract.Effect
import me.onvo.presentation.feature.auth.login.LoginContract.Intent
import me.onvo.presentation.feature.auth.login.LoginContract.State

/**
 * MVI ViewModel for the login screen. Per SPEC.md §3:
 *  - State is immutable; only the channel + StateFlow are mutable.
 *  - SavedStateHandle persists identifier across process death (DECISIONS.md OD-016 / SPEC §3).
 *  - DispatcherProvider injected; no direct Dispatchers references.
 *
 * Apple sign-in (task #98 fix): `AppleClicked` calls
 * [AuthRepository.loginWithApple] which orchestrates the native credential
 * launcher and the `/v2/auth/apple` POST inside `:data`. Presentation can
 * remain `:platform`-free (CLAUDE.md module-graph rule). `OAuthCancelled` is
 * suppressed (RN parity); other errors surface via `Effect.ShowError`.
 */
@Deprecated("Replaced by AuthViewModel in me.onvo.presentation.feature.auth.")
class LoginViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val loginUseCase: LoginUseCase,
    private val authRepository: AuthRepository,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val _state =
        MutableStateFlow(
            State(identifier = savedStateHandle.get<String>(KEY_IDENTIFIER).orEmpty()),
        )
    val state: StateFlow<State> = _state.asStateFlow()

    private val _effect = Channel<Effect>(Channel.BUFFERED)
    val effect: Flow<Effect> = _effect.receiveAsFlow()

    fun onIntent(intent: Intent) {
        when (intent) {
            is Intent.IdentifierChanged -> {
                savedStateHandle[KEY_IDENTIFIER] = intent.value
                _state.update { it.copy(identifier = intent.value, identifierError = null).recomputeCanSubmit() }
            }
            is Intent.PasswordChanged ->
                _state.update { it.copy(password = intent.value, passwordError = null).recomputeCanSubmit() }
            Intent.TogglePasswordVisibility ->
                _state.update { it.copy(isPasswordVisible = !it.isPasswordVisible) }
            Intent.SubmitClicked -> submit()
            Intent.ContinueClicked -> continueToPassword()
            is Intent.PasswordSubmitClicked -> submitPassword(intent.candidateId)
            Intent.AppleClicked -> launchAppleSignIn()
            Intent.GoogleClicked -> launchStrategy(AuthStrategy.Google)
            Intent.TwitterClicked -> launchStrategy(AuthStrategy.Twitter)
            Intent.ForgotPasswordClicked -> sendEffect(Effect.NavigateToForgotPassword)
            Intent.SignupClicked -> sendEffect(Effect.NavigateToSignup)
        }
    }

    private fun continueToPassword() {
        val identifier = _state.value.identifier.trim()
        if (identifier.length < MIN_IDENTIFIER_LENGTH) return
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            withContext(dispatchers.io) { authRepository.lookupIdentifier(identifier) }
                .onSuccess { candidate -> sendEffect(Effect.NavigateToPassword(candidate)) }
                .onFailure { error -> sendEffect(Effect.ShowError(error.toUiText())) }
            _state.update { it.copy(isLoading = false) }
        }
    }

    private fun submitPassword(candidateId: String) {
        val password = _state.value.password
        if (password.length < MIN_PASSWORD_LENGTH) return
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            withContext(dispatchers.io) {
                loginUseCase(AuthStrategy.EmailPassword(candidateId, password))
            }.onSuccess { sendEffect(Effect.NavigateToHome) }
                .onFailure { error -> sendEffect(Effect.ShowError(error.toUiText())) }
            _state.update { it.copy(isLoading = false) }
        }
    }

    private fun submit() {
        val s = _state.value
        if (!s.canSubmit) return
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            withContext(dispatchers.io) {
                loginUseCase(AuthStrategy.EmailPassword(s.identifier, s.password))
            }.onSuccess { sendEffect(Effect.NavigateToHome) }
                .onFailure { error -> sendEffect(Effect.ShowError(error.toUiText())) }
            _state.update { it.copy(isLoading = false) }
        }
    }

    /**
     * Task #98 fix: delegate to [AuthRepository.loginWithApple] which awaits
     * the platform credential picker, composes the [AuthStrategy.Apple] with
     * the REAL `identityToken` / `email` / `fullName`, and POSTs `/v2/auth/apple`.
     *
     *  - [AppError.Auth.OAuthCancelled] → silent (RN parity:
     *    `utils/calls/auth.js:173,199` returns silently on cancel).
     *  - All other errors surface as [Effect.ShowError].
     */
    private fun launchAppleSignIn() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            withContext(dispatchers.io) { authRepository.loginWithApple() }
                .onSuccess { sendEffect(Effect.NavigateToHome) }
                .onFailure { error ->
                    if (error !is AppError.Auth.OAuthCancelled) {
                        sendEffect(Effect.ShowError(error.toUiText()))
                    }
                }
            _state.update { it.copy(isLoading = false) }
        }
    }

    private fun launchStrategy(strategy: AuthStrategy) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            withContext(dispatchers.io) {
                loginUseCase(strategy)
            }.onSuccess { sendEffect(Effect.NavigateToHome) }
                .onFailure { error -> sendEffect(Effect.ShowError(error.toUiText())) }
            _state.update { it.copy(isLoading = false) }
        }
    }

    private fun sendEffect(effect: Effect) {
        viewModelScope.launch { _effect.send(effect) }
    }

    private fun State.recomputeCanSubmit(): State =
        copy(canSubmit = identifier.length >= MIN_IDENTIFIER_LENGTH && password.length >= MIN_PASSWORD_LENGTH)

    companion object {
        private const val KEY_IDENTIFIER = "login.identifier"
        private const val MIN_IDENTIFIER_LENGTH = 3
        private const val MIN_PASSWORD_LENGTH = 6
    }
}

private fun AppError.toUiText(): UiText {
    // Prefer the verbatim message the server returned (RN does
    // `Alert.alert(response.type, response.message)`); fall back to a resource key.
    val serverMessage =
        (this as? AppError)
            ?.cause
            ?.message
            ?.takeIf { it.isNotBlank() && !it.startsWith("kotlinx.") && !it.startsWith("io.ktor.") }
    if (serverMessage != null) return UiText.DynamicString(serverMessage)
    return when (this) {
        is AppError.Auth.InvalidCredentials -> UiText.Resource("error_invalid_credentials")
        is AppError.Auth.AccountLocked -> UiText.Resource("error_account_locked")
        is AppError.Auth.SessionExpired -> UiText.Resource("error_session_expired")
        is AppError.Network.NoConnection -> UiText.Resource("error_no_connection")
        is AppError.Network.Timeout -> UiText.Resource("error_timeout")
        is AppError.Network.ServerError -> UiText.Resource("error_server")
        else -> UiText.Resource("error_generic")
    }
}
