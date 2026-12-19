package me.onvo.presentation.feature.auth

/**
 * Auth screen mode matching iOS `AuthView.Mode`.
 */
enum class AuthMode {
    Login,
    Signup,
}

/**
 * Which auth action is currently in flight, so the spinner renders on the pressed control
 * and the remaining controls dim. `null` means idle. Matches iOS `AuthView.LoadAction`.
 */
enum class AuthLoadAction {
    Apple,
    Google,
    Twitter,
    Submit,
}

/**
 * Localized or server-supplied error message surfaced as a toast from the auth flow.
 */
sealed interface AuthToastMessage {
    /** Localization key in `en.json` / `ar.json` with optional `{name}` interpolation args. */
    data class Key(
        val key: String,
        val args: Map<String, String> = emptyMap(),
    ) : AuthToastMessage

    /**
     * Structured `oauth_only` login failure. If [providers] is empty, the UI resolves the
     * localized `auth.login.socialSignInFallback` placeholder; otherwise each provider is
     * capitalized and joined with `" / "`. Matches iOS `AuthView.loginMessage(for:)`.
     */
    data class OAuthOnly(
        val providers: List<String>,
        val hasEmail: Boolean,
    ) : AuthToastMessage

    /** Verbatim message returned by the backend API. */
    data class Raw(
        val text: String,
    ) : AuthToastMessage
}

data class AuthUiState(
    val mode: AuthMode = AuthMode.Login,
    val identifier: String = "",
    val email: String = "",
    val username: String = "",
    val displayName: String = "",
    val password: String = "",
    val showPassword: Boolean = false,
    val loading: AuthLoadAction? = null,
) {
    val isBusy: Boolean
        get() = loading != null
}

sealed interface AuthIntent {
    data class IdentifierChanged(
        val value: String,
    ) : AuthIntent

    data class EmailChanged(
        val value: String,
    ) : AuthIntent

    data class UsernameChanged(
        val value: String,
    ) : AuthIntent

    data class DisplayNameChanged(
        val value: String,
    ) : AuthIntent

    data class PasswordChanged(
        val value: String,
    ) : AuthIntent

    data object TogglePasswordVisibility : AuthIntent

    data object ToggleMode : AuthIntent

    data object SubmitClicked : AuthIntent

    data object AppleClicked : AuthIntent

    data object GoogleClicked : AuthIntent

    data object TwitterClicked : AuthIntent
}

sealed interface AuthEffect {
    data class ShowErrorToast(
        val message: AuthToastMessage,
    ) : AuthEffect
}
