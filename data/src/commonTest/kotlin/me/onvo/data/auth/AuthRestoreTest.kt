package me.onvo.data.auth

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.url
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.data.http.StorageKeys
import me.onvo.domain.feature.auth.AuthState
import me.onvo.domain.feature.auth.AuthStrategy
import me.onvo.domain.session.SessionGeneration
import me.onvo.domain.session.SessionScopedCache
import me.onvo.platform.auth.AppleSignInLauncher
import me.onvo.platform.auth.AppleSignInResult
import me.onvo.platform.auth.OAuthLaunchResult
import me.onvo.platform.auth.WebOAuthLauncher
import me.onvo.platform.storage.SecureStorage

@OptIn(ExperimentalCoroutinesApi::class)
class AuthRestoreTest {
    @Test fun aFreshInstallStartsAnonymousWithoutMakingAnAuthProbe() = runTest {
        val fixture = fixture(tokens = emptyMap())
        try {
            assertEquals(AuthState.Anonymous, fixture.repository.authState.value)
            assertIs<AppResult.Failure<AppError>>(fixture.repository.restoreSession())
            runCurrent()
            assertTrue(fixture.requests.isEmpty())
        } finally { fixture.close() }
    }

    @Test fun savedAccessOrRefreshCredentialsStartRestoringBeforeAnyCoroutineRuns() = runTest {
        for (tokens in listOf(
            mapOf(StorageKeys.ACCESS_TOKEN to "saved-access"),
            mapOf(StorageKeys.REFRESH_TOKEN to "saved-refresh"),
            savedTokens,
        )) {
            val fixture = fixture(tokens)
            val generation = SessionGeneration.current
            try {
                assertEquals(AuthState.Refreshing, fixture.repository.authState.value)
                assertTrue(fixture.requests.isEmpty(), "Restoring state must be synchronous, before the HTTP probe")
                runCurrent()
                assertEquals(listOf("/v3/auth/status"), fixture.requests.map { it.path })
                assertEquals(AuthState.Refreshing, fixture.repository.authState.value)
                fixture.requests[0].response.complete(status("42", "member42"))
                runCurrent()
                assertEquals(AuthState.Authenticated("42", "member42"), fixture.repository.authState.value)
                assertEquals(tokens, fixture.storage.values)
                assertEquals(generation, SessionGeneration.current, "Restoring the same account is not an identity change")
                assertEquals(0, fixture.cache.clears)
            } finally { fixture.close() }
        }
    }

    @Test fun definitiveRevocationClearsCredentialsAndInvalidatesPrivateState() = runTest {
        for (code in listOf(HttpStatusCode.Unauthorized, HttpStatusCode.Forbidden)) {
            val fixture = fixture()
            val generation = SessionGeneration.current
            try {
                runCurrent()
                fixture.requests[0].response.complete(Response(code, """{"error":{"code":"session_revoked"}}"""))
                runCurrent()
                assertEquals(AuthState.Anonymous, fixture.repository.authState.value)
                assertNull(fixture.storage.getString(StorageKeys.ACCESS_TOKEN))
                assertNull(fixture.storage.getString(StorageKeys.REFRESH_TOKEN))
                assertNull(fixture.storage.getString(StorageKeys.VUSE))
                assertEquals(generation + 1, SessionGeneration.current)
                assertTrue(fixture.cache.clears > 0)
            } finally { fixture.close() }
        }
    }

    @Test fun revocationBeforeScheduledWorkRunsCannotLeaveTheColdStartRestoring() = runTest {
        val fixture = fixture()
        try {
            assertEquals(AuthState.Refreshing, fixture.repository.authState.value)
            // A concurrent authenticated client may revoke tokens before this repository's
            // dispatched work runs. Its observer must already be subscribed to that boundary.
            fixture.storage.clear()
            SessionGeneration.advance()
            runCurrent()
            assertEquals(AuthState.Anonymous, fixture.repository.authState.value)
            assertTrue(fixture.cache.clears > 0)

            fixture.requests.single().response.complete(status("old", "old_user"))
            runCurrent()
            assertEquals(AuthState.Anonymous, fixture.repository.authState.value)
            assertTrue(fixture.storage.values.isEmpty())
        } finally { fixture.close() }
    }

    @Test fun temporaryServerAndInvalidResponseFailuresKeepCredentialsForRetry() = runTest {
        for (response in listOf(
            Response(HttpStatusCode.ServiceUnavailable, """{"error":{"code":"temporarily_unavailable"}}"""),
            Response(HttpStatusCode.OK, """{"data":null}"""),
            Response(HttpStatusCode.OK, "", io.ktor.utils.io.errors.IOException("Offline")),
        )) {
            val fixture = fixture()
            val generation = SessionGeneration.current
            try {
                runCurrent()
                fixture.requests[0].response.complete(response)
                runCurrent()
                assertEquals(savedTokens, fixture.storage.values)
                assertEquals(generation, SessionGeneration.current)
                assertEquals(0, fixture.cache.clears)
                assertEquals(AuthState.RestoreFailed, fixture.repository.authState.value)

                val retry = async { fixture.repository.restoreSession() }
                runCurrent()
                assertEquals(AuthState.Refreshing, fixture.repository.authState.value)
                assertEquals(2, fixture.requests.size)
                fixture.requests[1].response.complete(status("42", "member42"))
                runCurrent()
                assertIs<AppResult.Success<Unit>>(retry.await())
                assertEquals(AuthState.Authenticated("42", "member42"), fixture.repository.authState.value)
                assertEquals(savedTokens, fixture.storage.values)
            } finally { fixture.close() }
        }
    }

    @Test fun coldRestoreAndSimultaneousRetriesShareOneStatusRequest() = runTest {
        val fixture = fixture()
        try {
            val firstRetry = async { fixture.repository.restoreSession() }
            val secondRetry = async { fixture.repository.restoreSession() }
            runCurrent()
            assertEquals(1, fixture.requests.size)
            assertEquals(AuthState.Refreshing, fixture.repository.authState.value)
            fixture.requests[0].response.complete(status("42", "member42"))
            runCurrent()
            assertIs<AppResult.Success<Unit>>(firstRetry.await())
            assertIs<AppResult.Success<Unit>>(secondRetry.await())
            assertEquals(AuthState.Authenticated("42", "member42"), fixture.repository.authState.value)
        } finally { fixture.close() }
    }

    @Test fun cancellingOneWaitingScreenDoesNotLogOutOrCancelSharedRestoration() = runTest {
        val fixture = fixture()
        val generation = SessionGeneration.current
        try {
            val screen = async { fixture.repository.restoreSession() }
            runCurrent()
            screen.cancel()
            runCurrent()
            assertTrue(screen.isCancelled)
            assertEquals(AuthState.Refreshing, fixture.repository.authState.value)
            assertEquals(savedTokens, fixture.storage.values)
            assertEquals(generation, SessionGeneration.current)
            fixture.requests[0].response.complete(status("42", "member42"))
            runCurrent()
            assertEquals(AuthState.Authenticated("42", "member42"), fixture.repository.authState.value)
        } finally { fixture.close() }
    }

    @Test fun aLateCachedStatusResponseCannotSignBackInAfterLogout() = runTest {
        val fixture = fixture()
        try {
            runCurrent()
            val logout = async { fixture.repository.logout() }
            runCurrent()
            assertEquals(AuthState.Anonymous, fixture.repository.authState.value)
            assertTrue(fixture.storage.values.isEmpty())
            assertEquals("/v3/auth/logout", fixture.requests[1].path)
            fixture.requests[1].response.complete(Response(HttpStatusCode.OK, """{"data":{"ok":true}}"""))
            runCurrent()
            assertIs<AppResult.Success<Unit>>(logout.await())
            fixture.requests[0].response.complete(status("old", "old_user"))
            runCurrent()
            assertEquals(AuthState.Anonymous, fixture.repository.authState.value)
            assertTrue(fixture.storage.values.isEmpty())
        } finally { fixture.close() }
    }

    @Test fun aNewerSessionGenerationWinsOverAnOlderRestoreProbe() = runTest {
        val fixture = fixture()
        try {
            runCurrent()
            fixture.storage.putString(StorageKeys.ACCESS_TOKEN, "new-access")
            fixture.storage.putString(StorageKeys.REFRESH_TOKEN, "new-refresh")
            SessionGeneration.advance()
            val restoreNew = async { fixture.repository.restoreSession() }
            runCurrent()
            fixture.requests[1].response.complete(status("new", "new_user"))
            runCurrent()
            assertIs<AppResult.Success<Unit>>(restoreNew.await())
            fixture.requests[0].response.complete(status("old", "old_user"))
            runCurrent()
            assertEquals(AuthState.Authenticated("new", "new_user"), fixture.repository.authState.value)
            assertEquals("new-access", fixture.storage.getString(StorageKeys.ACCESS_TOKEN))
            assertEquals("new-refresh", fixture.storage.getString(StorageKeys.REFRESH_TOKEN))
        } finally { fixture.close() }
    }

    @Test fun definitiveRevocationOnAnExplicitRetryAlsoEndsTheSession() = runTest {
        val fixture = fixture()
        try {
            runCurrent()
            fixture.requests[0].response.complete(Response(HttpStatusCode.ServiceUnavailable, "{}"))
            runCurrent()
            val retry = async { fixture.repository.restoreSession() }
            runCurrent()
            fixture.requests[1].response.complete(Response(HttpStatusCode.Unauthorized, "{}"))
            runCurrent()
            val error = assertIs<AppResult.Failure<AppError>>(retry.await()).error
            assertIs<AppError.Auth.SessionExpired>(error)
            assertEquals(AuthState.Anonymous, fixture.repository.authState.value)
            assertTrue(fixture.storage.values.isEmpty())
        } finally { fixture.close() }
    }

    @Test fun socialLoginUsesOnlyTheTokenFromThisBrowserAttempt() = runTest {
        for ((provider, strategy) in listOf("google" to AuthStrategy.Google, "twitter" to AuthStrategy.Twitter)) {
            val f = fixture(emptyMap()) { nonce -> OAuthLaunchResult.Completed("test-ott-0123456789", nonce) }
            try {
                val login = async { f.repository.login(strategy) }
                runCurrent()
                val request = f.requests.single()
                assertEquals("/v3/auth/$provider/url", request.path)
                assertTrue(request.callback!!.startsWith("onvo://oauth/$provider/callback?nonce="))
                request.response.complete(Response(HttpStatusCode.OK, """{"data":{"url":"https://login.test/authorize"}}"""))
                runCurrent()
                val exchange = f.requests.last()
                assertEquals("/v3/auth/ott/exchange", exchange.path)
                assertEquals("""{"ott":"test-ott-0123456789"}""", exchange.body)
                exchange.response.complete(Response(HttpStatusCode.OK, """{"data":{"access_token":"access","refresh_token":"refresh","vuse":"vuse"}}"""))
                runCurrent()
                assertEquals("/v3/auth/status", f.requests.last().path)
                f.requests.last().response.complete(status("42","member42"))
                assertIs<AppResult.Success<*>>(login.await())
            } finally { f.close() }
        }
    }

    @Test fun unrelatedCallbackNeverReachesTheTokenExchange() = runTest {
        val f = fixture(emptyMap()) { OAuthLaunchResult.Completed("test-ott-0123456789", "different") }
        try {
            val login = async { f.repository.login(AuthStrategy.Google) }
            runCurrent()
            f.requests.single().response.complete(Response(HttpStatusCode.OK, """{"data":{"url":"https://login.test/authorize"}}"""))
            assertIs<AppResult.Failure<*>>(login.await())
            assertEquals(1, f.requests.size)
        } finally { f.close() }
    }

    private fun TestScope.fixture(tokens: Map<String, String> = savedTokens,
        callback: (String) -> OAuthLaunchResult = { OAuthLaunchResult.Cancelled }): Fixture {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val requests = mutableListOf<Request>()
        val storage = MemoryStorage(tokens)
        val cache = SessionCache()
        val engine = MockEngine(MockEngineConfig().apply {
            this.dispatcher = dispatcher
            addHandler { request ->
                val pending = Request(request.url.encodedPath, CompletableDeferred(), request.url.parameters["return_url"],
                    (request.body as? io.ktor.http.content.TextContent)?.text)
                requests += pending
                val response = pending.response.await()
                response.failure?.let { throw it }
                respond(response.body, response.status, headersOf(HttpHeaders.ContentType, "application/json"))
            }
        })
        val http = HttpClient(engine) {
            install(ContentNegotiation) { json() }
            defaultRequest { url("https://auth.test/v3/"); contentType(ContentType.Application.Json) }
        }
        val repository = AuthRepositoryImpl(
            http = http, secureStorage = storage, passwordHasher = NoOpPasswordHasher(),
            webOAuth = object : WebOAuthLauncher {
                override suspend fun launch(authorizationUrl: String, callbackScheme: String) =
                    callback(requests.last().callback.orEmpty().substringAfter("nonce="))
            },
            appleSignIn = object : AppleSignInLauncher {
                override suspend fun launch() = AppleSignInResult.NotSupportedOnPlatform
            },
            dispatchers = RestoreDispatchers(dispatcher), sessionCaches = listOf(cache),
        )
        return Fixture(repository, storage, requests, cache, http)
    }
}

private val savedTokens = mapOf(
    StorageKeys.ACCESS_TOKEN to "saved-access", StorageKeys.REFRESH_TOKEN to "saved-refresh", StorageKeys.VUSE to "saved-vuse",
)
private data class Response(val status: HttpStatusCode, val body: String, val failure: Throwable? = null)
private data class Request(val path: String, val response: CompletableDeferred<Response>, val callback: String?, val body: String?)
private fun status(id: String, username: String) = Response(HttpStatusCode.OK, """{"data":{"user":{"id":"$id","username":"$username"}}}""")
private class SessionCache : SessionScopedCache {
    var clears = 0
    override fun clearSession() { clears++ }
}
private class Fixture(
    val repository: AuthRepositoryImpl,
    val storage: MemoryStorage,
    val requests: List<Request>,
    val cache: SessionCache,
    val http: HttpClient,
) {
    fun close() { repository.shutdown(); http.close() }
}
private class MemoryStorage(initial: Map<String, String>) : SecureStorage {
    val values = initial.toMutableMap()
    override fun getString(key: String) = values[key]
    override fun putString(key: String, value: String) { values[key] = value }
    override fun remove(key: String) { values.remove(key) }
    override fun clear() = values.clear()
    override fun contains(key: String) = key in values
}
private class RestoreDispatchers(private val dispatcher: CoroutineDispatcher) : DispatcherProvider {
    override val main = dispatcher
    override val io = dispatcher
    override val default = dispatcher
    override val unconfined = dispatcher
}
