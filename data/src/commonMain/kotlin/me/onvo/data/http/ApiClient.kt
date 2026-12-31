package me.onvo.data.http

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logger
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.plugins.plugin
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.client.utils.unwrapCancellationException
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.http.encodedPath
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import io.ktor.util.AttributeKey
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import me.onvo.core.error.AppError
import me.onvo.core.log.AppLogger
import me.onvo.data.api.Auth
import me.onvo.data.config.BaseUrlProvider
import me.onvo.data.session.AccessToken
import me.onvo.data.session.SessionSignals
import me.onvo.domain.session.LoginEnding
import me.onvo.domain.session.SessionGeneration
import me.onvo.platform.fingerprint.DeviceFingerprintGenerator
import me.onvo.platform.storage.SecureStorage

/** Keys persisted in [SecureStorage]. */
object StorageKeys {
    /**
     * onvo-new-api short-lived JWT access token (`TokenPair.access_token`). Sent as
     * `Authorization: Bearer <it>` on every authenticated request. Refreshed transparently by the
     * [ApiClientFactory] HttpSend interceptor on a `401 token_expired` (or `401 unauthorized` with
     * `details.refresh`).
     */
    const val ACCESS_TOKEN = "accessToken"

    /**
     * onvo-new-api refresh token (`TokenPair.refresh_token`). Single-use: each successful
     * `POST /v3/auth/refresh` returns a NEW pair and invalidates this one. Cleared (alongside
     * [ACCESS_TOKEN]) only when refresh is definitively rejected, never for an offline/5xx error.
     */
    const val REFRESH_TOKEN = "refreshToken"

    /** onvo-new-api `vuse` claim/value returned in every [TokenPair] and `/v3/auth/status`. */
    const val VUSE = "vuse"

    /** The token of a guest. Signing in or out leaves it: whoever comes back as a guest is the same guest. */
    const val GUEST_TOKEN = "guestToken"
    const val GUEST_VUSE = "guestVuse"
    const val GUEST_PASS = "play.guest"

    /**
     * LEGACY (v2) — kept so not-yet-migrated code still compiles. No longer written or read by the
     * `/v3` auth path. [AuthRepositoryImpl]'s old "isLoged" gate used this; the new contract gates
     * on [ACCESS_TOKEN] + [REFRESH_TOKEN] presence instead.
     */
    const val USER_TOKEN = "userToken"

    /** LEGACY (v2) — device bootstrap JWT from the removed `/token` bootstrap. Kept for compile-compat. */
    const val BOOTSTRAP_TOKEN = "bootstrapToken"

    /** LEGACY (v2) — device fingerprint. The `/v3` API drops the `X-Device-Fingerprint` header. */
    const val DEVICE_FINGERPRINT = "deviceFingerprint"
}

internal expect fun currentEpochMillis(): Long

/** Whose token a request carries. Requests without it belong to the member. */
internal val AuthMode = AttributeKey<Auth>("OnvoAuthMode")

/** Body of `POST /v3/auth/refresh`. */
@Serializable
private data class RefreshRequest(
    @SerialName("refresh_token") val refreshToken: String,
)

/** onvo-new-api `TokenPair` payload (refresh response is `{ "data": TokenPair }`). */
@Serializable
private data class RefreshTokenPair(
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("token_type") val tokenType: String? = null,
    @SerialName("expires_in") val expiresIn: Int? = null,
    val vuse: String? = null,
)

@Serializable
private data class RefreshEnvelope(
    val data: RefreshTokenPair? = null,
)

/** Answer of `POST /v3/auth/token`. */
@Serializable
private data class GuestEnvelope(
    val data: GuestTokenDto? = null,
)

@Serializable
private data class GuestTokenDto(
    val token: String? = null,
    val vuse: String? = null,
)

/** True for our own API. Upload permits go to other hosts, which must never see an account token. */
private fun Url.covers(url: URLBuilder): Boolean = url.host == host &&
    url.protocol == protocol &&
    url.port == port &&
    url.encodedPath.startsWith(encodedPath.trimEnd('/') + "/v3/")

/** Signs requests to the API with the token of the member, or of the guest where that is wanted. */
private fun authPlugin(
    secureStorage: SecureStorage,
    apiRoot: String,
) = createClientPlugin("OnvoAuthPlugin") {
    val base = Url(apiRoot)
    onRequest { req, _ ->
        if (!base.covers(req.url)) return@onRequest
        val mode = req.attributes.getOrNull(AuthMode) ?: Auth.User
        if (mode != Auth.None && req.headers[HttpHeaders.Authorization] == null) {
            secureStorage.getString(StorageKeys.ACCESS_TOKEN)?.takeIf { it.isNotEmpty() }?.let {
                req.header(HttpHeaders.Authorization, "Bearer $it")
            }
        }
        req.header(HttpHeaders.CacheControl, "no-store")
        req.header(HttpHeaders.Pragma, "no-cache")
    }
}

/** Presents the device's guest pass to the token endpoint only. The app also uses it for rooms. */
typealias GuestGrant = suspend (send: suspend (cookie: String?) -> HttpResponse) -> HttpResponse

class ApiClientFactory(
    private val engineFactory: HttpClientEngineFactory<*>,
    private val baseUrlProvider: BaseUrlProvider,
    private val secureStorage: SecureStorage,
    // Retained for Koin/constructor compatibility — the `/v3` API no longer uses a device
    // fingerprint, so this is intentionally unused. Left in place to avoid DI churn.
    @Suppress("unused") private val fingerprintGenerator: DeviceFingerprintGenerator,
    private val logger: AppLogger,
    /**
     * Header-only diagnostics in debug; bodies contain credentials and private messages and
     * are never logged. A release logs nothing: addresses name people and what they search for.
     */
    private val isDebug: Boolean = true,
    private val json: Json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
            encodeDefaults = true
            explicitNulls = false
            // onvo-new-api may return `null` for fields the DTOs model as non-null with a default;
            // coerce those nulls to the default instead of throwing.
            coerceInputValues = true
        },
    private val signals: SessionSignals = SessionSignals(),
    /** Says which app and device this is. */
    private val identity: ClientIdentity = ClientIdentity(),
    private val guestGrant: GuestGrant = { send -> send(null) },
) {
    /** Single-flight guard so concurrent 401s trigger at most one refresh round-trip. */
    private val refreshMutex = Mutex()
    private val guestMutex = Mutex()
    private var guestAskedAt = 0L
    private var refreshFailedAt = 0L
    private var refreshFailedStatus = 0
    private var refreshFailedGeneration = -1L

    fun create(): HttpClient {
        val apiRoot = baseUrlProvider.get().apiBaseUrl

        // Token grants and refreshes must never recurse through the auth interceptor below.
        // Created lazily so cold start does not allocate a second Ktor HttpClient pipeline until
        // a refresh or guest token mint is actually required.
        val refreshClient =
            lazy {
                HttpClient(engineFactory) {
                    expectSuccess = false
                    // The API never redirects. A network that does would get the tokens.
                    followRedirects = false
                    install(HttpTimeout) {
                        requestTimeoutMillis = 30_000
                        connectTimeoutMillis = 10_000
                        socketTimeoutMillis = 30_000
                    }
                    install(ContentNegotiation) { json(this@ApiClientFactory.json) }
                    install(identityPlugin(identity, apiRoot))
                    install(Logging) {
                        this.logger =
                            object : Logger {
                                override fun log(message: String) {
                                    this@ApiClientFactory.logger.debug(message, tag = "Ktor/refresh")
                                }
                            }
                        // The refresh request/response carry tokens — never log bodies, redact bearer.
                        level = if (isDebug) LogLevel.HEADERS else LogLevel.NONE
                        sanitizeHeader { name -> secretHeaders.any { name.equals(it, ignoreCase = true) } }
                    }
                }
            }

        return HttpClient(engineFactory) {
            expectSuccess = false
            followRedirects = false

            // HttpRequestRetry is installed BEFORE HttpTimeout so a timed-out attempt is itself
            // retryable (Ktor plugin install order = pipeline order; retry must wrap timeout).
            install(HttpRequestRetry) {
                retryOnExceptionIf(maxRetries = 2) { request, cause ->
                    request.method == HttpMethod.Get && cause.unwrapCancellationException() is kotlinx.io.IOException
                }
                exponentialDelay()
            }

            install(HttpTimeout) {
                requestTimeoutMillis = 30_000
                connectTimeoutMillis = 10_000
                socketTimeoutMillis = 30_000
            }

            install(ContentNegotiation) {
                json(this@ApiClientFactory.json)
            }

            install(Logging) {
                this.logger =
                    object : Logger {
                        override fun log(message: String) {
                            this@ApiClientFactory.logger.debug(message, tag = "Ktor")
                        }
                    }
                level = if (isDebug) LogLevel.HEADERS else LogLevel.NONE
                // A private play link is an access credential in the game path.
                filter { request -> !request.url.encodedPath.contains("/games/link_") }
                // Redact the bearer token so the access JWT never lands in logs.
                sanitizeHeader { name -> secretHeaders.any { name.equals(it, ignoreCase = true) } }
            }

            install(authPlugin(secureStorage, apiRoot))
            install(identityPlugin(identity, apiRoot))

            defaultRequest {
                contentType(ContentType.Application.Json)
                // Host root + the `/v3` version prefix; relative endpoint paths (e.g. "auth/login")
                // resolve under it.
                url(apiRoot + "v3/")
            }
        }.also { client ->
            client.coroutineContext[Job]?.invokeOnCompletion {
                if (refreshClient.isInitialized()) refreshClient.value.close()
            }
            // onvo-new-api refresh flow: on `401 token_expired` (or `401 unauthorized` with
            // details.refresh), single-flight `POST /v3/auth/refresh`, store the new pair, swap the
            // Authorization header, and re-execute the original request ONCE. On refresh failure,
            // clear tokens (logout). The refresh POST itself uses [refreshClient] so it never
            // recurses through this interceptor.
            client.plugin(HttpSend).intercept { request ->
                val base = Url(apiRoot)
                val isSigned = base.covers(request.url) && !request.url.encodedPath.endsWith("/auth/logout")
                if (isSigned) sign(request, refreshClient, apiRoot)
                val generation = SessionGeneration.current
                val call = execute(request)
                if (generation != SessionGeneration.current) throw CancellationException("Account changed")
                if (base.covers(request.url) && call.response.status.value == REGION_BLOCKED) signals.regionBlocked(true)
                val mode = request.attributes.getOrNull(AuthMode) ?: Auth.User
                if (!isSigned || mode == Auth.None || call.response.status != HttpStatusCode.Unauthorized) {
                    return@intercept call
                }
                val rawBody =
                    try {
                        call.response.bodyAsText()
                    } catch (t: Throwable) {
                        if (t is CancellationException) throw t
                        ""
                    }
                if (!shouldRefresh(rawBody) || request.attributes.contains(RefreshAttempted)) {
                    return@intercept call
                }
                val staleAccess =
                    request.headers[HttpHeaders.Authorization]?.removePrefix("Bearer ")?.trim()
                if (staleAccess == null) return@intercept call
                val newAccess = refreshTokens(refreshClient.value, apiRoot, staleAccess)
                if (newAccess.isNullOrEmpty()) {
                    call
                } else {
                    request.headers.remove(HttpHeaders.Authorization)
                    request.headers.append(HttpHeaders.Authorization, "Bearer $newAccess")
                    val retried = execute(request)
                    if (generation != SessionGeneration.current) throw CancellationException("Account changed")
                    retried
                }
            }
        }
    }

    /**
     * Puts the right token on a request that is about to leave.
     *
     * Pages that guests can read too answer an expired token as if nobody were signed in, without a
     * 401, so the token has to be renewed before. When that is not possible right now the old one
     * goes out: the server decides.
     */
    private suspend fun sign(
        request: HttpRequestBuilder,
        refreshClient: Lazy<HttpClient>,
        apiRoot: String,
    ) {
        val mode = request.attributes.getOrNull(AuthMode) ?: Auth.User
        if (mode == Auth.None) return
        val access = secureStorage.getString(StorageKeys.ACCESS_TOKEN)?.takeIf { it.isNotEmpty() }
        if (access != null) {
            if (AccessToken.read(access)?.isAboutToExpire(currentEpochMillis()) != true) return
            val renewed =
                try {
                    refreshTokens(refreshClient.value, apiRoot, access)
                } catch (_: RefreshUnavailable) {
                    request.attributes.put(RefreshAttempted, Unit)
                    access
                }
            request.headers.remove(HttpHeaders.Authorization)
            if (renewed != null) request.header(HttpHeaders.Authorization, "Bearer $renewed")
        } else if (mode == Auth.AnonOrUser && request.headers[HttpHeaders.Authorization] == null) {
            guestToken(refreshClient, apiRoot)?.let { request.header(HttpHeaders.Authorization, "Bearer $it") }
        }
    }

    /**
     * The token of a guest can not be refreshed, only replaced. All requests of a moment wait for one
     * new token, and a server that gives none is not asked again for a minute.
     */
    private suspend fun guestToken(
        client: Lazy<HttpClient>,
        apiRoot: String,
    ): String? = guestMutex.withLock {
        val known = secureStorage.getString(StorageKeys.GUEST_TOKEN)?.takeIf { it.isNotEmpty() }
        val now = currentEpochMillis()
        if (known != null && AccessToken.read(known)?.isAboutToExpire(now) != true) return@withLock known
        if (now - guestAskedAt < GUEST_PAUSE_MS) return@withLock null
        guestAskedAt = now
        try {
            val response =
                guestGrant { cookie ->
                    client.value.post {
                        url(apiRoot + "v3/auth/token")
                        contentType(ContentType.Application.Json)
                        if (cookie != null) header(HttpHeaders.Cookie, cookie)
                    }
                }
            val guest = if (response.status.isSuccess()) response.body<GuestEnvelope>().data else null
            val token = guest?.token?.takeIf { it.isNotEmpty() } ?: return@withLock null
            secureStorage.putString(StorageKeys.GUEST_TOKEN, token)
            guest.vuse?.let { secureStorage.putString(StorageKeys.GUEST_VUSE, it) }
            guestAskedAt = 0
            token
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (problem: Exception) {
            // Reset cooldown on transient offline/IO errors so launching offline can mint immediately once online.
            if (problem is kotlinx.io.IOException) guestAskedAt = 0
            logger.debug("No guest token: ${problem::class.simpleName}", tag = "Ktor")
            null
        }
    }

    /**
     * True if a 401 body signals a refreshable session: error code `token_expired`, OR
     * `unauthorized` with `details.refresh == true`.
     */
    private fun shouldRefresh(body: String): Boolean {
        if (body.isBlank()) return false
        return try {
            val error =
                ProbeJson
                    .decodeFromString<ProbeErrorEnvelope>(body)
                    .error ?: return false
            when (error.code) {
                "token_expired" -> true
                "unauthorized" -> error.details?.refresh == true
                else -> false
            }
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Single-flight refresh. If another caller already swapped in a fresh access token while we
     * waited on the mutex (i.e. the stored token != the stale one this request carried), reuse it
     * instead of spending the (single-use) refresh token again.
     */
    private suspend fun refreshTokens(
        refreshClient: HttpClient,
        apiRoot: String,
        staleAccess: String?,
    ): String? = refreshMutex.withLock {
        // The refresh token works once. A screen that closes while it is on its way must not lose the
        // answer, or the login would be over.
        withContext(NonCancellable) { refreshOnce(refreshClient, apiRoot, staleAccess) }
    }

    private suspend fun refreshOnce(
        refreshClient: HttpClient,
        apiRoot: String,
        staleAccess: String?,
    ): String? {
        val current = secureStorage.getString(StorageKeys.ACCESS_TOKEN)?.takeIf { it.isNotEmpty() }
        if (current != null && current != staleAccess) return current

        val refreshToken =
            secureStorage.getString(StorageKeys.REFRESH_TOKEN)?.takeIf { it.isNotEmpty() }
                ?: return null
        val generation = SessionGeneration.current
        val now = currentEpochMillis()
        if (refreshFailedGeneration == generation && now - refreshFailedAt < REFRESH_COOLDOWN_MS) {
            throw RefreshUnavailable(refreshFailedStatus)
        }
        return try {
            val response =
                refreshClient.post {
                    url(apiRoot + "v3/" + me.onvo.data.config.ApiV3.AuthRefresh)
                    contentType(ContentType.Application.Json)
                    setBody(RefreshRequest(refreshToken))
                }
            if (generation != SessionGeneration.current || secureStorage.getString(StorageKeys.REFRESH_TOKEN) != refreshToken) {
                throw CancellationException("Account changed during refresh")
            }
            if (response.status == HttpStatusCode.Unauthorized || response.status == HttpStatusCode.Forbidden) {
                val isBlocked = appError(response.status.value, response.bodyAsText()) is AppError.Auth.AccountLocked
                signals.loginEnded(if (isBlocked) LoginEnding.Blocked else LoginEnding.Expired)
                secureStorage.remove(StorageKeys.ACCESS_TOKEN)
                secureStorage.remove(StorageKeys.REFRESH_TOKEN)
                secureStorage.remove(StorageKeys.VUSE)
                refreshFailedAt = 0L
                SessionGeneration.advance()
                return null
            }
            if (response.status != HttpStatusCode.OK) throw RefreshUnavailable(response.status.value)
            val pair = response.body<RefreshEnvelope>().data ?: throw RefreshUnavailable(502)
            val newAccess = pair.accessToken?.takeIf { it.isNotEmpty() } ?: throw RefreshUnavailable(502)
            val newRefresh = pair.refreshToken?.takeIf { it.isNotEmpty() } ?: throw RefreshUnavailable(502)
            secureStorage.putString(StorageKeys.ACCESS_TOKEN, newAccess)
            secureStorage.putString(StorageKeys.REFRESH_TOKEN, newRefresh)
            pair.vuse?.takeIf { it.isNotEmpty() }?.let {
                secureStorage.putString(StorageKeys.VUSE, it)
            }
            refreshFailedAt = 0L
            newAccess
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            val err = (t as? RefreshUnavailable) ?: RefreshUnavailable(0, t)
            refreshFailedAt = currentEpochMillis()
            refreshFailedStatus = err.status
            refreshFailedGeneration = generation
            throw err
        }
    }

    private companion object {
        const val REGION_BLOCKED = 451
        const val GUEST_PAUSE_MS = 60_000L
        const val REFRESH_COOLDOWN_MS = 3_000L
        val RefreshAttempted = AttributeKey<Unit>("onvo.refreshAttempted")
        val secretHeaders = setOf(HttpHeaders.Authorization, HttpHeaders.Cookie, HttpHeaders.SetCookie)

        val ProbeJson =
            Json {
                ignoreUnknownKeys = true
                isLenient = true
            }
    }

    @Serializable
    private data class ProbeErrorEnvelope(
        val error: ProbeError? = null,
    )

    @Serializable
    private data class ProbeError(
        val code: String? = null,
        val details: ProbeDetails? = null,
    )

    @Serializable
    private data class ProbeDetails(
        val refresh: Boolean? = null,
    )
}
