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
import io.ktor.client.statement.bodyAsText
import io.ktor.client.utils.unwrapCancellationException
import io.ktor.http.ContentType
import io.ktor.http.DEFAULT_PORT
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.http.encodedPath
import io.ktor.serialization.kotlinx.json.json
import io.ktor.util.AttributeKey
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import me.onvo.core.log.AppLogger
import me.onvo.data.config.ApiV3
import me.onvo.data.config.BaseUrlProvider
import me.onvo.domain.session.SessionGeneration
import me.onvo.platform.fingerprint.DeviceFingerprintGenerator
import me.onvo.platform.storage.SecureStorage

/** Keys persisted in [SecureStorage]. */
object StorageKeys {
    /**
     * onvo-new-api short-lived JWT access token (`TokenPair.access_token`). Sent as
     * `Authorization: Bearer <it>` on every authenticated request. Refreshed proactively from
     * [ACCESS_EXPIRY] or transparently on a `401 token_expired` (or `401 unauthorized` with
     * `details.refresh`).
     */
    const val ACCESS_TOKEN = "accessToken"

    /**
     * onvo-new-api refresh token (`TokenPair.refresh_token`). Single-use: each successful
     * `POST /v3/auth/refresh` returns a NEW pair and invalidates this one. Cleared (alongside
     * [ACCESS_TOKEN] and [ACCESS_EXPIRY]) only when refresh is definitively rejected, never for an
     * offline/5xx error.
     */
    const val REFRESH_TOKEN = "refreshToken"

    /** onvo-new-api `vuse` claim/value returned in every [TokenPair] and `/v3/auth/status`. */
    const val VUSE = "vuse"

    /** Access-token expiry timestamp as epoch SECONDS string (matches iOS Keychain migration §5.2). */
    const val ACCESS_EXPIRY = "accessExpiry"

    /** Anonymous "ONVO Guest" bearer JWT minted via `POST /v3/auth/token`. */
    const val ANON_TOKEN = "anonToken"

    /** Anonymous guest `vuse` returned alongside [ANON_TOKEN]. */
    const val ANON_VUSE = "anonVuse"

    /**
     * LEGACY (v2) — kept so not-yet-migrated code still compiles. No longer written or read by the
     * `/v3` auth path.
     */
    const val USER_TOKEN = "userToken"

    /** LEGACY (v2) — device bootstrap JWT from the removed `/token` bootstrap. Kept for compile-compat. */
    const val BOOTSTRAP_TOKEN = "bootstrapToken"

    /** LEGACY (v2) — device fingerprint. The `/v3` API drops the `X-Device-Fingerprint` header. */
    const val DEVICE_FINGERPRINT = "deviceFingerprint"
}

/** Optional per-request override indicating whether anonymous guest auth is permitted. */
val AnonAuthAllowedKey = AttributeKey<Boolean>("OnvoAnonAuthAllowed")

internal expect fun currentEpochMillis(): Long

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

@Serializable
private data class AnonTokenResponseDto(
    val token: String? = null,
    val vuse: String? = null,
)

@Serializable
private data class AnonTokenEnvelope(
    val data: AnonTokenResponseDto? = null,
)

/**
 * Determines whether a `/v3/` endpoint accepts anonymous guest tokens (`auth: .anonOrUser` in iOS).
 */
internal fun isAnonAllowedRoute(
    method: HttpMethod,
    encodedPath: String,
): Boolean {
    val idx = encodedPath.indexOf("/v3/")
    if (idx < 0) return false
    val rel = encodedPath.substring(idx + 4).trimEnd('/')
    return when (method) {
        HttpMethod.Get -> {
            when {
                rel == "auth/google/url" || rel == "auth/twitter/url" -> true
                rel == "posts" -> true
                rel.startsWith("posts/category/") -> true
                rel.startsWith("posts/") -> {
                    val tail = rel.removePrefix("posts/")
                    // Single post/thread GET posts/{id} only; exclude inbox, sent, bookmarks, comments, likers, reposters.
                    !tail.contains('/') &&
                        tail != "inbox" &&
                        tail != "sent" &&
                        tail != "bookmarks" &&
                        tail != "comments"
                }
                rel.startsWith("users/") && rel.endsWith("/posts") && rel.count { it == '/' } == 2 -> true
                rel == "users/search" -> true
                rel.startsWith("users/") -> {
                    val tail = rel.removePrefix("users/")
                    !tail.contains('/') && tail != "suggested"
                }
                rel == "stories" -> true
                rel.startsWith("stories/") -> {
                    val tail = rel.removePrefix("stories/")
                    !tail.contains('/') && tail != "viewers" && tail != "views"
                }
                else -> false
            }
        }
        HttpMethod.Post -> rel == "messages" || rel == "stories/views"
        else -> false
    }
}

private fun isUnauthenticatedAuthRoute(encodedPath: String): Boolean {
    val idx = encodedPath.indexOf("/v3/")
    if (idx < 0) return false
    val rel = encodedPath.substring(idx + 4).trimEnd('/')
    return rel == "auth/login" ||
        rel == "auth/register" ||
        rel == "auth/register/start" ||
        rel == "auth/register/verify" ||
        rel == "auth/register/resend" ||
        rel == "auth/refresh" ||
        rel == "auth/logout" ||
        rel == "auth/token" ||
        rel == "auth/apple" ||
        rel == "auth/ott/exchange" ||
        rel == "auth/exists" ||
        rel == "auth/reset/request" ||
        rel == "auth/reset/submit"
}

private fun HttpRequestBuilder.isSameApiOrigin(base: Url): Boolean {
    val effectivePort = if (url.port == DEFAULT_PORT) url.protocol.defaultPort else url.port
    return url.host == base.host &&
        url.protocol == base.protocol &&
        effectivePort == base.port &&
        url.encodedPath.startsWith(base.encodedPath.trimEnd('/') + "/v3/")
}

/**
 * Adds `Authorization: Bearer <access_token>` (or `<anon_token>` for anon-allowed routes when
 * logged out) to every outgoing `/v3/` request. Never attaches credentials to third-party hosts
 * (e.g. Oblien CDN upload permits).
 */
private fun authPlugin(
    secureStorage: SecureStorage,
    apiRoot: String,
) = createClientPlugin("OnvoAuthPlugin") {
    val base = Url(apiRoot)
    onRequest { req, _ ->
        if (req.isSameApiOrigin(base)) {
            if (req.headers[HttpHeaders.Authorization] == null) {
                val userToken = secureStorage.getString(StorageKeys.ACCESS_TOKEN)?.takeIf { it.isNotEmpty() }
                if (userToken != null) {
                    req.header(HttpHeaders.Authorization, "Bearer $userToken")
                } else {
                    val allowAnon =
                        req.attributes.getOrNull(AnonAuthAllowedKey)
                            ?: isAnonAllowedRoute(req.method, req.url.encodedPath)
                    if (allowAnon) {
                        secureStorage.getString(StorageKeys.ANON_TOKEN)?.takeIf { it.isNotEmpty() }?.let { anon ->
                            req.header(HttpHeaders.Authorization, "Bearer $anon")
                        }
                    }
                }
            }
            req.header(HttpHeaders.CacheControl, "no-store")
            req.header(HttpHeaders.Pragma, "no-cache")
        }
    }
}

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
     * are never logged. Release logging is restricted to method/status metadata.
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
    private val nowMillis: () -> Long = { currentEpochMillis() },
) {
    /** Single-flight guard so concurrent 401s / proactive refreshes trigger at most one refresh round-trip. */
    private val refreshMutex = Mutex()

    /** Single-flight guard so concurrent unauthenticated requests mint at most one anon token. */
    private val anonMutex = Mutex()

    fun create(): HttpClient {
        val apiRoot = baseUrlProvider.get().apiBaseUrl

        // Plugin-free client used ONLY for `POST /v3/auth/refresh` and `POST /v3/auth/token` so
        // token maintenance calls never recurse through authPlugin / the HttpSend interceptor.
        val refreshClient =
            HttpClient(engineFactory) {
                expectSuccess = false
                install(HttpTimeout) {
                    requestTimeoutMillis = 30_000
                    connectTimeoutMillis = 10_000
                    socketTimeoutMillis = 30_000
                }
                install(ContentNegotiation) { json(this@ApiClientFactory.json) }
                install(Logging) {
                    this.logger =
                        object : Logger {
                            override fun log(message: String) {
                                this@ApiClientFactory.logger.debug(message, tag = "Ktor/refresh")
                            }
                        }
                    // The refresh request/response carry tokens — never log bodies, redact bearer.
                    level = if (isDebug) LogLevel.HEADERS else LogLevel.INFO
                    sanitizeHeader { name -> name == HttpHeaders.Authorization }
                }
            }

        return HttpClient(engineFactory) {
            expectSuccess = false
            followRedirects = false

            // HttpRequestRetry is installed BEFORE HttpTimeout so a timed-out attempt is itself
            // retryable (Ktor plugin install order = pipeline order; retry must wrap timeout).
            install(HttpRequestRetry) {
                retryOnExceptionIf(maxRetries = 2) { request, cause ->
                    request.method == HttpMethod.Get &&
                        cause.unwrapCancellationException() is io.ktor.utils.io.errors.IOException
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
                level = if (isDebug) LogLevel.HEADERS else LogLevel.INFO
                // Redact the bearer token so the access JWT never lands in logs.
                sanitizeHeader { name -> name == HttpHeaders.Authorization }
            }

            install(authPlugin(secureStorage, apiRoot))

            defaultRequest {
                contentType(ContentType.Application.Json)
                // Host root + the `/v3` version prefix; relative endpoint paths (e.g. "auth/login")
                // resolve under it.
                url(apiRoot + "v3/")
            }
        }.also { client ->
            val base = Url(apiRoot)
            client.plugin(HttpSend).intercept { request ->
                val generation = SessionGeneration.current
                val isApiRequest = request.isSameApiOrigin(base)
                val isUnauthRoute = isApiRequest && isUnauthenticatedAuthRoute(request.url.encodedPath)
                val allowAnon =
                    isApiRequest &&
                        (
                            request.attributes.getOrNull(AnonAuthAllowedKey)
                                ?: isAnonAllowedRoute(request.method, request.url.encodedPath)
                        )
                val hasUserSession =
                    !secureStorage.getString(StorageKeys.ACCESS_TOKEN).isNullOrEmpty() ||
                        !secureStorage.getString(StorageKeys.REFRESH_TOKEN).isNullOrEmpty()

                // 1. Proactive refresh when accessExpiry is within PROACTIVE_REFRESH_MARGIN_SECONDS.
                if (isApiRequest && !isUnauthRoute && hasUserSession && isAccessExpiringSoon()) {
                    val staleAccess = secureStorage.getString(StorageKeys.ACCESS_TOKEN)?.takeIf { it.isNotEmpty() }
                    val refreshed =
                        try {
                            refreshTokens(refreshClient, apiRoot, staleAccess)
                        } catch (t: Throwable) {
                            if (t is CancellationException) throw t
                            // Transient offline/5xx error during proactive refresh: let the request
                            // proceed so offline cache fallbacks can still serve cached data.
                            null
                        }
                    if (!refreshed.isNullOrEmpty()) {
                        request.headers.remove(HttpHeaders.Authorization)
                        request.headers.append(HttpHeaders.Authorization, "Bearer $refreshed")
                    }
                }

                // 2. Guest/anon token mint on demand for anon-allowed routes when signed out.
                var usedAnonToken: String? = null
                if (isApiRequest && allowAnon && !hasUserSession) {
                    val existingAnon =
                        request.headers[HttpHeaders.Authorization]?.removePrefix("Bearer ")?.trim()
                            ?: secureStorage.getString(StorageKeys.ANON_TOKEN)?.takeIf { it.isNotEmpty() }
                    if (existingAnon != null) {
                        usedAnonToken = existingAnon
                        if (request.headers[HttpHeaders.Authorization] == null) {
                            request.headers.append(HttpHeaders.Authorization, "Bearer $existingAnon")
                        }
                    } else {
                        val minted =
                            try {
                                ensureAnonToken(refreshClient, apiRoot)
                            } catch (t: Throwable) {
                                if (t is CancellationException) throw t
                                null
                            }
                        if (!minted.isNullOrEmpty()) {
                            usedAnonToken = minted
                            request.headers.remove(HttpHeaders.Authorization)
                            request.headers.append(HttpHeaders.Authorization, "Bearer $minted")
                        }
                    }
                }

                val call = execute(request)
                if (generation != SessionGeneration.current) throw CancellationException("Account changed")
                if (!isApiRequest || isUnauthRoute) return@intercept call
                if (call.response.status != HttpStatusCode.Unauthorized) {
                    return@intercept call
                }

                // 3. Anon token 401 -> single-flight re-mint via POST /v3/auth/token and retry ONCE.
                if (allowAnon && !hasUserSession && usedAnonToken != null) {
                    val freshAnon =
                        try {
                            refreshAnonToken(refreshClient, apiRoot, staleAnon = usedAnonToken)
                        } catch (t: Throwable) {
                            if (t is CancellationException) throw t
                            null
                        }
                    return@intercept if (freshAnon.isNullOrEmpty()) {
                        call
                    } else {
                        request.headers.remove(HttpHeaders.Authorization)
                        request.headers.append(HttpHeaders.Authorization, "Bearer $freshAnon")
                        execute(request)
                    }
                }

                // 4. User token 401 -> single-flight POST /v3/auth/refresh and retry ONCE.
                val rawBody =
                    try {
                        call.response.bodyAsText()
                    } catch (t: Throwable) {
                        if (t is CancellationException) throw t
                        ""
                    }
                if (!shouldRefresh(rawBody)) {
                    return@intercept call
                }
                val staleAccess =
                    request.headers[HttpHeaders.Authorization]?.removePrefix("Bearer ")?.trim()
                val newAccess = refreshTokens(refreshClient, apiRoot, staleAccess)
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

    private fun isAccessExpiringSoon(): Boolean {
        val refreshToken = secureStorage.getString(StorageKeys.REFRESH_TOKEN)?.takeIf { it.isNotEmpty() }
            ?: return false
        if (refreshToken.isEmpty()) return false
        val expirySeconds = secureStorage.getString(StorageKeys.ACCESS_EXPIRY)?.toLongOrNull() ?: return false
        val nowSeconds = nowMillis() / 1000L
        return nowSeconds >= expirySeconds - PROACTIVE_REFRESH_MARGIN_SECONDS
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
     * Single-flight user token refresh. If another caller already swapped in a fresh access token
     * while we waited on the mutex (`current != staleAccess`), reuse it instead of spending the
     * single-use refresh token again.
     */
    private suspend fun refreshTokens(
        refreshClient: HttpClient,
        apiRoot: String,
        staleAccess: String?,
    ): String? = refreshMutex.withLock {
        val current = secureStorage.getString(StorageKeys.ACCESS_TOKEN)?.takeIf { it.isNotEmpty() }
        if (current != null && current != staleAccess) return@withLock current

        val refreshToken =
            secureStorage.getString(StorageKeys.REFRESH_TOKEN)?.takeIf { it.isNotEmpty() }
                ?: return@withLock null
        val generation = SessionGeneration.current
        try {
            val response =
                refreshClient.post {
                    url(apiRoot + "v3/" + ApiV3.AuthRefresh)
                    contentType(ContentType.Application.Json)
                    setBody(RefreshRequest(refreshToken))
                }
            if (generation != SessionGeneration.current || secureStorage.getString(StorageKeys.REFRESH_TOKEN) != refreshToken) {
                throw CancellationException("Account changed during refresh")
            }
            if (response.status == HttpStatusCode.Unauthorized || response.status == HttpStatusCode.Forbidden) {
                secureStorage.remove(StorageKeys.ACCESS_TOKEN)
                secureStorage.remove(StorageKeys.REFRESH_TOKEN)
                secureStorage.remove(StorageKeys.VUSE)
                secureStorage.remove(StorageKeys.ACCESS_EXPIRY)
                SessionGeneration.advance()
                return@withLock null
            }
            if (response.status != HttpStatusCode.OK) {
                throw io.ktor.utils.io.errors.IOException("Session refresh temporarily unavailable")
            }
            val pair =
                response.body<RefreshEnvelope>().data
                    ?: throw io.ktor.utils.io.errors.IOException("Invalid refresh response")
            val newAccess =
                pair.accessToken?.takeIf { it.isNotEmpty() }
                    ?: throw io.ktor.utils.io.errors.IOException("Invalid refresh response")
            val newRefresh =
                pair.refreshToken?.takeIf { it.isNotEmpty() }
                    ?: throw io.ktor.utils.io.errors.IOException("Invalid refresh response")
            secureStorage.putString(StorageKeys.ACCESS_TOKEN, newAccess)
            secureStorage.putString(StorageKeys.REFRESH_TOKEN, newRefresh)
            pair.vuse?.takeIf { it.isNotEmpty() }?.let {
                secureStorage.putString(StorageKeys.VUSE, it)
            }
            val expiresIn = pair.expiresIn ?: 0
            if (expiresIn > 0) {
                val expirySeconds = (nowMillis() / 1000L) + expiresIn.toLong()
                secureStorage.putString(StorageKeys.ACCESS_EXPIRY, expirySeconds.toString())
            } else {
                secureStorage.remove(StorageKeys.ACCESS_EXPIRY)
            }
            newAccess
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            throw io.ktor.utils.io.errors.IOException("Session refresh temporarily unavailable", t)
        }
    }

    /** Single-flight anonymous guest token mint (`POST /v3/auth/token`). */
    private suspend fun ensureAnonToken(
        refreshClient: HttpClient,
        apiRoot: String,
    ): String? = anonMutex.withLock {
        val current = secureStorage.getString(StorageKeys.ANON_TOKEN)?.takeIf { it.isNotEmpty() }
        if (current != null) return@withLock current
        mintAnonTokenLocked(refreshClient, apiRoot)
    }

    /** Single-flight anonymous token re-mint after a 401 on an anon-allowed route. */
    private suspend fun refreshAnonToken(
        refreshClient: HttpClient,
        apiRoot: String,
        staleAnon: String,
    ): String? = anonMutex.withLock {
        val current = secureStorage.getString(StorageKeys.ANON_TOKEN)?.takeIf { it.isNotEmpty() }
        if (current != null && current != staleAnon) return@withLock current
        secureStorage.remove(StorageKeys.ANON_TOKEN)
        mintAnonTokenLocked(refreshClient, apiRoot)
    }

    private suspend fun mintAnonTokenLocked(
        refreshClient: HttpClient,
        apiRoot: String,
    ): String? {
        val response =
            refreshClient.post {
                url(apiRoot + "v3/" + ApiV3.AuthToken)
                contentType(ContentType.Application.Json)
            }
        if (response.status != HttpStatusCode.OK) return null
        val payload = response.body<AnonTokenEnvelope>().data ?: return null
        val token = payload.token?.takeIf { it.isNotEmpty() } ?: return null
        secureStorage.putString(StorageKeys.ANON_TOKEN, token)
        payload.vuse?.takeIf { it.isNotEmpty() }?.let {
            secureStorage.putString(StorageKeys.ANON_VUSE, it)
        }
        return token
    }

    companion object {
        const val PROACTIVE_REFRESH_MARGIN_SECONDS: Long = 60L

        private val ProbeJson =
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
