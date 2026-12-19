package me.onvo.data.auth

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.client.request.url
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.errors.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.log.AppLogger
import me.onvo.core.result.AppResult
import me.onvo.data.cache.CachedFileMeta
import me.onvo.data.cache.CachedFileRecord
import me.onvo.data.cache.ResponseCache
import me.onvo.data.cache.ResponseCacheStorage
import me.onvo.data.config.LocalBackend
import me.onvo.data.config.ProductionBackend
import me.onvo.data.config.StaticBaseUrlProvider
import me.onvo.data.http.ApiClientFactory
import me.onvo.data.http.StorageKeys
import me.onvo.domain.auth.PasswordHasher
import me.onvo.domain.feature.auth.AuthState
import me.onvo.platform.auth.AppleSignInLauncher
import me.onvo.platform.auth.AppleSignInResult
import me.onvo.platform.auth.OAuthLaunchResult
import me.onvo.platform.auth.WebOAuthLauncher
import me.onvo.platform.fingerprint.DeviceFingerprintGenerator
import me.onvo.platform.storage.SecureStorage

class AuthProactiveAndAnonTest {
    @Test
    fun proactiveRefreshRunsBeforeRequestWhenAccessExpiryWithinMargin() = runTest {
        // Run off runTest's virtual-time scheduler to avoid Ktor 3.5.0 HttpTimeout (KTOR-9656)
        // prematurely tripping against TestCoroutineScheduler virtual delays.
        withContext(Dispatchers.Default) {
            var refreshCalls = 0
            var targetCalls = 0
            var capturedAuth: String? = null
            val nowSec = 10_000L

            val storage =
                MapStorage().apply {
                    putString(StorageKeys.ACCESS_TOKEN, "OLD_ACCESS")
                    putString(StorageKeys.REFRESH_TOKEN, "OLD_REFRESH")
                    // Expires in 30s (< 60s margin) -> must refresh proactively before hitting target.
                    putString(StorageKeys.ACCESS_EXPIRY, (nowSec + 30L).toString())
                }

            val engineFactory =
                mockEngineFactory { path, auth ->
                    if (path.endsWith("/auth/refresh")) {
                        refreshCalls++
                        HttpStatusCode.OK to
                            """{"data":{"access_token":"FRESH_ACCESS","refresh_token":"FRESH_REFRESH","expires_in":900,"vuse":"v1"}}"""
                    } else {
                        targetCalls++
                        capturedAuth = auth
                        HttpStatusCode.OK to """{"data":{"ok":true}}"""
                    }
                }

            val client =
                ApiClientFactory(
                    engineFactory = engineFactory,
                    baseUrlProvider = StaticBaseUrlProvider(LocalBackend.forHost("localhost")),
                    secureStorage = storage,
                    fingerprintGenerator = FixedFingerprint(),
                    logger = SilentLogger(),
                    nowMillis = { nowSec * 1_000L },
                ).create()

            try {
                client.get { url("posts") }

                assertEquals(1, refreshCalls)
                assertEquals(1, targetCalls)
                assertEquals("Bearer FRESH_ACCESS", capturedAuth)
                assertEquals((nowSec + 900L).toString(), storage.getString(StorageKeys.ACCESS_EXPIRY))
            } finally {
                client.close()
            }
        }
    }

    @Test
    fun proactiveRefreshMatchesProductionHttpsDefaultPortOrigin() = runTest {
        withContext(Dispatchers.Default) {
            var refreshCalls = 0
            var capturedAuth: String? = null
            val nowSec = 15_000L

            val storage =
                MapStorage().apply {
                    putString(StorageKeys.ACCESS_TOKEN, "OLD_PROD")
                    putString(StorageKeys.REFRESH_TOKEN, "REF_PROD")
                    putString(StorageKeys.ACCESS_EXPIRY, (nowSec + 10L).toString())
                }

            val engineFactory =
                mockEngineFactory { path, auth ->
                    if (path.endsWith("/auth/refresh")) {
                        refreshCalls++
                        HttpStatusCode.OK to
                            """{"data":{"access_token":"NEW_PROD","refresh_token":"REF_PROD_2","expires_in":900}}"""
                    } else {
                        capturedAuth = auth
                        HttpStatusCode.OK to """{"data":{"ok":true}}"""
                    }
                }

            val client =
                ApiClientFactory(
                    engineFactory = engineFactory,
                    baseUrlProvider = StaticBaseUrlProvider(ProductionBackend.DEFAULT),
                    secureStorage = storage,
                    fingerprintGenerator = FixedFingerprint(),
                    logger = SilentLogger(),
                    nowMillis = { nowSec * 1_000L },
                ).create()

            try {
                client.get { url("posts") }
                assertEquals(1, refreshCalls)
                assertEquals("Bearer NEW_PROD", capturedAuth)
            } finally {
                client.close()
            }
        }
    }

    @Test
    fun singleFlightProactiveRefreshDeduplicatesConcurrentRequests() = runTest {
        withContext(Dispatchers.Default) {
            var refreshCalls = 0
            val nowSec = 20_000L
            val storage =
                MapStorage().apply {
                    putString(StorageKeys.ACCESS_TOKEN, "EXPIRING")
                    putString(StorageKeys.REFRESH_TOKEN, "REF_1")
                    putString(StorageKeys.ACCESS_EXPIRY, (nowSec - 5L).toString())
                }
            val engineFactory =
                mockEngineFactory { path, _ ->
                    if (path.endsWith("/auth/refresh")) {
                        refreshCalls++
                        HttpStatusCode.OK to
                            """{"data":{"access_token":"FRESH","refresh_token":"REF_2","expires_in":900}}"""
                    } else {
                        HttpStatusCode.OK to """{"data":{"ok":true}}"""
                    }
                }
            val client =
                ApiClientFactory(
                    engineFactory = engineFactory,
                    baseUrlProvider = StaticBaseUrlProvider(LocalBackend.forHost("localhost")),
                    secureStorage = storage,
                    fingerprintGenerator = FixedFingerprint(),
                    logger = SilentLogger(),
                    nowMillis = { nowSec * 1_000L },
                ).create()

            try {
                (1..5).map { async { client.get { url("posts") } } }.awaitAll()
                assertEquals(1, refreshCalls)
            } finally {
                client.close()
            }
        }
    }

    @Test
    fun anonTokenMintsOnDemandAndRefreshesOn401ForAnonAllowedRoutes() = runTest {
        withContext(Dispatchers.Default) {
            var tokenMintCalls = 0
            var postsCalls = 0
            val seenHeaders = mutableListOf<String?>()
            val storage = MapStorage()

            val engineFactory =
                mockEngineFactory { path, auth ->
                    when {
                        path.endsWith("/auth/token") -> {
                            tokenMintCalls++
                            HttpStatusCode.OK to """{"data":{"token":"ANON_$tokenMintCalls","vuse":"av_$tokenMintCalls"}}"""
                        }
                        path.endsWith("/posts") -> {
                            postsCalls++
                            seenHeaders += auth
                            if (postsCalls == 1) {
                                HttpStatusCode.Unauthorized to """{"error":{"code":"token_expired"}}"""
                            } else {
                                HttpStatusCode.OK to """{"data":{"items":[],"has_more":false}}"""
                            }
                        }
                        else -> HttpStatusCode.OK to """{"data":{}}"""
                    }
                }

            val client =
                ApiClientFactory(
                    engineFactory = engineFactory,
                    baseUrlProvider = StaticBaseUrlProvider(LocalBackend.forHost("localhost")),
                    secureStorage = storage,
                    fingerprintGenerator = FixedFingerprint(),
                    logger = SilentLogger(),
                ).create()

            try {
                val res = client.get { url("posts") }
                assertEquals(HttpStatusCode.OK, res.status)
                assertEquals(2, tokenMintCalls)
                assertEquals(2, postsCalls)
                assertEquals(listOf<String?>("Bearer ANON_1", "Bearer ANON_2"), seenHeaders)
                assertEquals("ANON_2", storage.getString(StorageKeys.ANON_TOKEN))
                assertEquals("av_2", storage.getString(StorageKeys.ANON_VUSE))
            } finally {
                client.close()
            }
        }
    }

    @Test
    fun offlineAuthStatusFallsBackToCacheAndPreservesAnonOnLogout() = runTest {
        withContext(Dispatchers.Default) {
            val storage =
                MapStorage().apply {
                    putString(StorageKeys.ACCESS_TOKEN, "ACCESS_1")
                    putString(StorageKeys.REFRESH_TOKEN, "REFRESH_1")
                    putString(StorageKeys.VUSE, "user_vuse")
                    putString(StorageKeys.ACCESS_EXPIRY, "9999999999")
                    putString(StorageKeys.ANON_TOKEN, "ANON_KEEP")
                    putString(StorageKeys.ANON_VUSE, "anon_keep_vuse")
                }
            val cache = ResponseCache(secureStorage = storage, storage = MemoryCacheStorage(), nowMillis = { 1_000L })
            var offline = false
            val engineFactory =
                object : HttpClientEngineFactory<MockEngineConfig> {
                    override fun create(block: MockEngineConfig.() -> Unit): HttpClientEngine = MockEngine { request ->
                        if (offline) throw IOException("no internet")
                        when {
                            request.url.encodedPath.endsWith("/auth/status") ->
                                respond(
                                    content = """{"data":{"user":{"id":"77","username":"offline_user"},"vuse":"user_vuse"}}""",
                                    status = HttpStatusCode.OK,
                                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                                )
                            else ->
                                respond(
                                    content = """{"data":{"ok":true}}""",
                                    status = HttpStatusCode.OK,
                                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                                )
                        }
                    }
                }
            val http =
                ApiClientFactory(
                    engineFactory = engineFactory,
                    baseUrlProvider = StaticBaseUrlProvider(LocalBackend.forHost("localhost")),
                    secureStorage = storage,
                    fingerprintGenerator = FixedFingerprint(),
                    logger = SilentLogger(),
                ).create()
            val dispatchers =
                object : DispatcherProvider {
                    override val main: CoroutineDispatcher = Dispatchers.Default
                    override val io: CoroutineDispatcher = Dispatchers.Default
                    override val default: CoroutineDispatcher = Dispatchers.Default
                    override val unconfined: CoroutineDispatcher = Dispatchers.Default
                }
            val noOpHasher =
                object : PasswordHasher {
                    override fun hash(plaintext: String): String = plaintext
                }

            try {
                // 1. Online restore caches auth/status
                val onlineRepo =
                    AuthRepositoryImpl(
                        http = http,
                        secureStorage = storage,
                        passwordHasher = noOpHasher,
                        webOAuth = NoWebOAuth(),
                        appleSignIn = NoAppleSignIn(),
                        dispatchers = dispatchers,
                        responseCache = cache,
                    )
                assertIs<AppResult.Success<Unit>>(onlineRepo.restoreSession())
                assertEquals(AuthState.Authenticated("77", "offline_user"), onlineRepo.authState.value)
                onlineRepo.shutdown()

                // 2. Cold start while offline restores from ResponseCache
                offline = true
                val offlineRepo =
                    AuthRepositoryImpl(
                        http = http,
                        secureStorage = storage,
                        passwordHasher = noOpHasher,
                        webOAuth = NoWebOAuth(),
                        appleSignIn = NoAppleSignIn(),
                        dispatchers = dispatchers,
                        responseCache = cache,
                    )
                assertIs<AppResult.Success<Unit>>(offlineRepo.restoreSession())
                assertEquals(AuthState.Authenticated("77", "offline_user"), offlineRepo.authState.value)

                // 3. Logout clears user tokens + expiry + ResponseCache, keeps anon token
                assertIs<AppResult.Success<Unit>>(offlineRepo.logout())
                assertNull(storage.getString(StorageKeys.ACCESS_TOKEN))
                assertNull(storage.getString(StorageKeys.ACCESS_EXPIRY))
                assertEquals("ANON_KEEP", storage.getString(StorageKeys.ANON_TOKEN))
                assertEquals("anon_keep_vuse", storage.getString(StorageKeys.ANON_VUSE))
                offlineRepo.shutdown()
            } finally {
                http.close()
            }
        }
    }

    private fun mockEngineFactory(
        handler: (path: String, authHeader: String?) -> Pair<HttpStatusCode, String>,
    ): HttpClientEngineFactory<MockEngineConfig> =
        object : HttpClientEngineFactory<MockEngineConfig> {
            override fun create(block: MockEngineConfig.() -> Unit): HttpClientEngine = MockEngine { request ->
                val (status, content) = handler(request.url.encodedPath, request.headers[HttpHeaders.Authorization])
                respond(
                    content = content,
                    status = status,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }
        }

    private class MapStorage : SecureStorage {
        private val map = mutableMapOf<String, String>()

        override fun putString(
            key: String,
            value: String,
        ) {
            map[key] = value
        }

        override fun getString(key: String): String? = map[key]

        override fun remove(key: String) {
            map.remove(key)
        }

        override fun clear() {
            map.clear()
        }

        override fun contains(key: String): Boolean = key in map
    }

    private class MemoryCacheStorage : ResponseCacheStorage {
        private val map = mutableMapOf<Pair<String, String>, CachedFileRecord>()

        override fun write(
            scopeDir: String,
            fileName: String,
            bytes: ByteArray,
            nowMillis: Long,
        ) {
            map[scopeDir to fileName] = CachedFileRecord(bytes.copyOf(), nowMillis)
        }

        override fun read(
            scopeDir: String,
            fileName: String,
        ): CachedFileRecord? = map[scopeDir to fileName]

        override fun listAll(): List<CachedFileMeta> =
            map.map { (k, v) -> CachedFileMeta(k.first, k.second, v.bytes.size.toLong(), v.modifiedAtMillis) }

        override fun delete(
            scopeDir: String,
            fileName: String,
        ) {
            map.remove(scopeDir to fileName)
        }

        override fun clearAll() {
            map.clear()
        }
    }

    private class FixedFingerprint : DeviceFingerprintGenerator {
        override suspend fun getOrCreate(): String = "fp"
    }

    private class SilentLogger : AppLogger {
        override fun verbose(
            message: String,
            throwable: Throwable?,
            tag: String?,
        ) = Unit

        override fun debug(
            message: String,
            throwable: Throwable?,
            tag: String?,
        ) = Unit

        override fun info(
            message: String,
            throwable: Throwable?,
            tag: String?,
        ) = Unit

        override fun warn(
            message: String,
            throwable: Throwable?,
            tag: String?,
        ) = Unit

        override fun error(
            message: String,
            throwable: Throwable?,
            tag: String?,
        ) = Unit
    }

    private class NoWebOAuth : WebOAuthLauncher {
        override suspend fun launch(
            authorizationUrl: String,
            callbackScheme: String,
        ) = OAuthLaunchResult.Cancelled
    }

    private class NoAppleSignIn : AppleSignInLauncher {
        override suspend fun launch() = AppleSignInResult.Cancelled
    }
}
