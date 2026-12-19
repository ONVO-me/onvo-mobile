package me.onvo.data.auth

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.log.AppLogger
import me.onvo.core.result.AppResult
import me.onvo.data.config.BaseUrlProvider
import me.onvo.data.config.StaticBaseUrlProvider
import me.onvo.data.config.resolveBackendConfig
import me.onvo.data.http.ApiClientFactory
import me.onvo.data.http.StorageKeys
import me.onvo.domain.feature.auth.AuthState
import me.onvo.domain.feature.auth.AuthStrategy
import me.onvo.platform.auth.AppleSignInLauncher
import me.onvo.platform.auth.AppleSignInResult
import me.onvo.platform.auth.OAuthLaunchResult
import me.onvo.platform.auth.WebOAuthLauncher
import me.onvo.platform.fingerprint.DeviceFingerprintGenerator
import me.onvo.platform.storage.SecureStorage

/**
 * **Live-network end-to-end integration test** of [AuthRepositoryImpl] against a **LOCAL
 * onvo-new-api** (`/v3`, never production). Drives the exact code path the desktop app exercises
 * when a user enters credentials on the login screen.
 *
 * **Target:** `ONVO_API_BASE_URL` / `-Donvo.apiBaseUrl` if set, else the local default
 * `http://127.0.0.1:1010/`. **Seeded dev account:** `you` / `password123` (also: maya, sana, ava,
 * leo, diego, kenji). No destructive endpoints invoked (only `/v3/auth/login`, `/v3/auth/status`,
 * `/v3/auth/exists`).
 *
 * **Toggle-gated:** runs only when `ONVO_LIVE_TESTS=1` (env) or `-Donvo.liveTests=1` is set, so
 * offline CI stays green. Bring the stack up first: onvo-new-api running on :1010.
 */
class AuthRepositoryLiveIntegrationTest {
    private val liveTestsEnabled: Boolean =
        (System.getProperty("onvo.liveTests") in setOf("1", "true")) ||
            (System.getenv("ONVO_LIVE_TESTS") in setOf("1", "true"))

    private val baseUrlProvider: BaseUrlProvider =
        StaticBaseUrlProvider(
            resolveBackendConfig(
                apiOverride =
                    System.getProperty("onvo.apiBaseUrl")?.takeIf { it.isNotBlank() }
                        ?: System.getenv("ONVO_API_BASE_URL")?.takeIf { it.isNotBlank() }
                        ?: "http://127.0.0.1:1010/",
                uploadOverride = null,
                cdnOverride = null,
            ),
        )

    private fun newRepo(storage: SecureStorage = InMemorySecureStorage()): Pair<AuthRepositoryImpl, SecureStorage> {
        val http =
            ApiClientFactory(
                engineFactory = io.ktor.client.engine.cio.CIO,
                baseUrlProvider = baseUrlProvider,
                secureStorage = storage,
                fingerprintGenerator = StubFingerprintGenerator(),
                logger = SilentLogger(),
            ).create()
        clients += http
        return AuthRepositoryImpl(
            http = http,
            secureStorage = storage,
            passwordHasher = NoOpPasswordHasher(),
            webOAuth = StubWebOAuth(),
            appleSignIn = StubAppleSignIn(),
            dispatchers = DesktopTestDispatchers(),
        ) to storage
    }

    private val clients = mutableListOf<io.ktor.client.HttpClient>()

    @AfterTest
    fun close() {
        clients.forEach { it.close() }
        clients.clear()
    }

    /**
     * Run with:
     *   `./gradlew :data:desktopTest --tests *AuthRepositoryLiveIntegrationTest* -Ponvo.liveTests=true`
     * Skips (passes as a no-op) unless the live-tests toggle is set, so offline CI stays green.
     */
    @Test
    fun `live login as you transitions authState to Authenticated and status returns the user`() = runBlocking {
        if (!liveTestsEnabled) {
            println(
                "[skip] AuthRepositoryLiveIntegrationTest — set ONVO_LIVE_TESTS=1 (or -Donvo.liveTests=1) to run against local onvo-new-api",
            )
            return@runBlocking
        }

        val storage = InMemorySecureStorage()
        val (repo, _) = newRepo(storage)

        // Starts Anonymous when no tokens cached.
        assertEquals(AuthState.Anonymous, repo.authState.value)

        // exists("you") → true.
        when (val r = repo.isUserRegistered("you")) {
            is AppResult.Success -> assertTrue(r.value, "exists(you) should be true on the seeded stack")
            is AppResult.Failure -> fail("isUserRegistered failed: ${r.error}")
        }

        // login(you / password123) → CurrentUser (built from /v3/auth/status).
        val loggedIn =
            when (val r = repo.login(AuthStrategy.EmailPassword("you", "password123"))) {
                is AppResult.Success -> r.value
                is AppResult.Failure -> fail("login failed: ${r.error}")
            }
        assertTrue(loggedIn.user.id.isNotBlank(), "status must yield a user id")

        // StateFlow transition — the signal OnvoNavHost observes to swap signed-out → signed-in.
        val finalState = repo.authState.first { it is AuthState.Authenticated }
        val authenticated = assertIs<AuthState.Authenticated>(finalState)
        assertEquals(loggedIn.user.id, authenticated.userId)

        // Tokens persisted in SecureStorage.
        assertTrue(
            !storage.getString(StorageKeys.ACCESS_TOKEN).isNullOrBlank(),
            "expected ACCESS_TOKEN to be persisted from the TokenPair",
        )
        assertTrue(
            !storage.getString(StorageKeys.REFRESH_TOKEN).isNullOrBlank(),
            "expected REFRESH_TOKEN to be persisted from the TokenPair",
        )
    }

    @Test
    fun `live login with wrong password returns InvalidCredentials`() = runBlocking {
        if (!liveTestsEnabled) {
            println("[skip] AuthRepositoryLiveIntegrationTest.wrongPassword — set ONVO_LIVE_TESTS=1 to run")
            return@runBlocking
        }
        val (repo, _) = newRepo()
        when (val r = repo.login(AuthStrategy.EmailPassword("you", "definitely-wrong-password"))) {
            is AppResult.Success -> fail("login with wrong password should fail, got ${r.value}")
            is AppResult.Failure -> assertIs<AppError.Auth.InvalidCredentials>(r.error)
        }
    }
}

private class InMemorySecureStorage : SecureStorage {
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

private class StubFingerprintGenerator : DeviceFingerprintGenerator {
    private val cached = "integration-test-${kotlin.random.Random.nextLong()}"

    override suspend fun getOrCreate(): String = cached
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

private class DesktopTestDispatchers : DispatcherProvider {
    override val main = kotlinx.coroutines.Dispatchers.Default
    override val io = kotlinx.coroutines.Dispatchers.IO
    override val default = kotlinx.coroutines.Dispatchers.Default
    override val unconfined = kotlinx.coroutines.Dispatchers.Unconfined
}

private class StubWebOAuth : WebOAuthLauncher {
    override suspend fun launch(
        authorizationUrl: String,
        callbackScheme: String,
    ): OAuthLaunchResult = OAuthLaunchResult.Cancelled
}

private class StubAppleSignIn : AppleSignInLauncher {
    override suspend fun launch(): AppleSignInResult = AppleSignInResult.NotSupportedOnPlatform
}
