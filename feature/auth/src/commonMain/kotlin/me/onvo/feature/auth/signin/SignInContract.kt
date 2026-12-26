package me.onvo.feature.auth.signin

import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import me.onvo.domain.account.AuthRules
import me.onvo.domain.account.PendingRegistration
import me.onvo.domain.account.SignInProvider
import me.onvo.feature.auth.recovery.RecoveryField
import me.onvo.feature.auth.recovery.RecoveryState
import me.onvo.navigation.SignInReason

/** Whether a username can still be had, as far as the device knows. */
enum class NameStatus { Unknown, Checking, Free, Taken }

data class SignInState(
    /** Null on the first start of the app. */
    val reason: SignInReason? = null,
    /** The questions so far. The last one is on the screen, and without any the first page is. */
    val path: ImmutableList<SignInStep> = persistentListOf(),
    val ways: ImmutableList<SignInProvider> = persistentListOf(),
    /** How somebody signed in here the last time: a provider or [SignInMemory.EMAIL]. */
    val lastWay: String? = null,
    val face: KnownFace? = null,
    val identifier: String = "",
    val password: Secret = Secret(),
    val username: String = "",
    val name: String = "",
    val newPassword: Secret = Secret(),
    val code: Secret = Secret(),
    val nameStatus: NameStatus = NameStatus.Unknown,
    /** Usernames to tap. */
    val ideas: ImmutableList<String> = persistentListOf(),
    val isBusy: Boolean = false,
    /** Another mail is on its way, which can take a while. */
    val isResending: Boolean = false,
    /** The provider whose page is open or whose answer is being checked. */
    val running: SignInProvider? = null,
    /** The password manager asks which login to use. */
    val isChoosingSaved: Boolean = false,
    /** The server did not say whether the account exists, because it was asked too often. */
    val isUnsure: Boolean = false,
    /** A password was just replaced with a code from a mail. */
    val hasRecovered: Boolean = false,
    /** The registration that waits for its code. */
    val registration: PendingRegistration? = null,
    val hasExpired: Boolean = false,
    val resendAt: Instant = Instant.DISTANT_PAST,
    /** The name the server gave to a new account. Its owner may change it now. */
    val givenHandle: String? = null,
    val handle: String = "",
    val recovery: RecoveryState = RecoveryState(),
    /** The login is taken over by the app. Nothing can be tapped any more. */
    val isDone: Boolean = false,
    private val complaints: Map<SignInStep, Complaint> = emptyMap(),
) {
    val step: SignInStep? get() = path.lastOrNull()

    /** Something is being asked, so no second thing can start. */
    val isAtWork: Boolean get() = isBusy || running != null || isDone || recovery.isBusy

    /** Closing the sheet now would lose typed answers. */
    val isPrecious: Boolean get() = isDone || path.any { it.isPrecious }

    /** The address the way the server knows it. */
    val account: String get() = AuthRules.identifier(identifier)

    /** Offers a new account only where there is an address for it. */
    val canCreateAccount: Boolean get() = isUnsure && AuthRules.isEmail(account)

    val canUseName: Boolean get() = AuthRules.isName(name)

    val strength: PasswordStrength get() = PasswordStrength.of(newPassword.text, listOf(username, account))

    fun isExpired(now: Instant): Boolean = hasExpired || registration.let { it == null || it.expiresAt <= now }

    /** Seconds until the code stops working. */
    fun secondsLeft(now: Instant): Int = registration?.let { AuthRules.secondsLeft(it.expiresAt, now) } ?: 0

    /** Seconds until another mail can be sent. */
    fun secondsToResend(now: Instant): Int = AuthRules.secondsLeft(resendAt, now)

    /** What to say under the field of a step. Null once the text has changed. */
    fun problem(step: SignInStep): Problem? = complaints[step]?.takeIf { it.about == text(step) }?.problem

    private fun text(step: SignInStep): String =
        when (step) {
            SignInStep.Identifier -> identifier
            SignInStep.Password -> password.text
            SignInStep.Username -> username
            SignInStep.Name -> name
            SignInStep.NewPassword -> newPassword.text
            SignInStep.Code -> code.text
            SignInStep.Handle -> handle
            SignInStep.Recover, SignInStep.RecoverCode -> ""
        }

    internal fun complain(problem: Problem, at: SignInStep) = copy(complaints = complaints + (at to Complaint(problem, text(at))))

    internal fun content(at: SignInStep) = copy(complaints = complaints - at)
}

sealed interface SignInIntent {
    /** Changes the text of the question on the screen, or of another one. */
    data class Type(val step: SignInStep, val text: String) : SignInIntent {
        override fun toString() = "Type($step)"
    }

    data class TypeRecovery(val field: RecoveryField, val text: String) : SignInIntent {
        override fun toString() = "TypeRecovery($field)"
    }

    /** The main button of the question on the screen. */
    data object Next : SignInIntent

    /** One question back. Asks to leave on the first page. */
    data object Back : SignInIntent

    /** The cross of the sheet, or looking around first. */
    data object Leave : SignInIntent

    data class Start(val provider: SignInProvider) : SignInIntent

    data object StartWithEmail : SignInIntent

    data object ContinueAsFace : SignInIntent

    data object ForgetFace : SignInIntent

    data object ForgotPassword : SignInIntent

    data object CreateAccount : SignInIntent

    data class PickIdea(val username: String) : SignInIntent

    data object SkipName : SignInIntent

    data object Resend : SignInIntent

    /** After the code stopped working. */
    data object StartAgain : SignInIntent

    data object UseAnotherEmail : SignInIntent

    /** Back to the code that was on its way when the app closed. */
    data object Resume : SignInIntent

    data object Discard : SignInIntent

    data object KeepHandle : SignInIntent

    data object SendRecoveryAgain : SignInIntent

    data object ChangeRecoveryAccount : SignInIntent
}

sealed interface SignInEffect {
    /** The app has the login. The shell closes the sheet and runs what the person wanted. */
    data class Done(val isNew: Boolean) : SignInEffect

    data object Leave : SignInEffect

    /** Something was refused under a field. */
    data object Refused : SignInEffect

    data class ProviderFailed(val failure: ProviderFailure, val provider: SignInProvider) : SignInEffect

    data object MailSent : SignInEffect

    data class MailNotSent(val problem: Problem) : SignInEffect
}
