package me.onvo.data.auth

import io.ktor.client.engine.cio.CIO
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.log.AppLogger
import me.onvo.core.result.AppResult
import me.onvo.data.LiveOnvoApi
import me.onvo.data.http.ApiClientFactory
import me.onvo.domain.feature.auth.AuthState
import me.onvo.domain.feature.auth.SignupPayload
import me.onvo.platform.auth.AppleSignInLauncher
import me.onvo.platform.auth.AppleSignInResult
import me.onvo.platform.auth.OAuthLaunchResult
import me.onvo.platform.auth.WebOAuthLauncher
import me.onvo.platform.fingerprint.DeviceFingerprintGenerator
import me.onvo.platform.storage.SecureStorage

/**
 * Step-3 signup contract against LOCAL onvo-api (toggle-gated). Verifies the NEW backend
 * `POST /v2/auth/signup` (added 2026-06-07) end-to-end through the real client: create an
 * account with a unique email → the repo returns the user and `AuthState` becomes
 * Authenticated. Creates a throwaway dev user per run (harmless local rows).
 */
class SignupContractIntegrationTest {
    @Test
    fun `signup creates an account and authenticates against onvo-api`() = runBlocking {
        if (!LiveOnvoApi.enabled) {
            println("[skip] SignupContractIntegrationTest — set ONVO_LIVE_TESTS=1")
            return@runBlocking
        }
        val storage = Mem()
        val http =
            ApiClientFactory(
                engineFactory = CIO,
                baseUrlProvider = LiveOnvoApi.baseUrlProvider(),
                secureStorage = storage,
                fingerprintGenerator = Fp(),
                logger = NoLog(),
            ).create()
        val repo =
            AuthRepositoryImpl(
                http = http,
                secureStorage = storage,
                passwordHasher = NoOpPasswordHasher(),
                webOAuth = Web(),
                appleSignIn = Apple(),
                dispatchers = Disp(),
            )

        val stamp = System.currentTimeMillis()
        val email = "kmpsignup_$stamp@example.com"
        // Explicit username now required by `/v3` register (`^[a-zA-Z0-9_]{2,30}$`); keep it unique per run.
        val username = "kmpsignup_$stamp".take(30)
        val result = repo.signup(SignupPayload(username = username, email = email, name = "KMP Signup", password = "password123"))
        val user =
            when (result) {
                is AppResult.Success -> result.value
                is AppResult.Failure -> fail("signup failed against onvo-api: ${result.error}")
            }
        assertTrue(user.user.id.isNotBlank(), "signup must return a created user id")

        val state = repo.authState.first { it is AuthState.Authenticated }
        assertIs<AuthState.Authenticated>(state)

        http.close()
    }
}

private class Mem : SecureStorage {
    private val m = mutableMapOf<String, String>()

    override fun putString(
        key: String,
        value: String,
    ) {
        m[key] = value
    }

    override fun getString(key: String): String? = m[key]

    override fun remove(key: String) {
        m.remove(key)
    }

    override fun clear() = m.clear()

    override fun contains(key: String): Boolean = key in m
}

private class Fp : DeviceFingerprintGenerator {
    override suspend fun getOrCreate(): String = "signup-it-fp"
}

private class NoLog : AppLogger {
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

private class Disp : DispatcherProvider {
    override val main = Dispatchers.Unconfined
    override val io = Dispatchers.Unconfined
    override val default = Dispatchers.Unconfined
    override val unconfined = Dispatchers.Unconfined
}

private class Web : WebOAuthLauncher {
    override suspend fun launch(
        authorizationUrl: String,
        callbackScheme: String,
    ): OAuthLaunchResult = OAuthLaunchResult.Cancelled
}

private class Apple : AppleSignInLauncher {
    override suspend fun launch(): AppleSignInResult = AppleSignInResult.NotSupportedOnPlatform
}
