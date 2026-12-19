package me.onvo.presentation.feature.auth

/**
 * 3-step password reset flow matching iOS `ForgotPasswordSheet.Step`.
 */
enum class ForgotPasswordStep {
    Request,
    Submit,
    Done,
}

data class ForgotPasswordUiState(
    val step: ForgotPasswordStep = ForgotPasswordStep.Request,
    val identifier: String = "",
    val code: String = "",
    val newPassword: String = "",
    val confirmPassword: String = "",
    val working: Boolean = false,
) {
    val account: String
        get() = identifier.trim()

    val resetCode: String
        get() = filterResetCode(code)

    val passwordValid: Boolean
        get() = newPassword.length in MIN_PASSWORD_LENGTH..MAX_PASSWORD_LENGTH

    val passwordsMatch: Boolean
        get() = newPassword == confirmPassword

    val canRequest: Boolean
        get() = account.isNotEmpty() && !working

    val canSubmit: Boolean
        get() = account.isNotEmpty() && resetCode.length == RESET_CODE_LENGTH && passwordValid && passwordsMatch && !working

    /** Inline validation flag matching iOS `ForgotPasswordSheet.swift:89-93`. */
    val showLengthError: Boolean
        get() = newPassword.isNotEmpty() && !passwordValid

    /** Inline validation flag matching iOS `ForgotPasswordSheet.swift:89-93`. */
    val showMatchError: Boolean
        get() = !showLengthError && confirmPassword.isNotEmpty() && !passwordsMatch

    companion object {
        const val RESET_CODE_LENGTH = 8
        const val MIN_PASSWORD_LENGTH = 8
        const val MAX_PASSWORD_LENGTH = 256
    }
}

sealed interface ForgotPasswordIntent {
    data class IdentifierChanged(
        val value: String,
    ) : ForgotPasswordIntent

    data class CodeChanged(
        val value: String,
    ) : ForgotPasswordIntent

    data class NewPasswordChanged(
        val value: String,
    ) : ForgotPasswordIntent

    data class ConfirmPasswordChanged(
        val value: String,
    ) : ForgotPasswordIntent

    data object RequestCodeClicked : ForgotPasswordIntent

    data object SubmitResetClicked : ForgotPasswordIntent

    data object DifferentAccountClicked : ForgotPasswordIntent

    data object Reset : ForgotPasswordIntent
}

sealed interface ForgotPasswordEffect {
    data class ShowErrorToast(
        val message: AuthToastMessage,
    ) : ForgotPasswordEffect
}

/**
 * Uppercase ASCII `A-Z` / `0-9` filter capped at 8 characters.
 * Exact parity with iOS `ForgotPasswordSheet.resetCode`.
 */
fun filterResetCode(raw: String): String =
    raw
        .uppercase()
        .filter { ch -> ch in 'A'..'Z' || ch in '0'..'9' }
        .take(ForgotPasswordUiState.RESET_CODE_LENGTH)
