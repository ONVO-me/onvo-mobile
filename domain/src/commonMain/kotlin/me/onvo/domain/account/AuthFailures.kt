package me.onvo.domain.account

import me.onvo.core.error.AppError
import me.onvo.core.error.isOffline
import me.onvo.core.error.status

/** Why a password did not work. */
sealed interface LoginFailure {
    data object WrongPassword : LoginFailure

    /** The account has no password, only these providers. */
    data class UseProvider(
        val providers: List<SignInProvider>,
        val canReset: Boolean,
    ) : LoginFailure

    data object NoCredentials : LoginFailure

    data object Suspended : LoginFailure

    data object Limited : LoginFailure

    data object Offline : LoginFailure

    data object Other : LoginFailure

    companion object {
        fun of(error: AppError): LoginFailure {
            val refusal = error.refusal
            return when {
                error is AppError.Network.RateLimited -> Limited
                refusal?.code == "suspended" -> Suspended
                refusal?.reason == "invalid_password" -> WrongPassword
                refusal?.reason == "oauth_only" ->
                    UseProvider(
                        refusal.texts("providers").mapNotNull(SignInProvider::of),
                        canReset = refusal.flag("has_email") != false,
                    )
                refusal?.reason == "no_credentials" -> NoCredentials
                error is AppError.Auth.InvalidCredentials -> WrongPassword
                error.isOffline -> Offline
                else -> Other
            }
        }
    }
}

/** Why a new account was refused, and so which question to show again. */
enum class RegistrationFailure {
    UsernameInvalid,
    UsernameTaken,
    EmailInvalid,
    EmailTaken,
    PasswordInvalid,
    NameInvalid,

    /** The mail could not be sent. */
    MailDown,
    Limited,
    Offline,
    Other,
    ;

    companion object {
        fun of(error: AppError): RegistrationFailure {
            val refusal = error.refusal
            val words = refusal?.message.orEmpty()
            return when {
                error is AppError.Network.RateLimited -> Limited
                error.status == 503 -> MailDown
                error is AppError.Network.Conflict && words == "Username taken" -> UsernameTaken
                error is AppError.Network.Conflict && words == "Email taken" -> EmailTaken
                refusal?.field == "username" || words == "Invalid username" -> UsernameInvalid
                refusal?.field == "email" || words == "Invalid email" -> EmailInvalid
                refusal?.field == "password" -> PasswordInvalid
                refusal?.field == "display_name" -> NameInvalid
                error.isOffline -> Offline
                else -> Other
            }
        }
    }
}

/** Why the code of a sign-up did not work. */
sealed interface CodeFailure {
    data object Wrong : CodeFailure

    data object Expired : CodeFailure

    /** Somebody claimed the name or the address while the code was on its way. */
    data class Taken(
        val failure: RegistrationFailure,
    ) : CodeFailure

    data object Limited : CodeFailure

    data object Offline : CodeFailure

    data object Other : CodeFailure

    companion object {
        fun of(error: AppError): CodeFailure {
            val words = error.refusal?.message.orEmpty()
            return when {
                words.startsWith("Registration expired") -> Expired
                error is AppError.Network.RateLimited -> Limited
                error is AppError.Network.Conflict || words == "Invalid username" -> Taken(RegistrationFailure.of(error))
                error.status == 401 -> Wrong
                error.isOffline -> Offline
                else -> Other
            }
        }
    }
}
