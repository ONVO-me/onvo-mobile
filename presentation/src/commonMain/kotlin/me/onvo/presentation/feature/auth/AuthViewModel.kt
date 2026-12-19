package me.onvo.presentation.feature.auth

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
import me.onvo.domain.feature.auth.AuthStrategy
import me.onvo.domain.feature.auth.SignupPayload
import me.onvo.domain.repository.AuthRepository

/**
 * Unified Sign-In / Sign-Up ViewModel porting iOS `AuthView.swift` + `AppModel.swift` auth actions.
 *
 * Replaces the RN-era two-step `LoginViewModel` + `SignupViewModel` split. On success,
 * [AuthRepository] transitions `authState` to `AuthState.Authenticated`, which the app shell
 * observes to switch into the signed-in tabs.
 */
class AuthViewModel(
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
    private val authRepository: AuthRepository,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {
    private val _state =
        MutableStateFlow(
            AuthUiState(
                mode =
                    when (savedStateHandle.get<String>(KEY_MODE)) {
                        MODE_SIGNUP -> AuthMode.Signup
                        else -> AuthMode.Login
                    },
                identifier = savedStateHandle.get<String>(KEY_IDENTIFIER).orEmpty(),
                email = savedStateHandle.get<String>(KEY_EMAIL).orEmpty(),
                username = savedStateHandle.get<String>(KEY_USERNAME).orEmpty(),
                displayName = savedStateHandle.get<String>(KEY_DISPLAY_NAME).orEmpty(),
            ),
        )
    val state: StateFlow<AuthUiState> = _state.asStateFlow()

    private val _effect = Channel<AuthEffect>(Channel.BUFFERED)
    val effect: Flow<AuthEffect> = _effect.receiveAsFlow()

    fun onIntent(intent: AuthIntent) {
        when (intent) {
            is AuthIntent.IdentifierChanged -> {
                savedStateHandle[KEY_IDENTIFIER] = intent.value
                _state.update { it.copy(identifier = intent.value) }
            }
            is AuthIntent.EmailChanged -> {
                savedStateHandle[KEY_EMAIL] = intent.value
                _state.update { it.copy(email = intent.value) }
            }
            is AuthIntent.UsernameChanged -> {
                savedStateHandle[KEY_USERNAME] = intent.value
                _state.update { it.copy(username = intent.value) }
            }
            is AuthIntent.DisplayNameChanged -> {
                savedStateHandle[KEY_DISPLAY_NAME] = intent.value
                _state.update { it.copy(displayName = intent.value) }
            }
            is AuthIntent.PasswordChanged -> {
                _state.update { it.copy(password = intent.value) }
            }
            AuthIntent.TogglePasswordVisibility -> {
                _state.update { it.copy(showPassword = !it.showPassword) }
            }
            AuthIntent.ToggleMode -> toggleMode()
            AuthIntent.SubmitClicked -> submit()
            AuthIntent.AppleClicked -> startApple()
            AuthIntent.GoogleClicked -> startOAuthProvider(AuthLoadAction.Google)
            AuthIntent.TwitterClicked -> startOAuthProvider(AuthLoadAction.Twitter)
        }
    }

    private fun toggleMode() {
        val current = _state.value
        if (current.isBusy) return
        val nextMode = if (current.mode == AuthMode.Login) AuthMode.Signup else AuthMode.Login
        savedStateHandle[KEY_MODE] = if (nextMode == AuthMode.Signup) MODE_SIGNUP else MODE_LOGIN
        _state.update {
            it.copy(
                mode = nextMode,
                password = "",
                showPassword = false,
            )
        }
    }

    private fun submit() {
        val current = _state.value
        if (current.loading != null) return

        when (current.mode) {
            AuthMode.Login -> {
                if (current.identifier.isEmpty() || current.password.isEmpty()) {
                    emitToast(AuthToastMessage.Key("auth.login.errorEmpty"))
                    return
                }
            }
            AuthMode.Signup -> {
                if (
                    current.username.isEmpty() ||
                    current.email.isEmpty() ||
                    current.password.length < MIN_SIGNUP_PASSWORD_LENGTH
                ) {
                    emitToast(AuthToastMessage.Key("auth.login.errorEmpty"))
                    return
                }
            }
        }

        _state.update { it.copy(loading = AuthLoadAction.Submit) }
        viewModelScope.launch {
            try {
                when (current.mode) {
                    AuthMode.Login -> {
                        withContext(dispatchers.io) {
                            authRepository.login(
                                AuthStrategy.EmailPassword(
                                    identifier = current.identifier,
                                    password = current.password,
                                ),
                            )
                        }.onFailure { error ->
                            emitToast(AuthErrorMapper.mapLoginError(error))
                        }
                    }
                    AuthMode.Signup -> {
                        withContext(dispatchers.io) {
                            authRepository.signup(
                                SignupPayload(
                                    username = current.username,
                                    email = current.email,
                                    name = current.displayName,
                                    password = current.password,
                                ),
                            )
                        }.onFailure { error ->
                            emitToast(AuthErrorMapper.mapSignupError(error))
                        }
                    }
                }
            } finally {
                _state.update { it.copy(loading = null) }
            }
        }
    }

    private fun startApple() {
        if (_state.value.loading != null) return
        _state.update { it.copy(loading = AuthLoadAction.Apple) }
        viewModelScope.launch {
            try {
                withContext(dispatchers.io) {
                    authRepository.loginWithApple()
                }.onFailure { error ->
                    AuthErrorMapper.mapAppleError(error)?.let { emitToast(it) }
                }
            } finally {
                _state.update { it.copy(loading = null) }
            }
        }
    }

    private fun startOAuthProvider(action: AuthLoadAction) {
        if (_state.value.loading != null) return
        val strategy =
            when (action) {
                AuthLoadAction.Google -> AuthStrategy.Google
                AuthLoadAction.Twitter -> AuthStrategy.Twitter
                else -> return
            }
        _state.update { it.copy(loading = action) }
        viewModelScope.launch {
            try {
                withContext(dispatchers.io) {
                    authRepository.login(strategy)
                }.onFailure { error ->
                    AuthErrorMapper.mapOAuthProviderError(error)?.let { emitToast(it) }
                }
            } finally {
                _state.update { it.copy(loading = null) }
            }
        }
    }

    private fun emitToast(message: AuthToastMessage) {
        _effect.trySend(AuthEffect.ShowErrorToast(message))
    }

    private companion object {
        const val KEY_MODE = "auth.mode"
        const val KEY_IDENTIFIER = "auth.identifier"
        const val KEY_EMAIL = "auth.email"
        const val KEY_USERNAME = "auth.username"
        const val KEY_DISPLAY_NAME = "auth.displayName"
        const val MODE_LOGIN = "login"
        const val MODE_SIGNUP = "signup"
        const val MIN_SIGNUP_PASSWORD_LENGTH = 8
    }
}
