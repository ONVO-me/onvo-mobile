package me.onvo.data.account

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.data.auth.AuthRepositoryImpl as OldAuthRepository
import me.onvo.data.auth.Md5PasswordHasher
import me.onvo.data.http.StorageKeys
import me.onvo.domain.account.AuthorizeRequest
import me.onvo.domain.account.CodeFailure
import me.onvo.domain.account.LoginFailure
import me.onvo.domain.account.RegistrationFailure
import me.onvo.domain.account.ResetProof
import me.onvo.domain.account.SignInProvider
import me.onvo.domain.feature.auth.AuthState
import me.onvo.domain.session.SessionGeneration
import me.onvo.domain.session.SessionScopedCache
import me.onvo.platform.auth.AppleSignInLauncher
import me.onvo.platform.auth.AppleSignInResult
import me.onvo.platform.auth.OAuthLaunchResult
import me.onvo.platform.auth.WebOAuthLauncher

@OptIn(ExperimentalCoroutinesApi::class)
class AuthRepositoryTest {
    private val session = """{"access_token":"a","refresh_token":"r","token_type":"Bearer","expires_in":900,"vuse":"v"}"""
    private val pages = mutableListOf<String>()
    private var end: (String) -> OAuthLaunchResult = { nonce -> OAuthLaunchResult.Completed(ott = "t".repeat(32), nonce = nonce) }
    private val browser =
        object : WebOAuthLauncher {
            override suspend fun launch(
                authorizationUrl: String,
                callbackScheme: String,
            ): OAuthLaunchResult {
                pages += authorizationUrl
                return end(authorizationUrl.substringAfter("nonce="))
            }
        }

    private fun TestScope.auth(server: FakeServer) =
        AuthRepositoryImpl(server.api, server.http, server.storage, server.tokens, browser, backgroundScope, server.now)

    private fun TestScope.signedOut() = FakeServer(this).apply { storage.clear() }

    private val FakeServer.saved
        get() = listOf(StorageKeys.ACCESS_TOKEN, StorageKeys.REFRESH_TOKEN, StorageKeys.VUSE).map(storage::getString)

    /** The HTTP client moves the login on when a renewal is refused. Nobody signs out then. */
    @Test
    fun aLoginThatTheServerEndsLeavesNothingBehind() = runTest {
        val server = FakeServer(this)
        var emptied = 0
        server.caches +=
            object : SessionScopedCache {
                override fun clearSession() {
                    emptied += 1
                }
            }
        server.tokens.watch(backgroundScope)
        assertEquals(0, emptied)
        SessionGeneration.advance()
        runCurrent()
        assertEquals(1, emptied)
        server.on("POST auth/logout", data("{}"))
        auth(server).signOut().ok()
        runCurrent()
        assertEquals(2, emptied, "once for each end of a login")
    }

    @Test
    fun aPasswordOpensTheAccount() = runTest {
        val server = signedOut().apply { on("POST auth/login", data(session)) }
        var emptied = 0
        server.caches +=
            object : SessionScopedCache {
                override fun clearSession() {
                    emptied += 1
                }
            }
        val before = SessionGeneration.current
        auth(server).signIn("maya", "secret").ok()
        assertEquals(listOf<String?>("a", "r", "v"), server.saved)
        assertTrue(SessionGeneration.current > before)
        assertEquals(1, emptied)
        assertEquals("""{"identifier":"maya","password":"secret"}""", server.bodies("POST auth/login").single())
        assertNull(server.calls.single().authorization)
    }

    @Test
    fun aWrongPasswordChangesNothing() = runTest {
        val server = signedOut().apply { on("POST auth/login", Reply(fixture("auth/error-login").body, 401)) }
        val before = SessionGeneration.current
        val error = auth(server).signIn("maya", "wrong").failed()
        assertIs<AppError.Auth.InvalidCredentials>(error)
        assertEquals(LoginFailure.WrongPassword, LoginFailure.of(error))
        assertEquals(before, SessionGeneration.current)
        assertEquals(listOf<String?>(null, null, null), server.saved)
    }

    @Test
    fun aLateAnswerDoesNotReplaceANewerLogin() = runTest {
        val server = signedOut().apply { on("POST auth/login", data(session)) }
        val login = async { auth(server).signIn("maya", "secret") }
        runCurrent()
        server.tokens.install(TokenPair("other", "other", null))
        login.await().failed()
        assertEquals("other", server.tokens.access)
    }

    @Test
    fun aRegistrationWaitsForItsCodeAlsoAfterARestart() = runTest {
        val server =
            signedOut().apply {
                on("POST auth/register/start", data("""{"reg_token":"token","email":"new@example.com","expires_in":1800}"""))
                on("POST auth/register/verify", Reply(fixture("auth/error-register-code").body, 401))
            }
        auth(server).startRegistration("newbie", "new@example.com", "long enough").ok()
        assertFalse("display_name" in server.bodies("POST auth/register/start").single().orEmpty(), "an empty name is left out")
        val later = auth(server)
        val waiting = assertNotNull(later.pendingRegistration())
        assertEquals("new@example.com", waiting.email)
        assertEquals(CodeFailure.Wrong, CodeFailure.of(later.confirmRegistration(waiting, "000000").failed()))
        assertNotNull(later.pendingRegistration())
        server.on("POST auth/register/verify", data(session))
        later.confirmRegistration(waiting, "123456").ok()
        assertEquals("a", server.tokens.access)
        assertNull(later.pendingRegistration())
    }

    @Test
    fun anOldRegistrationIsForgotten() = runTest {
        val server =
            signedOut().apply {
                on(
                    "POST auth/register/start",
                    data("""{"reg_token":"token","email":"a@b.c","expires_in":1800}"""),
                )
            }
        val auth = auth(server)
        auth.startRegistration("newbie", "a@b.c", "long enough").ok()
        advanceTimeBy(30.minutes)
        assertNull(auth.pendingRegistration())
        assertTrue(server.storage.values.isEmpty())
        server.storage.putString("pendingRegistration", "damaged")
        assertNull(auth.pendingRegistration())
    }

    @Test
    fun aTakenNameSaysSo() = runTest {
        val server = signedOut().apply { on("POST auth/register/start", Reply(fixture("auth/error-register-taken").body, 409)) }
        val error = auth(server).startRegistration("maya", "a@b.c", "long enough").failed()
        assertEquals(RegistrationFailure.UsernameTaken, RegistrationFailure.of(error))
    }

    private fun FakeServer.answersGoogle(createdAt: String) {
        on("GET auth/google/url") { data("""{"url":"https://accounts.example/start?back=${it.query["return_url"]}"}""") }
        on("POST auth/ott/exchange", data(session))
        on("GET settings", data("""{"user":{"id":"7","username":"maya123","created_at":"$createdAt"}}"""))
    }

    @Test
    fun aNewAccountOfAProviderChoosesItsNameFirst() = runTest {
        val server = signedOut().apply { answersGoogle("2026-12-25T09:59:00Z") }
        val auth = auth(server)
        val login = auth.open(SignInProvider.Google).ok()
        assertEquals("maya123", login.newUsername)
        assertNull(server.tokens.access, "nobody is signed in yet")
        assertEquals("Bearer a", server.sent("GET settings").single().authorization)
        server.on("POST settings/username", refusal(409))
        assertIs<AppError.Auth.UsernameAlreadyTaken>(auth.chooseUsername(login, "maya").failed())
        server.forget("POST settings/username")
        auth.chooseUsername(login, "maya_h").ok()
        assertEquals("Bearer a", server.sent("POST settings/username").last().authorization)
        auth.install(login).ok()
        assertEquals("a", server.tokens.access)
        assertFalse("a" in login.toString().removePrefix("PendingLogin"))
    }

    @Test
    fun anOlderAccountGoesStraightIn() = runTest {
        val server = signedOut().apply { answersGoogle("2025-01-01T00:00:00Z") }
        assertNull(auth(server).open(SignInProvider.Google).ok().newUsername)
        server.on("GET settings", refusal(500))
        assertNull(auth(server).open(SignInProvider.Google).ok().newUsername, "signing in matters more than a name")
    }

    @Test
    fun answersOfOtherAttemptsAreRefused() = runTest {
        val server = signedOut().apply { answersGoogle("2025-01-01T00:00:00Z") }
        val auth = auth(server)
        end = { OAuthLaunchResult.Completed(ott = "t".repeat(32), nonce = "somebody else") }
        assertIs<AppError.Auth.OAuthFailed>(auth.open(SignInProvider.Google).failed())
        end = { OAuthLaunchResult.Completed(ott = "short", nonce = it) }
        assertIs<AppError.Auth.OAuthFailed>(auth.open(SignInProvider.Google).failed())
        end = { OAuthLaunchResult.Cancelled }
        assertIs<AppError.Auth.OAuthCancelled>(auth.open(SignInProvider.Google).failed())
        assertEquals(emptyList(), server.sent("POST auth/ott/exchange"))
        assertEquals(3, pages.map { it.substringAfter("nonce=") }.distinct().size)
        server.on("GET auth/google/url", data("""{"url":"intent://evil"}"""))
        assertIs<AppError.Auth.OAuthFailed>(auth.open(SignInProvider.Google).failed())
        assertEquals(3, pages.size)
    }

    @Test
    fun appleIsNotOffered() = runTest {
        val auth = auth(signedOut())
        assertFalse(SignInProvider.Apple in auth.providers)
        assertIs<AppError.Auth.NotSupportedOnPlatform>(auth.open(SignInProvider.Apple).failed())
    }

    @Test
    fun signingOutHidesTheAccountBeforeTheServerAnswers() = runTest {
        val server = FakeServer(this)
        val auth = auth(server)
        val screen = launch { auth.signOut() }
        runCurrent()
        assertNull(server.tokens.access)
        // The screen goes away together with the login.
        screen.cancel()
        advanceUntilIdle()
        val call = server.sent("POST auth/logout").single()
        assertEquals("Bearer access", call.authorization)
        assertEquals(JsonPrimitive(false), call.body["all_devices"])
    }

    @Test
    fun signingOutEverywhereRenewsAnOldTokenFirst() = runTest {
        val server = FakeServer(this)
        server.on("POST auth/logout") { if (it.authorization == "Bearer access") refusal(401, code = "token_expired") else data("{}") }
        server.on("POST auth/refresh", data(session))
        assertTrue(auth(server).signOut(everywhere = true).ok())
        assertEquals("""{"refresh_token":"refresh"}""", server.bodies("POST auth/refresh").single())
        assertEquals(listOf<String?>("Bearer access", "Bearer a"), server.sent("POST auth/logout").map { it.authorization })
        assertNull(server.tokens.access, "the new login is not kept")
    }

    @Test
    fun nobodyKnowsWhetherTheServerHeardIt() = runTest {
        val server = FakeServer(this).apply { on("POST auth/logout", lost) }
        assertFalse(auth(server).signOut(everywhere = true).ok())
        assertNull(server.tokens.access)
        assertTrue(auth(signedOut()).signOut().ok(), "there was nothing to end")
    }

    @Test
    fun aNewPassword() = runTest {
        val server = signedOut()
        val auth = auth(server)
        auth.resetPassword(ResetProof.Code("ABCD2345", "maya"), "long enough").ok()
        auth.resetPassword(ResetProof.Token("link"), "long enough").ok()
        assertEquals(
            listOf<String?>(
                """{"code":"ABCD2345","identifier":"maya","new_password":"long enough"}""",
                """{"token":"link","new_password":"long enough"}""",
            ),
            server.bodies("POST auth/reset/submit"),
        )
    }

    @Test
    fun anotherAppGetsItsCode() = runTest {
        val server = FakeServer(this).apply { on("POST auth/authorize", data("""{"code":"c1"}""")) }
        val request =
            checkNotNull(AuthorizeRequest.parse("https://onvo.me/authorize?client_id=tv&redirect_uri=onvotv%3A%2F%2Fauth&state=s"))
        assertEquals("onvotv://auth?code=c1&state=s", auth(server).approve(request).ok())
    }

    @Test
    fun theOldScreensFollowALoginOfTheNewOnes() = runTest {
        val server =
            signedOut().apply {
                on("POST auth/login", data(session))
                on("GET auth/status", fixture("auth/status"))
            }
        val here = StandardTestDispatcher(testScheduler)
        val dispatchers =
            object : DispatcherProvider {
                override val main = here
                override val io = here
                override val default = here
                override val unconfined = here
            }
        var emptied = 0
        val cache =
            object : SessionScopedCache {
                override fun clearSession() {
                    emptied += 1
                }
            }
        val apple =
            object : AppleSignInLauncher {
                override suspend fun launch() = AppleSignInResult.NotSupportedOnPlatform
            }
        val old = OldAuthRepository(server.http, server.storage, Md5PasswordHasher(), browser, apple, dispatchers, listOf(cache))
        runCurrent()
        assertEquals(AuthState.Anonymous, old.authState.value)
        auth(server).signIn("maya", "secret").ok()
        advanceTimeBy(100)
        assertIs<AuthState.Authenticated>(old.authState.value)
        assertEquals(1, emptied)
        assertEquals(1, server.sent("GET auth/status").size)
        auth(server).signOut().ok()
        runCurrent()
        assertEquals(AuthState.Anonymous, old.authState.value)
        old.shutdown()
    }

    @Test
    fun appleSignInIsOfferedAndExchangedWhenAvailable() = runTest {
        val server =
            signedOut().apply {
                on("POST auth/apple", data(session))
            }
        val availableApple =
            object : AppleSignInLauncher {
                override val isAvailable: Boolean = true

                override suspend fun launch(): AppleSignInResult =
                    AppleSignInResult.Success(identityToken = "apple-id-token-123", email = null, fullName = null)
            }
        val iosAuth =
            AuthRepositoryImpl(
                server.api,
                server.http,
                server.storage,
                server.tokens,
                browser,
                backgroundScope,
                server.now,
                appleSignIn = availableApple,
            )
        assertEquals(listOf(SignInProvider.Apple, SignInProvider.Google, SignInProvider.Twitter), iosAuth.providers)
        val pending = iosAuth.open(SignInProvider.Apple).ok()
        assertEquals(SignInProvider.Apple, pending.provider)
        assertEquals(listOf<String?>("""{"identity_token":"apple-id-token-123"}"""), server.bodies("POST auth/apple"))
        iosAuth.install(pending).ok()
        assertEquals(listOf<String?>("a", "r", "v"), server.saved)

        // Default (Android/Desktop) keeps Apple hidden
        assertEquals(listOf(SignInProvider.Google, SignInProvider.Twitter), auth(server).providers)
    }
}
