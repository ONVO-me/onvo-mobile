package me.onvo.domain.repository

import kotlinx.coroutines.flow.StateFlow
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.domain.feature.auth.AuthState
import me.onvo.domain.feature.auth.AuthStrategy
import me.onvo.domain.feature.auth.LoginCandidate
import me.onvo.domain.feature.auth.SignupPayload
import me.onvo.domain.feature.profile.CurrentUser

interface AuthRepository {
    val authState: StateFlow<AuthState>
    val sessionGeneration: kotlinx.coroutines.flow.StateFlow<Long>
        get() = me.onvo.domain.session.SessionGeneration.state

    suspend fun isUserRegistered(identifier: String): AppResult<Boolean, AppError>

    /** Step 1 of the RN two-step login: `POST /v2/auth/check` with `{ input }` → user preview. */
    suspend fun lookupIdentifier(identifier: String): AppResult<LoginCandidate, AppError>

    suspend fun login(strategy: AuthStrategy): AppResult<CurrentUser, AppError>

    /**
     * Task #98: orchestrates the Apple Sign-In flow end-to-end so the
     * presentation layer doesn't need to depend on `:platform`. Internally:
     *
     *   1. Launches the platform-native Apple credential picker via
     *      `AppleSignInLauncher` (which is `:platform`-resident).
     *   2. On success, constructs [AuthStrategy.Apple] with the real
     *      `identityToken` / `email` / `fullName` from the credential and
     *      delegates to [login].
     *   3. On cancel → returns `AppError.Auth.OAuthCancelled` (presentation
     *      decides whether to suppress the snackbar — RN does).
     *   4. On Desktop (no Sign in with Apple) → returns
     *      `AppError.Auth.NotSupportedOnPlatform`.
     *
     * Mirrors RN `utils/calls/auth.js#appleLogin` which fetches the Apple
     * credential then POSTs `/v2/auth/apple`.
     */
    suspend fun loginWithApple(): AppResult<CurrentUser, AppError>

    suspend fun signup(payload: SignupPayload): AppResult<CurrentUser, AppError>

    suspend fun restoreSession(): EmptyResult<AppError> = AppResult.success(Unit)

    /** Ensures an anonymous "ONVO Guest" session token exists (`POST /v3/auth/token`). */
    suspend fun ensureAnonToken(): AppResult<String, AppError> = AppResult.success("")

    /** Forces a fresh anonymous guest token mint (`POST /v3/auth/token`). */
    suspend fun refreshAnonToken(): AppResult<String, AppError> = ensureAnonToken()

    suspend fun logout(): EmptyResult<AppError>

    suspend fun logout(allDevices: Boolean): EmptyResult<AppError> = logout()

    suspend fun requestPasswordReset(identifier: String): EmptyResult<AppError>

    suspend fun submitResetCode(code: String): EmptyResult<AppError>

    suspend fun changePassword(newPassword: String): EmptyResult<AppError>

    /** Direct 2-step `/v3/auth/reset/submit` call without intermediate stashed state. */
    suspend fun submitPasswordReset(
        identifier: String,
        code: String,
        newPassword: String,
    ): EmptyResult<AppError> = AppResult.failure(AppError.Network.ClientError(501, "Password reset unavailable"))
}
