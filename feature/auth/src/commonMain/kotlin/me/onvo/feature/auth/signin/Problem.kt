package me.onvo.feature.auth.signin

import kotlin.math.ceil
import kotlin.time.DurationUnit
import me.onvo.core.error.AppError
import me.onvo.core.error.isOffline
import me.onvo.core.error.retryAfter
import me.onvo.core.error.status
import me.onvo.domain.account.LoginFailure
import me.onvo.domain.account.RegistrationFailure
import me.onvo.domain.account.SignInProvider

/** Why a step cannot go on. The text stands under its field. */
sealed interface Problem {
    data object Empty : Problem

    data object IdentifierMissing : Problem

    data class UnknownAccount(val identifier: String) : Problem

    data class Login(val failure: LoginFailure) : Problem

    data object UsernameInvalid : Problem

    data object UsernameTaken : Problem

    data object NameInvalid : Problem

    data object EmailInvalid : Problem

    data object EmailTaken : Problem

    data object PasswordShort : Problem

    data object PasswordsDiffer : Problem

    data object CodeWrong : Problem

    data object CodeIncomplete : Problem

    data object CodeNotSent : Problem

    data object Limited : Problem

    /** Asked too often, and the server says for how long. */
    data class Wait(val minutes: Int) : Problem

    data object Offline : Problem

    data object Unreachable : Problem

    /** No mail can be sent at the moment. */
    data object MailDown : Problem

    /** The server refused for a reason that this step cannot know. */
    data object Refused : Problem

    companion object {
        fun of(failure: RegistrationFailure): Problem =
            when (failure) {
                RegistrationFailure.UsernameInvalid -> UsernameInvalid
                RegistrationFailure.UsernameTaken -> UsernameTaken
                RegistrationFailure.EmailInvalid -> EmailInvalid
                RegistrationFailure.EmailTaken -> EmailTaken
                RegistrationFailure.PasswordInvalid -> PasswordShort
                RegistrationFailure.NameInvalid -> NameInvalid
                RegistrationFailure.MailDown -> MailDown
                RegistrationFailure.Limited -> Limited
                RegistrationFailure.Offline -> Offline
                RegistrationFailure.Other -> Refused
            }

        /** For requests that can only fail on the way. */
        fun of(error: AppError): Problem {
            val wait = error.retryAfter
            return when {
                error is AppError.Network.RateLimited && wait != null ->
                    Wait(ceil(wait.toDouble(DurationUnit.MINUTES)).toInt().coerceAtLeast(1))
                error is AppError.Network.RateLimited -> Limited
                error.isOffline -> Offline
                else -> Unreachable
            }
        }

        /** For requests that send a mail. */
        fun ofMail(error: AppError): Problem =
            when {
                error.status == 503 -> MailDown
                else -> of(error).let { if (it == Unreachable) CodeNotSent else it }
            }
    }
}

/** A problem belongs to the text it was about. Changing the text makes it go away. */
data class Complaint(
    val problem: Problem,
    val about: String,
) {
    override fun toString() = "Complaint($problem)"
}

/** Failures of Google, Apple and X. They have no field, so they show as a message. */
enum class ProviderFailure {
    Unavailable, NotStarted, Refused, Suspended, Limited, Offline;

    companion object {
        /** Null when the person stopped it, which is no failure. */
        fun of(error: AppError): ProviderFailure? =
            when {
                error is AppError.Auth.OAuthCancelled -> null
                error is AppError.Auth.AccountLocked -> Suspended
                error is AppError.Network.RateLimited -> Limited
                error.isOffline -> Offline
                error is AppError.Auth.NotSupportedOnPlatform || error is AppError.NotAvailableOnPlatform -> Unavailable
                error.status == 503 -> Unavailable
                error is AppError.Auth -> Refused
                else -> NotStarted
            }
    }
}

/** The buttons that help when an account has no password. */
val Problem?.otherWays: List<SignInProvider>
    get() = ((this as? Problem.Login)?.failure as? LoginFailure.UseProvider)?.providers.orEmpty()
