package me.onvo.domain.account

import kotlin.time.Instant
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult

/**
 * Signing in and up, signing out, and letting other ONVO apps in. Who is signed in then shows in
 * [me.onvo.domain.session.SessionStore].
 *
 * Failures carry the server's reason. [LoginFailure], [RegistrationFailure] and [CodeFailure] read
 * it into something a screen can explain.
 */
interface AuthRepository {
    // Signing in

    /** Whether somebody has this username, mail address or phone number. */
    suspend fun exists(identifier: String): AppResult<Boolean, AppError>

    suspend fun signIn(
        identifier: String,
        password: String,
    ): EmptyResult<AppError>

    /** The providers that work on this device with this server. */
    val providers: List<SignInProvider>

    /**
     * Opens the page of the provider in the browser and waits for the way back. The answer is not
     * signed in yet: a new account may choose its name first, and then [install] takes it over.
     *
     * Fails with [AppError.Auth.OAuthCancelled] when the person closed the page.
     */
    suspend fun open(provider: SignInProvider): AppResult<PendingLogin, AppError>

    /** Gives a new account another name than the one the server chose. */
    suspend fun chooseUsername(
        login: PendingLogin,
        username: String,
    ): EmptyResult<AppError>

    suspend fun install(login: PendingLogin): EmptyResult<AppError>

    // A new account. It starts to exist with the right code.

    suspend fun startRegistration(
        username: String,
        email: String,
        password: String,
        displayName: String? = null,
    ): AppResult<PendingRegistration, AppError>

    suspend fun confirmRegistration(
        registration: PendingRegistration,
        code: String,
    ): EmptyResult<AppError>

    /** The same code again, to the same address. It does not get more time. */
    suspend fun resendRegistrationCode(registration: PendingRegistration): EmptyResult<AppError>

    /** A registration that still waits for its code, also after the app was closed. */
    fun pendingRegistration(): PendingRegistration?

    fun forgetRegistration()

    // Passwords and mail

    /** Sends a code and a link. The answer is the same for accounts that do not exist. */
    suspend fun requestPasswordReset(identifier: String): EmptyResult<AppError>

    /** Every session of the account is over afterwards. */
    suspend fun resetPassword(
        proof: ResetProof,
        newPassword: String,
    ): EmptyResult<AppError>

    /** Confirms the mail address with the token of the link. */
    suspend fun verifyEmail(token: String): EmptyResult<AppError>

    suspend fun resendVerificationEmail(): EmptyResult<AppError>

    // The end of a login

    /**
     * Ends the login on this device at once, and tells the server.
     *
     * The value is false when nobody knows whether the server heard it. Then other devices may
     * still be signed in although [everywhere] was asked for.
     */
    suspend fun signOut(everywhere: Boolean = false): AppResult<Boolean, AppError>

    // Others

    /**
     * Lets another ONVO app sign in as this account. Returns the address that brings the person
     * back to it, with a code that works once and for two minutes.
     */
    suspend fun approve(request: AuthorizeRequest): AppResult<String, AppError>
}

/** A login that a provider vouched for and that this app has not taken over yet. */
interface PendingLogin {
    val provider: SignInProvider

    /** The name the server chose for an account that was just created. Null for an older account. */
    val newUsername: String?
}

/** A sign-up that waits for the code from a mail. Kept in secure storage, never shown or logged. */
class PendingRegistration(
    val token: String,
    val email: String,
    val expiresAt: Instant,
) {
    override fun equals(other: Any?): Boolean = other is PendingRegistration && other.token == token && other.expiresAt == expiresAt

    override fun hashCode(): Int = token.hashCode()

    override fun toString(): String = "PendingRegistration"
}

/** What proves that a password may be replaced. */
sealed interface ResetProof {
    /** From the link in the mail. */
    class Token(
        val token: String,
    ) : ResetProof

    /** Typed from the mail. */
    class Code(
        val code: String,
        val identifier: String?,
    ) : ResetProof
}
