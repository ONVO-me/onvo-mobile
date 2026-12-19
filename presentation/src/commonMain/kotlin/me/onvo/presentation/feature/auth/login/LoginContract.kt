package me.onvo.presentation.feature.auth.login

import me.onvo.core.ui.UiText
import me.onvo.domain.feature.auth.LoginCandidate

@Deprecated("Replaced by AuthUiState / AuthIntent / AuthEffect in me.onvo.presentation.feature.auth.")
interface LoginContract {
    /**
     * Mirrors the RN two-step flow:
     * - Step 1 (`MainLogView`): identifier-only + Continue + social buttons.
     *   On Continue → POST `/v2/auth/check` → resolves a [LoginCandidate].
     * - Step 2 (`LoginModal`, screen=0): preview header + password input + Sign in.
     *   On submit → POST `/v2/auth/login`.
     */
    data class State(
        val identifier: String = "",
        val password: String = "",
        val identifierError: UiText? = null,
        val passwordError: UiText? = null,
        val isLoading: Boolean = false,
        val isPasswordVisible: Boolean = false,
        val canSubmit: Boolean = false,
    )

    sealed interface Intent {
        data class IdentifierChanged(
            val value: String,
        ) : Intent

        data class PasswordChanged(
            val value: String,
        ) : Intent

        data object TogglePasswordVisibility : Intent

        /** Step 1 submit — calls /v2/auth/check then emits NavigateToPassword. */
        data object ContinueClicked : Intent

        /** Step 2 submit — calls /v2/auth/login. */
        data class PasswordSubmitClicked(
            val candidateId: String,
        ) : Intent

        /** Legacy single-step submit; kept for back-compat until UI drops it. */
        data object SubmitClicked : Intent

        data object AppleClicked : Intent

        data object GoogleClicked : Intent

        data object TwitterClicked : Intent

        data object ForgotPasswordClicked : Intent

        /** "Don't have an account? Sign up" link — navigates to the signup screen. */
        data object SignupClicked : Intent
    }

    sealed interface Effect {
        data object NavigateToHome : Effect

        data object NavigateToSignup : Effect

        data object NavigateToForgotPassword : Effect

        /** Step 1 success — push to LoginPassword screen with the resolved candidate. */
        data class NavigateToPassword(
            val candidate: LoginCandidate,
        ) : Effect

        data class ShowError(
            val message: UiText,
        ) : Effect

        data object Hapt : Effect
    }
}
