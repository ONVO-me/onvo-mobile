@file:Suppress("DEPRECATION")

package me.onvo.presentation.feature.auth.signup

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
import me.onvo.core.result.onFailure
import me.onvo.core.result.onSuccess
import me.onvo.core.ui.UiText
import me.onvo.domain.feature.auth.SignupPayload
import me.onvo.domain.usecase.auth.SignupUseCase

@Deprecated("Replaced by AuthUiState / AuthIntent / AuthEffect in me.onvo.presentation.feature.auth.")
interface SignupContract {
    data class State(
        val username: String = "",
        val email: String = "",
        val name: String = "",
        val password: String = "",
        val confirmPassword: String = "",
        val isLoading: Boolean = false,
        val error: UiText? = null,
        val canSubmit: Boolean = false,
    )

    sealed interface Intent {
        data class UsernameChanged(
            val v: String,
        ) : Intent

        data class EmailChanged(
            val v: String,
        ) : Intent

        data class NameChanged(
            val v: String,
        ) : Intent

        data class PasswordChanged(
            val v: String,
        ) : Intent

        data class ConfirmPasswordChanged(
            val v: String,
        ) : Intent

        data object SubmitClicked : Intent

        data object BackToLogin : Intent
    }

    sealed interface Effect {
        data object NavigateToHome : Effect

        data object NavigateToLogin : Effect

        data class ShowError(
            val message: UiText,
        ) : Effect
    }
}

@Deprecated("Replaced by AuthViewModel in me.onvo.presentation.feature.auth.")
class SignupViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val signupUseCase: SignupUseCase,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val _state =
        MutableStateFlow(
            SignupContract.State(
                username = savedStateHandle.get<String>("username").orEmpty(),
                email = savedStateHandle.get<String>("email").orEmpty(),
            ),
        )
    val state: StateFlow<SignupContract.State> = _state.asStateFlow()

    private val _effect = Channel<SignupContract.Effect>(Channel.BUFFERED)
    val effect: Flow<SignupContract.Effect> = _effect.receiveAsFlow()

    fun onIntent(intent: SignupContract.Intent) = when (intent) {
        is SignupContract.Intent.UsernameChanged ->
            updateField { it.copy(username = intent.v).also { savedStateHandle["username"] = intent.v } }
        is SignupContract.Intent.EmailChanged -> updateField { it.copy(email = intent.v).also { savedStateHandle["email"] = intent.v } }
        is SignupContract.Intent.NameChanged -> updateField { it.copy(name = intent.v) }
        is SignupContract.Intent.PasswordChanged -> updateField { it.copy(password = intent.v) }
        is SignupContract.Intent.ConfirmPasswordChanged -> updateField { it.copy(confirmPassword = intent.v) }
        SignupContract.Intent.SubmitClicked -> submit()
        SignupContract.Intent.BackToLogin -> viewModelScope.launch { _effect.send(SignupContract.Effect.NavigateToLogin) }
    }

    private fun updateField(transform: (SignupContract.State) -> SignupContract.State) {
        _state.update { s ->
            val ns = transform(s)
            ns.copy(canSubmit = ns.isValid())
        }
    }

    private fun submit() {
        val s = _state.value
        if (!s.canSubmit || s.isLoading) return
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            withContext(dispatchers.io) {
                signupUseCase(SignupPayload(username = s.username, email = s.email.trim(), name = s.name.trim(), password = s.password))
            }.onSuccess { _effect.send(SignupContract.Effect.NavigateToHome) }
                .onFailure { error ->
                    val key = when (error) {
                        is me.onvo.core.error.AppError.Auth.EmailAlreadyTaken -> "error_email_taken"
                        is me.onvo.core.error.AppError.Auth.UsernameAlreadyTaken -> "error_username_taken"
                        else -> "error_signup_failed"
                    }
                    _effect.send(SignupContract.Effect.ShowError(UiText.Resource(key)))
                }
            _state.update { it.copy(isLoading = false) }
        }
    }
}

/** Mirrors the `/v3` `RegisterBody.username` constraint (`^[a-zA-Z0-9_]{2,30}$`) so the form gates locally. */
private val USERNAME_REGEX = Regex("^[A-Za-z0-9_]{2,30}$")

private val EMAIL_REGEX = Regex("""^[^\s@]+@[^\s@]+\.[^\s@]+$""")

internal fun SignupContract.State.isValid(): Boolean =
    username.matches(USERNAME_REGEX) && email.trim().let { it.length <= 254 && it.matches(EMAIL_REGEX) } &&
        name.trim().length <= 60 && password.length in 8..256 && password == confirmPassword
