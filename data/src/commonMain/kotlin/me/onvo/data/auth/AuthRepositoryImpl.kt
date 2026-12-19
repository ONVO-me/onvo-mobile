package me.onvo.data.auth

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.data.cache.ResponseCache
import me.onvo.data.config.ApiV3
import me.onvo.data.http.Envelope
import me.onvo.data.http.StorageKeys
import me.onvo.data.http.currentEpochMillis
import me.onvo.data.http.toAppError
import me.onvo.data.http.toAppErrorOrNull
import me.onvo.domain.auth.PasswordHasher
import me.onvo.domain.feature.auth.AuthState
import me.onvo.domain.feature.auth.AuthStrategy
import me.onvo.domain.feature.auth.LoginCandidate
import me.onvo.domain.feature.auth.SignupPayload
import me.onvo.domain.feature.profile.CurrentUser
import me.onvo.domain.repository.AuthRepository
import me.onvo.domain.session.SessionGeneration
import me.onvo.domain.session.SessionScopedCache
import me.onvo.platform.auth.AppleSignInLauncher
import me.onvo.platform.auth.AppleSignInResult
import me.onvo.platform.auth.OAuthLaunchResult
import me.onvo.platform.auth.WebOAuthLauncher
import me.onvo.platform.storage.SecureStorage

/**
 * onvo-new-api (`/v3`) implementation of [AuthRepository].
 *
 * Token model (replaces the legacy two-token/`X-Device-Fingerprint` scheme):
 *  - [StorageKeys.ACCESS_TOKEN] — short-lived bearer JWT, sent on every authenticated request.
 *  - [StorageKeys.REFRESH_TOKEN] — single-use refresh token; the [ApiClientFactory] HttpSend
 *    interceptor transparently spends it on a `401 token_expired` and stores the new pair. If the
 *    refresh fails the interceptor clears both tokens (the logout signal).
 *  - [StorageKeys.VUSE] — the `vuse` value returned with every token pair / status.
 *
 * login/register/refresh return ONLY a `TokenPair` (no user object); a [CurrentUser] is built by
 * calling `GET /v3/auth/status` after the tokens are stored.
 *
 * The [passwordHasher] is NO LONGER used in the request path — the `/v3` API takes the RAW password
 * (it hashes server-side). The dependency is retained only to avoid DI churn.
 */
class AuthRepositoryImpl(
    private val http: HttpClient,
    private val secureStorage: SecureStorage,
    @Suppress("unused") private val passwordHasher: PasswordHasher,
    private val webOAuth: WebOAuthLauncher,
    private val appleSignIn: AppleSignInLauncher,
    private val dispatchers: DispatcherProvider,
    // App-singleton caches holding per-user state — cleared on logout so the next account starts
    // clean (see [SessionScopedCache]). Defaults to empty so test/alternate constructions don't break.
    private val sessionCaches: List<SessionScopedCache> = emptyList(),
    private val responseCache: ResponseCache? = null,
    private val nowMillis: () -> Long = { currentEpochMillis() },
) : AuthRepository {
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

    private val scope = CoroutineScope(SupervisorJob() + dispatchers.io)
    private val restoreMutex = Mutex()
    private val anonMutex = Mutex()
    private var restoreTask: RestoreTask? = null
    private data class RestoreTask(val generation: Long, val result: Deferred<EmptyResult<AppError>>)

    /**
     * Reset-flow scratch state. The `/v3` reset is a 2-step server flow (request → submit
     * {identifier, code, new_password}), but the [AuthRepository] interface is 3-step
     * (requestPasswordReset → submitResetCode → changePassword). We stash the identifier from step 1
     * and the code from step 2, then complete everything in [changePassword]. See KDoc there.
     */
    private var pendingResetIdentifier: String? = null
    private var pendingResetCode: String? = null

    /**
     * Cold-start auth gate:
     *  - no ACCESS_TOKEN + no REFRESH_TOKEN → [AuthState.Anonymous] (login screen).
     *  - tokens present → [AuthState.Refreshing] while we hit `GET /v3/auth/status` (the refresh
     *    interceptor auto-handles an expired access token); → [AuthState.Authenticated] on success,
     *    definitive rejection → [AuthState.Anonymous], transient failure → [AuthState.RestoreFailed].
     */
    private val _authState: MutableStateFlow<AuthState> =
        MutableStateFlow(
            if (secureStorage.getString(StorageKeys.ACCESS_TOKEN).isNullOrEmpty() &&
                secureStorage.getString(StorageKeys.REFRESH_TOKEN).isNullOrEmpty()
            ) {
                AuthState.Anonymous
            } else {
                AuthState.Refreshing
            },
        )
    override val authState: StateFlow<AuthState> = _authState.asStateFlow()

    init {
        // Subscribe before any cold probe can revoke the saved session. Otherwise a late
        // subscription could drop the revocation as its first emission and leave Refreshing.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            SessionGeneration.state.drop(1).collect {
                if (secureStorage.getString(StorageKeys.ACCESS_TOKEN).isNullOrEmpty() && secureStorage.getString(StorageKeys.REFRESH_TOKEN).isNullOrEmpty()) {
                    sessionCaches.forEach { cache -> cache.clearSession() }
                    _authState.value = AuthState.Anonymous
                }
            }
        }
        if (_authState.value is AuthState.Refreshing) {
            // Register the shared task before returning from construction;
            // its HTTP work still runs on the injected IO dispatcher.
            scope.launch(start = CoroutineStart.UNDISPATCHED) { restoreSession() }
        }
    }

    /** One app-owned validation per identity boundary, shared by cold start and retry. */
    override suspend fun restoreSession(): EmptyResult<AppError> {
        val task = restoreMutex.withLock {
            val generation = SessionGeneration.current
            restoreTask?.takeIf { it.generation == generation && it.result.isActive }?.let { return@withLock it.result }
            if (!hasCredentials()) {
                if (_authState.value != AuthState.Anonymous) clearLocalSession()
                return AppResult.failure(AppError.Auth.SessionExpired())
            }
            restoreTask?.result?.cancel()
            _authState.value = AuthState.Refreshing
            scope.async(start = CoroutineStart.LAZY) { validateSavedSession(generation) }.also {
                restoreTask = RestoreTask(generation, it)
                it.start()
            }
        }
        // Cancelling a screen's await does not cancel the shared app-owned probe.
        return task.await()
    }

    private fun hasCredentials(): Boolean = !secureStorage.getString(StorageKeys.ACCESS_TOKEN).isNullOrEmpty()
        || !secureStorage.getString(StorageKeys.REFRESH_TOKEN).isNullOrEmpty()

    private suspend fun validateSavedSession(generation: Long): EmptyResult<AppError> {
        return try {
            val current = fetchStatus(allowOfflineFallback = true)
            if (generation != SessionGeneration.current) return AppResult.failure(AppError.Auth.SessionExpired())
            if (current == null || !hasCredentials()) {
                clearLocalSession()
                AppResult.failure(AppError.Auth.SessionExpired())
            } else {
                _authState.value = AuthState.Authenticated(current.user.id, current.user.username)
                AppResult.success(Unit)
            }
        } catch (t: Throwable) {
            if (t is kotlin.coroutines.cancellation.CancellationException) throw t
            if (generation == SessionGeneration.current) {
                if (hasCredentials()) _authState.value = AuthState.RestoreFailed else clearLocalSession()
            }
            AppResult.failure(t.toAppError())
        }
    }

    /**
     * Only a definitive auth rejection (401/403) returns null; transient failures retain credentials.
     * When [allowOfflineFallback] is true and a connectivity/network error occurs, serves the last
     * cached `GET auth/status` envelope from [responseCache] (never on HTTP errors).
     */
    private suspend fun fetchStatus(allowOfflineFallback: Boolean = false): CurrentUser? {
        val cacheKey = ResponseCache.cacheKey("GET", ApiV3.AuthStatus)
        val raw =
            try {
                val res = http.get { url(ApiV3.AuthStatus) }
                val body = res.bodyAsText()
                if (res.status.value == 401 || res.status.value == 403) return null
                if (res.toAppErrorOrNull(body) != null) {
                    throw HttpStatusUnavailableException("Status temporarily unavailable")
                }
                val parsed = decodeValidStatus(body)
                responseCache?.writeText(cacheKey, body)
                return parsed
            } catch (t: Throwable) {
                if (t is kotlin.coroutines.cancellation.CancellationException) throw t
                if (allowOfflineFallback && responseCache != null && ResponseCache.isNetworkThrowable(t)) {
                    responseCache.readText(cacheKey) ?: throw t
                } else {
                    throw t
                }
            }
        return decodeValidStatus(raw)
    }

    private fun decodeValidStatus(raw: String): CurrentUser {
        val status = json.decodeFromString<Envelope<StatusV3Dto>>(raw).data
            ?: throw io.ktor.utils.io.errors.IOException("Invalid status response")
        if (status.user.id.isBlank()) throw io.ktor.utils.io.errors.IOException("Invalid status identity")
        return status.toCurrentUser()
    }

    /** Internal marker distinguishing an HTTP 5xx/4xx from a transport-level network error. */
    private class HttpStatusUnavailableException(message: String) : Exception(message)

    override suspend fun ensureAnonToken(): AppResult<String, AppError> = anonMutex.withLock {
        val cached = secureStorage.getString(StorageKeys.ANON_TOKEN)?.takeIf { it.isNotEmpty() }
        if (cached != null) return@withLock AppResult.success(cached)
        mintAnonTokenLocked()
    }

    override suspend fun refreshAnonToken(): AppResult<String, AppError> = anonMutex.withLock {
        secureStorage.remove(StorageKeys.ANON_TOKEN)
        mintAnonTokenLocked()
    }

    private suspend fun mintAnonTokenLocked(): AppResult<String, AppError> = try {
        val res = http.post { url(ApiV3.AuthToken) }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val payload =
            json.decodeFromString<Envelope<AnonMintDto>>(raw).data
                ?: return AppResult.failure(AppError.Network.Serialization())
        val token = payload.token.takeIf { it.isNotEmpty() }
            ?: return AppResult.failure(AppError.Network.Serialization())
        secureStorage.putString(StorageKeys.ANON_TOKEN, token)
        if (payload.vuse.isNotEmpty()) {
            secureStorage.putString(StorageKeys.ANON_VUSE, payload.vuse)
        }
        AppResult.success(token)
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    @Serializable
    private data class AnonMintDto(
        val token: String = "",
        val vuse: String = "",
    )

    override suspend fun isUserRegistered(identifier: String): AppResult<Boolean, AppError> = try {
        val res =
            http.post {
                url(ApiV3.AuthExists)
                setBody(IdentifierBody(identifier))
            }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        val exists = json.decodeFromString<Envelope<ExistsDto>>(raw).data?.exists ?: false
        AppResult.success(exists)
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    /**
     * The legacy two-step login preview (`/v2/auth/check` returned a user card: name, avatar, …).
     *
     * The `/v3` API exposes only `POST /v3/auth/exists` → `{ exists }` — there is NO profile-preview
     * source. We return a minimal [LoginCandidate] (identifier echoed as both id + username, all
     * other fields null) when the account exists, or a failure when it doesn't.
     *
     * TODO(onvo-new-api): the two-step login preview has no backend source. Needs a new endpoint
     * (e.g. `GET /v3/users/by-identifier`) to restore the avatar/name preview, or the login UI
     * should collapse to a single identifier+password step.
     */
    override suspend fun lookupIdentifier(identifier: String): AppResult<LoginCandidate, AppError> =
        when (val exists = isUserRegistered(identifier)) {
            is AppResult.Success ->
                if (exists.value) {
                    AppResult.success(
                        LoginCandidate(
                            id = identifier,
                            username = identifier,
                            fullname = null,
                            avatarUrl = null,
                            email = null,
                            phone = null,
                        ),
                    )
                } else {
                    AppResult.failure(AppError.Network.ClientError(404, "No account for that identifier"))
                }
            is AppResult.Failure -> AppResult.failure(exists.error)
        }

    override suspend fun login(strategy: AuthStrategy): AppResult<CurrentUser, AppError> = try {
        when (strategy) {
            is AuthStrategy.EmailPassword -> loginWithPassword(strategy)
            is AuthStrategy.Apple -> {
                val userBody =
                    strategy.fullName?.trim()?.takeIf { it.isNotEmpty() }?.let { full ->
                        val parts = full.split(Regex("\\s+"), limit = 2)
                        AppleSignInUserBody(
                            name =
                                AppleSignInNameBody(
                                    firstName = parts.firstOrNull().orEmpty(),
                                    lastName = parts.getOrNull(1).orEmpty(),
                                ),
                        )
                    }
                loginWithTokenPair(
                    ApiV3.AuthApple,
                    AppleSignInBody(identityToken = strategy.identityToken, user = userBody),
                    "apple",
                )
            }
            AuthStrategy.Google -> loginWithOAuth(ApiV3.AuthGoogleUrl, "google")
            AuthStrategy.Twitter -> loginWithOAuth(ApiV3.AuthTwitterUrl, "twitter")
        }
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    private suspend fun loginWithPassword(strategy: AuthStrategy.EmailPassword): AppResult<CurrentUser, AppError> {
        val generation = SessionGeneration.current
        val res =
            http.post {
                url(ApiV3.AuthLogin)
                // RAW password — the `/v3` API hashes server-side. Do NOT call passwordHasher.
                setBody(LoginBody(identifier = strategy.identifier, password = strategy.password))
            }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { err ->
            // 401 → wrong credentials (mapper returns SessionExpired for a 401 `unauthorized`).
            return if (err is AppError.Auth.SessionExpired) {
                AppResult.failure(AppError.Auth.InvalidCredentials(cause = err.cause))
            } else {
                AppResult.failure(err)
            }
        }
        return completeWithTokenPair(raw, providerName = "email", generation = generation)
    }

    private suspend fun loginWithTokenPair(
        endpoint: String,
        body: Any,
        provider: String,
    ): AppResult<CurrentUser, AppError> {
        val generation = SessionGeneration.current
        val res =
            http.post {
                url(endpoint)
                setBody(body)
            }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        return completeWithTokenPair(raw, providerName = provider, generation = generation)
    }

    /** The server handles the provider callback. Bind the app redirect to this sign-in. */
    @OptIn(kotlin.uuid.ExperimentalUuidApi::class)
    private suspend fun loginWithOAuth(urlEndpoint: String, provider: String): AppResult<CurrentUser, AppError> {
        val generation = SessionGeneration.current
        val nonce = kotlin.uuid.Uuid.random().toString()
        val urlRes = http.get {
            url(urlEndpoint)
            parameter("return_url", "onvo://oauth/$provider/callback?nonce=$nonce")
        }
        val urlRaw = urlRes.bodyAsText()
        urlRes.toAppErrorOrNull(urlRaw)?.let { return AppResult.failure(it) }
        val authUrl =
            json.decodeFromString<Envelope<OAuthUrlDto>>(urlRaw).data?.url
                ?: return AppResult.failure(AppError.Auth.OAuthFailed(provider))
        return when (val launch = webOAuth.launch(authUrl, callbackScheme = "onvo")) {
            OAuthLaunchResult.Cancelled -> AppResult.failure(AppError.Auth.OAuthCancelled())
            is OAuthLaunchResult.Failed -> AppResult.failure(AppError.Auth.OAuthFailed(provider))
            is OAuthLaunchResult.Completed -> {
                if (launch.nonce != nonce || launch.ott.length !in 16..128 || SessionGeneration.current != generation) {
                    return AppResult.failure(AppError.Auth.OAuthFailed(provider))
                }
                val res = http.post {
                    url(ApiV3.AuthOttExchange)
                    setBody(OttExchangeBody(launch.ott))
                }
                val raw = res.bodyAsText()
                res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
                completeWithTokenPair(raw, providerName = provider, generation = generation)
            }
        }
    }

    /** Parse a `{data: TokenPair}` body, persist tokens, then GET status → [CurrentUser] → Authenticated. */
    private suspend fun completeWithTokenPair(
        rawBody: String,
        providerName: String,
        generation: Long,
    ): AppResult<CurrentUser, AppError> {
        if (generation != SessionGeneration.current) return AppResult.failure(AppError.Auth.SessionExpired())
        val pair =
            json.decodeFromString<Envelope<TokenPairDto>>(rawBody).data
                ?: return AppResult.failure(AppError.Auth.OAuthFailed(provider = providerName))
        storeTokens(pair)
        val current =
            fetchStatus()
                ?: return AppResult.failure(AppError.Auth.SessionExpired())
        _authState.value = AuthState.Authenticated(current.user.id, current.user.username)
        return AppResult.success(current)
    }

    private fun storeTokens(pair: TokenPairDto) {
        sessionCaches.forEach { it.clearSession() }
        responseCache?.clearSession()
        secureStorage.putString(StorageKeys.ACCESS_TOKEN, pair.accessToken)
        secureStorage.putString(StorageKeys.REFRESH_TOKEN, pair.refreshToken)
        if (pair.vuse.isNotEmpty()) secureStorage.putString(StorageKeys.VUSE, pair.vuse) else secureStorage.remove(StorageKeys.VUSE)
        if (pair.expiresIn > 0) {
            val expirySeconds = (nowMillis() / 1000L) + pair.expiresIn.toLong()
            secureStorage.putString(StorageKeys.ACCESS_EXPIRY, expirySeconds.toString())
        } else {
            secureStorage.remove(StorageKeys.ACCESS_EXPIRY)
        }
        SessionGeneration.advance()
    }

    override suspend fun loginWithApple(): AppResult<CurrentUser, AppError> = try {
        when (val result = appleSignIn.launch()) {
            is AppleSignInResult.Success ->
                login(
                    AuthStrategy.Apple(
                        identityToken = result.identityToken,
                        email = result.email,
                        fullName = result.fullName,
                    ),
                )
            AppleSignInResult.Cancelled -> AppResult.failure(AppError.Auth.OAuthCancelled())
            AppleSignInResult.NotSupportedOnPlatform ->
                AppResult.failure(AppError.Auth.NotSupportedOnPlatform(provider = "apple"))
            is AppleSignInResult.Failed ->
                AppResult.failure(AppError.Auth.OAuthFailed(provider = "apple", cause = RuntimeException(result.message)))
        }
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    /**
     * `POST /v3/auth/register`. The signup form now collects an explicit [SignupPayload.username]
     * (the `/v3` `RegisterBody` requires `^[a-zA-Z0-9_]{2,30}$`, gated client-side before submit);
     * [SignupPayload.name] maps to the optional `display_name`. A 409 conflict is classified into
     * [AppError.Auth.EmailAlreadyTaken] vs [AppError.Auth.UsernameAlreadyTaken] so the UI can tell
     * the user which field to change (no more silent numeric-suffix retry — the user owns the handle).
     */
    override suspend fun signup(payload: SignupPayload): AppResult<CurrentUser, AppError> = try {
        when (val result = registerOnce(payload, payload.username)) {
            is AppResult.Success -> result
            is AppResult.Failure -> {
                val err = result.error
                // 409 conflict — figure out whether it's the username or the email that's taken.
                if (err is AppError.Network.Conflict) {
                    val msg = err.message?.lowercase().orEmpty()
                    if (msg.contains("email")) {
                        AppResult.failure(AppError.Auth.EmailAlreadyTaken(err.cause))
                    } else {
                        AppResult.failure(AppError.Auth.UsernameAlreadyTaken(err.cause))
                    }
                } else {
                    result
                }
            }
        }
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    private suspend fun registerOnce(
        payload: SignupPayload,
        username: String,
    ): AppResult<CurrentUser, AppError> {
        val generation = SessionGeneration.current
        val res =
            http.post {
                url(ApiV3.AuthRegister)
                setBody(
                    RegisterBody(
                        username = username,
                        email = payload.email,
                        // RAW password — `/v3` validates 8..256 and hashes server-side.
                        password = payload.password,
                        displayName = payload.name.ifBlank { null },
                    ),
                )
            }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
        return completeWithTokenPair(raw, providerName = "email", generation = generation)
    }

    override suspend fun logout(): EmptyResult<AppError> = logout(allDevices = false)

    override suspend fun logout(allDevices: Boolean): EmptyResult<AppError> {
        val access = secureStorage.getString(StorageKeys.ACCESS_TOKEN)
        // Hide private state synchronously, before the best-effort revocation round-trip.
        clearLocalSession()
        return try {
            if (!access.isNullOrBlank()) http.post {
                url(ApiV3.AuthLogout)
                header(HttpHeaders.Authorization, "Bearer $access")
                setBody(LogoutBody(allDevices = allDevices.takeIf { it }))
            }
            AppResult.success(Unit)
        } catch (t: Throwable) {
            if (t is kotlin.coroutines.cancellation.CancellationException) throw t
            AppResult.success(Unit)
        }
    }

    private fun clearTokens() {
        secureStorage.remove(StorageKeys.ACCESS_TOKEN)
        secureStorage.remove(StorageKeys.REFRESH_TOKEN)
        secureStorage.remove(StorageKeys.VUSE)
        secureStorage.remove(StorageKeys.ACCESS_EXPIRY)
    }

    private fun clearLocalSession() {
        clearTokens()
        SessionGeneration.advance()
        sessionCaches.forEach { it.clearSession() }
        responseCache?.clearSession()
        _authState.value = AuthState.Anonymous
    }

    /**
     * Password reset is reshaped from the 3-step [AuthRepository] interface onto the `/v3` 2-step
     * server flow:
     *  - [requestPasswordReset] → `POST /v3/auth/reset/request` AND stashes the identifier.
     *  - [submitResetCode] → stashes the code and returns success OPTIMISTICALLY (the `/v3` API does
     *    NOT verify the code alone — it verifies code + new password together on submit).
     *  - [changePassword] → `POST /v3/auth/reset/submit { identifier, code, new_password }`, which
     *    actually completes the reset; a wrong/expired code surfaces HERE as a 401.
     */
    override suspend fun requestPasswordReset(identifier: String): EmptyResult<AppError> = try {
        pendingResetIdentifier = identifier
        pendingResetCode = null
        val res =
            http.post {
                url(ApiV3.AuthResetRequest)
                setBody(IdentifierBody(identifier))
            }
        // /v3 always returns 200 here (no account enumeration).
        res.toAppErrorOrNull()?.let { return AppResult.failure(it) }
        AppResult.success(Unit)
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    override suspend fun submitResetCode(code: String): EmptyResult<AppError> {
        // The `/v3` API can't verify a code without the new password — stash it; verification
        // happens in [changePassword] against /v3/auth/reset/submit.
        pendingResetCode = code
        return AppResult.success(Unit)
    }

    override suspend fun changePassword(newPassword: String): EmptyResult<AppError> {
        val identifier =
            pendingResetIdentifier
                ?: return AppResult.failure(AppError.Validation.Required("identifier"))
        val code =
            pendingResetCode
                ?: return AppResult.failure(AppError.Validation.Required("code"))
        return submitPasswordReset(identifier = identifier, code = code, newPassword = newPassword).also { result ->
            if (result is AppResult.Success) {
                pendingResetIdentifier = null
                pendingResetCode = null
            }
        }
    }

    override suspend fun submitPasswordReset(
        identifier: String,
        code: String,
        newPassword: String,
    ): EmptyResult<AppError> = try {
        val res =
            http.post {
                url(ApiV3.AuthResetSubmit)
                setBody(ResetSubmitBody(identifier = identifier, code = code, newPassword = newPassword))
            }
        val raw = res.bodyAsText()
        res.toAppErrorOrNull(raw)?.let { err ->
            // A wrong/expired code surfaces as a 401 here.
            return if (err is AppError.Auth.SessionExpired) {
                AppResult.failure(AppError.Auth.InvalidCredentials(cause = err.cause))
            } else {
                AppResult.failure(err)
            }
        }
        AppResult.success(Unit)
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    /**
     * Cancels the app-singleton [scope] (the cached-session validator launched in `init`). Wired via
     * Koin `onClose` so the coroutine is torn down on `koin.close()` (app shutdown / test teardown).
     */
    fun shutdown() {
        scope.cancel()
    }
}
