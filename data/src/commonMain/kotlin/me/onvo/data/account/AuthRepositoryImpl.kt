package me.onvo.data.account

import io.ktor.client.HttpClient
import io.ktor.http.HttpMethod
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import me.onvo.core.error.AppError
import me.onvo.core.error.status
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.result.map
import me.onvo.core.result.mapError
import me.onvo.core.result.onSuccess
import me.onvo.data.api.Api
import me.onvo.data.api.Auth
import me.onvo.data.api.jsonBody
import me.onvo.domain.account.AuthRepository
import me.onvo.domain.account.AuthorizeRequest
import me.onvo.domain.account.PendingLogin
import me.onvo.domain.account.PendingRegistration
import me.onvo.domain.account.ResetProof
import me.onvo.domain.account.SignInProvider
import me.onvo.domain.session.SessionGeneration
import me.onvo.platform.auth.AppleSignInLauncher
import me.onvo.platform.auth.AppleSignInResult
import me.onvo.platform.auth.OAuthLaunchResult
import me.onvo.platform.auth.WebOAuthLauncher
import me.onvo.platform.storage.SecureStorage

class AuthRepositoryImpl(
    private val api: Api,
    http: HttpClient,
    storage: SecureStorage,
    private val tokens: LoginTokens,
    private val browser: WebOAuthLauncher,
    private val scope: CoroutineScope,
    private val now: () -> Instant = { Clock.System.now() },
    private val appleSignIn: AppleSignInLauncher? = null,
) : AuthRepository {
    private val borrowed = BorrowedLogin(http)
    private val registration = SavedRegistration(storage, now)

    // Signing in

    override suspend fun exists(identifier: String): AppResult<Boolean, AppError> =
        api.post("auth/exists", jsonBody("identifier" to identifier), auth = Auth.None) { it.flag("exists") }

    override suspend fun signIn(
        identifier: String,
        password: String,
    ): EmptyResult<AppError> {
        val login = SessionGeneration.current
        return api
            .post("auth/login", jsonBody("identifier" to identifier, "password" to password), auth = Auth.None) { it.tokens() }
            .mapError { if (it.status == 401) AppError.Auth.InvalidCredentials(it.cause, it.refusal) else it }
            .install(login)
    }

    /** Somebody may have signed in another way while the answer was on its way. */
    private fun AppResult<TokenPair, AppError>.install(login: Long): EmptyResult<AppError> = when (this) {
        is AppResult.Failure -> this
        is AppResult.Success ->
            if (login == SessionGeneration.current) {
                registration.forget()
                tokens.install(value)
                AppResult.success(Unit)
            } else {
                AppResult.failure(AppError.Auth.SessionExpired())
            }
    }

    // Native Sign in with Apple on iOS (App Store Guideline 4.8); web OAuth for Google/X on all platforms.
    override val providers: List<SignInProvider> =
        buildList {
            if (appleSignIn?.isAvailable == true) add(SignInProvider.Apple)
            add(SignInProvider.Google)
            add(SignInProvider.Twitter)
        }

    private class ProvidedLogin(
        override val provider: SignInProvider,
        val tokens: TokenPair,
        val login: Long,
        override val newUsername: String?,
    ) : PendingLogin {
        override fun toString(): String = "PendingLogin"
    }

    @OptIn(ExperimentalUuidApi::class)
    override suspend fun open(provider: SignInProvider): AppResult<PendingLogin, AppError> {
        if (provider !in providers) return AppResult.failure(AppError.Auth.NotSupportedOnPlatform(provider.wire))
        val login = SessionGeneration.current
        if (provider == SignInProvider.Apple) {
            val launcher =
                appleSignIn?.takeIf { it.isAvailable }
                    ?: return AppResult.failure(AppError.Auth.NotSupportedOnPlatform(provider.wire))
            val identityToken =
                when (val result = launcher.launch()) {
                    AppleSignInResult.Cancelled -> return AppResult.failure(AppError.Auth.OAuthCancelled())
                    AppleSignInResult.NotSupportedOnPlatform -> return AppResult.failure(AppError.Auth.NotSupportedOnPlatform(provider.wire))
                    is AppleSignInResult.Failed -> return AppResult.failure(AppError.Auth.OAuthFailed(provider.wire))
                    is AppleSignInResult.Success -> result.identityToken
                }
            return api
                .post("auth/apple", jsonBody("identity_token" to identityToken), auth = Auth.None) { it.tokens() }
                .map { pair -> ProvidedLogin(provider, pair, login, newUsername(pair)) }
        }
        // Another app can open our address too. The answer has to name this attempt.
        val attempt = Uuid.random().toString()
        val back = "onvo://oauth/${provider.wire}/callback?nonce=$attempt"
        val page =
            when (val answer = api.get("auth/${provider.wire}/url", "return_url" to back, auth = Auth.None) { it.text("url") }) {
                is AppResult.Failure -> return answer
                is AppResult.Success -> answer.value
            }
        if (!page.startsWith("https://")) return AppResult.failure(AppError.Auth.OAuthFailed(provider.wire))
        val ticket =
            when (val end = browser.launch(page, callbackScheme = "onvo")) {
                OAuthLaunchResult.Cancelled -> return AppResult.failure(AppError.Auth.OAuthCancelled())
                is OAuthLaunchResult.Failed -> return AppResult.failure(AppError.Auth.OAuthFailed(provider.wire))
                is OAuthLaunchResult.Completed -> end.ott.takeIf { end.nonce == attempt && it.length in TICKET }
            } ?: return AppResult.failure(AppError.Auth.OAuthFailed(provider.wire))
        return api
            .post("auth/ott/exchange", jsonBody("ott" to ticket), auth = Auth.None) { it.tokens() }
            .map { pair -> ProvidedLogin(provider, pair, login, newUsername(pair)) }
    }

    /**
     * The server does not say whether it has just made the account, so its age decides. When that
     * can not be read, signing in matters more than choosing a name.
     */
    private suspend fun newUsername(pair: TokenPair): String? {
        val account = borrowed.call(pair.access, HttpMethod.Get, "settings") { it.settings().account }
        val details = (account as? AppResult.Success)?.value ?: return null
        val age = details.createdAt?.let { now() - it } ?: return null
        return details.username.takeIf { age < NEW_ACCOUNT }
    }

    override suspend fun chooseUsername(
        login: PendingLogin,
        username: String,
    ): EmptyResult<AppError> {
        val pair = (login as ProvidedLogin).tokens
        return borrowed
            .call(pair.access, HttpMethod.Post, "settings/username", jsonBody("username" to username)) { }
            .mapError { if (it.status == 409) AppError.Auth.UsernameAlreadyTaken(it.cause, it.refusal) else it }
    }

    override suspend fun install(login: PendingLogin): EmptyResult<AppError> {
        login as ProvidedLogin
        return AppResult.success(login.tokens).install(login.login)
    }

    // A new account

    override suspend fun startRegistration(
        username: String,
        email: String,
        password: String,
        displayName: String?,
    ): AppResult<PendingRegistration, AppError> {
        val body = jsonBody("username" to username, "email" to email, "password" to password, "display_name" to displayName)
        return api
            .post("auth/register/start", body, auth = Auth.None) { answer ->
                PendingRegistration(
                    token = answer.text("reg_token") ?: answer.missing("reg_token"),
                    email = answer.text("email") ?: email,
                    expiresAt = now() + (answer.long("expires_in") ?: answer.missing("expires_in")).seconds,
                )
            }.onSuccess(registration::save)
    }

    override suspend fun confirmRegistration(
        registration: PendingRegistration,
        code: String,
    ): EmptyResult<AppError> {
        val login = SessionGeneration.current
        return api
            .post("auth/register/verify", jsonBody("reg_token" to registration.token, "code" to code), auth = Auth.None) { it.tokens() }
            .install(login)
    }

    override suspend fun resendRegistrationCode(registration: PendingRegistration): EmptyResult<AppError> =
        api.post("auth/register/resend", jsonBody("reg_token" to registration.token), auth = Auth.None)

    override fun pendingRegistration(): PendingRegistration? = registration.load()

    override fun forgetRegistration() = registration.forget()

    // Passwords and mail

    override suspend fun requestPasswordReset(identifier: String): EmptyResult<AppError> =
        api.post("auth/reset/request", jsonBody("identifier" to identifier), auth = Auth.None)

    override suspend fun resetPassword(
        proof: ResetProof,
        newPassword: String,
    ): EmptyResult<AppError> {
        val body =
            when (proof) {
                is ResetProof.Token -> jsonBody("token" to proof.token, "new_password" to newPassword)
                is ResetProof.Code -> jsonBody("code" to proof.code, "identifier" to proof.identifier, "new_password" to newPassword)
            }
        return api.post("auth/reset/submit", body, auth = Auth.None)
    }

    override suspend fun verifyEmail(token: String): EmptyResult<AppError> =
        api.post("auth/verify/submit", jsonBody("token" to token), auth = Auth.None)

    override suspend fun resendVerificationEmail(): EmptyResult<AppError> = api.post("auth/verify/request")

    // The end of a login

    override suspend fun signOut(everywhere: Boolean): AppResult<Boolean, AppError> {
        val access = tokens.access
        val refresh = tokens.refresh
        tokens.clear()
        // It has to reach the server also when the screen that asked for it is gone.
        val heard = scope.async { revoke(access, refresh, everywhere) }
        return AppResult.success(heard.await())
    }

    private suspend fun revoke(
        access: String?,
        refresh: String?,
        everywhere: Boolean,
    ): Boolean {
        val body = jsonBody("all_devices" to everywhere)
        if (access != null) {
            val answer = borrowed.call(access, HttpMethod.Post, "auth/logout", body) { }
            if (answer is AppResult.Success) return true
            if ((answer as AppResult.Failure).error.status != 401) return false
        }
        // The short token had run out, and the long one still opens the account.
        if (refresh == null) return access == null
        return when (
            val renewed =
                borrowed.call(
                    null,
                    HttpMethod.Post,
                    "auth/refresh",
                    jsonBody("refresh_token" to refresh),
                ) { it.tokens() }
        ) {
            is AppResult.Success -> borrowed.call(renewed.value.access, HttpMethod.Post, "auth/logout", body) { } is AppResult.Success
            // Refused: that login was over already.
            is AppResult.Failure -> !everywhere && renewed.error.status in setOf(401, 403)
        }
    }

    override suspend fun approve(request: AuthorizeRequest): AppResult<String, AppError> = api
        .post("auth/authorize", jsonBody("client_id" to request.clientId, "redirect_uri" to request.redirectUri)) { it.text("code") }
        .map(request::approval)

    private companion object {
        val NEW_ACCOUNT = 5.minutes
        val TICKET = 16..128
    }
}
