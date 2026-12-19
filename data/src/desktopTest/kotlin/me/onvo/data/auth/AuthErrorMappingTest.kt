package me.onvo.data.auth

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.log.AppLogger
import me.onvo.core.result.AppResult
import me.onvo.data.config.BaseUrlProvider
import me.onvo.data.config.LocalBackend
import me.onvo.data.config.StaticBaseUrlProvider
import me.onvo.data.http.ApiClientFactory
import me.onvo.domain.feature.auth.AuthStrategy
import me.onvo.platform.auth.AppleSignInLauncher
import me.onvo.platform.auth.AppleSignInResult
import me.onvo.platform.auth.OAuthLaunchResult
import me.onvo.platform.auth.WebOAuthLauncher
import me.onvo.platform.fingerprint.DeviceFingerprintGenerator
import me.onvo.platform.storage.SecureStorage

/**
 * Step-2 contract reconciliation: onvo-api returns a corrected **HTTP 401** with
 * body `{"error":"wrong_pass"}` for a bad password (legacy returned 200). Verify
 * the client classifies this as [AppError.Auth.InvalidCredentials] — NOT the
 * misleading [AppError.Auth.SessionExpired] the status-only mapper produced.
 */
class AuthErrorMappingTest {
    @Test
    fun `wrong_pass 401 maps to InvalidCredentials not SessionExpired`() = runBlocking {
        val engineFactory =
            object : HttpClientEngineFactory<MockEngineConfig> {
                override fun create(block: MockEngineConfig.() -> Unit): HttpClientEngine = MockEngine { request ->
                    val path = request.url.encodedPath
                    if (path.endsWith("token")) {
                        respond(
                            content = """{"token":"TOK"}""",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    } else {
                        // onvo-api: bad password -> 401 + legacy error key in body.
                        respond(
                            content = """{"error":"wrong_pass","type":"Wrong password","message":"Incorrect."}""",
                            status = HttpStatusCode.Unauthorized,
                            headers = headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    }
                }
            }

        val baseUrlProvider: BaseUrlProvider = StaticBaseUrlProvider(LocalBackend.forHost("localhost"))
        val http =
            ApiClientFactory(
                engineFactory = engineFactory,
                baseUrlProvider = baseUrlProvider,
                secureStorage = MapSecureStorage(),
                fingerprintGenerator = ConstFingerprint(),
                logger = SilentAppLogger(),
            ).create()

        val repo =
            AuthRepositoryImpl(
                http = http,
                secureStorage = MapSecureStorage(),
                passwordHasher = NoOpPasswordHasher(),
                webOAuth = NoWebOAuth(),
                appleSignIn = NoAppleSignIn(),
                dispatchers = ImmediateDispatchers(),
            )

        val error =
            when (val result = repo.login(AuthStrategy.EmailPassword("210", "whatever"))) {
                is AppResult.Failure -> result.error
                is AppResult.Success -> fail("login with wrong password must fail, got Success")
            }
        assertTrue(
            error is AppError.Auth.InvalidCredentials,
            "expected InvalidCredentials, got ${error::class.simpleName}",
        )
        http.close()
    }
}

private class MapSecureStorage : SecureStorage {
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

private class ConstFingerprint : DeviceFingerprintGenerator {
    override suspend fun getOrCreate(): String = "fp"
}

private class SilentAppLogger : AppLogger {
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

private class ImmediateDispatchers : DispatcherProvider {
    override val main = Dispatchers.Unconfined
    override val io = Dispatchers.Unconfined
    override val default = Dispatchers.Unconfined
    override val unconfined = Dispatchers.Unconfined
}

private class NoWebOAuth : WebOAuthLauncher {
    override suspend fun launch(
        authorizationUrl: String,
        callbackScheme: String,
    ): OAuthLaunchResult = OAuthLaunchResult.Cancelled
}

private class NoAppleSignIn : AppleSignInLauncher {
    override suspend fun launch(): AppleSignInResult = AppleSignInResult.NotSupportedOnPlatform
}
