package me.onvo.presentation.feature.auth

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.feature.auth.AuthStrategy
import me.onvo.domain.feature.auth.SignupPayload

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {
    private val testDispatcher = UnconfinedTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(testDispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun testDispatchers(dispatcher: CoroutineDispatcher = testDispatcher): DispatcherProvider =
        object : DispatcherProvider {
            override val main: CoroutineDispatcher = dispatcher
            override val io: CoroutineDispatcher = dispatcher
            override val default: CoroutineDispatcher = dispatcher
            override val unconfined: CoroutineDispatcher = dispatcher
        }

    private fun createVm(
        repo: FakeAuthRepository = FakeAuthRepository(),
        savedStateHandle: SavedStateHandle = SavedStateHandle(),
        dispatcher: CoroutineDispatcher = testDispatcher,
    ): AuthViewModel =
        AuthViewModel(
            savedStateHandle = savedStateHandle,
            authRepository = repo,
            dispatchers = testDispatchers(dispatcher),
        )

    @Test
    fun toggleModeSwitchesBetweenLoginAndSignupAndClearsPassword() {
        val sut = createVm()
        sut.onIntent(AuthIntent.PasswordChanged("secret123"))
        sut.onIntent(AuthIntent.TogglePasswordVisibility)
        assertEquals(AuthMode.Login, sut.state.value.mode)
        assertTrue(sut.state.value.showPassword)

        sut.onIntent(AuthIntent.ToggleMode)
        assertEquals(AuthMode.Signup, sut.state.value.mode)
        assertEquals("", sut.state.value.password)
        assertFalse(sut.state.value.showPassword)

        sut.onIntent(AuthIntent.ToggleMode)
        assertEquals(AuthMode.Login, sut.state.value.mode)
    }

    @Test
    fun loginWithEmptyFieldsEmitsEmptyErrorWithoutCallingRepository() = runTest {
        val repo = FakeAuthRepository()
        val sut = createVm(repo)

        sut.effect.test {
            sut.onIntent(AuthIntent.SubmitClicked)
            assertEquals(
                AuthEffect.ShowErrorToast(AuthToastMessage.Key("auth.login.errorEmpty")),
                awaitItem(),
            )
            assertTrue(repo.loginCalls.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun signupRequiresUsernameEmailAndAtLeast8CharPassword() = runTest {
        val repo = FakeAuthRepository()
        val sut = createVm(repo)
        sut.onIntent(AuthIntent.ToggleMode)
        sut.onIntent(AuthIntent.UsernameChanged("alice"))
        sut.onIntent(AuthIntent.EmailChanged("alice@example.com"))
        sut.onIntent(AuthIntent.PasswordChanged("1234567"))

        sut.effect.test {
            sut.onIntent(AuthIntent.SubmitClicked)
            assertEquals(
                AuthEffect.ShowErrorToast(AuthToastMessage.Key("auth.login.errorEmpty")),
                awaitItem(),
            )
            assertTrue(repo.signupCalls.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun loginSubmitsCredentialsAndClearsLoadingState() = runTest {
        val repo = FakeAuthRepository()
        val sut = createVm(repo)
        sut.onIntent(AuthIntent.IdentifierChanged("alice"))
        sut.onIntent(AuthIntent.PasswordChanged("password123"))

        sut.onIntent(AuthIntent.SubmitClicked)

        assertEquals(listOf<AuthStrategy>(AuthStrategy.EmailPassword("alice", "password123")), repo.loginCalls)
        assertNull(sut.state.value.loading)
    }

    @Test
    fun signupSubmitsPayloadWithDisplayName() = runTest {
        val repo = FakeAuthRepository()
        val sut = createVm(repo)
        sut.onIntent(AuthIntent.ToggleMode)
        sut.onIntent(AuthIntent.UsernameChanged("alice"))
        sut.onIntent(AuthIntent.EmailChanged("alice@example.com"))
        sut.onIntent(AuthIntent.DisplayNameChanged("Alice Doe"))
        sut.onIntent(AuthIntent.PasswordChanged("password123"))

        sut.onIntent(AuthIntent.SubmitClicked)

        assertEquals(
            listOf(SignupPayload("alice", "alice@example.com", "Alice Doe", "password123")),
            repo.signupCalls,
        )
        assertNull(sut.state.value.loading)
    }

    @Test
    fun loginErrorMappingMatchesIosAuthView() = runTest {
        val cases =
            listOf(
                AppError.Network.RateLimited() to AuthToastMessage.Key("auth.login.errorRateLimited"),
                AppError.Auth.NoCredentials() to AuthToastMessage.Key("auth.login.errorNoCredentials"),
                AppError.Auth.OAuthOnly(providers = listOf("google", "apple"), hasEmail = true) to
                    AuthToastMessage.OAuthOnly(providers = listOf("google", "apple"), hasEmail = true),
                AppError.Auth.OAuthOnly(providers = listOf("twitter"), hasEmail = false) to
                    AuthToastMessage.OAuthOnly(providers = listOf("twitter"), hasEmail = false),
                AppError.Auth.InvalidCredentials() to AuthToastMessage.Key("auth.login.errorPassword"),
                AppError.Network.ClientError(401, "Unauthorized") to AuthToastMessage.Key("auth.login.errorPassword"),
                AppError.Network.ClientError(422, "Invalid") to AuthToastMessage.Key("auth.login.errorPassword"),
                AppError.Network.NoConnection() to AuthToastMessage.Key("toast.networkError"),
                AppError.Network.Timeout() to AuthToastMessage.Key("toast.networkError"),
                AppError.Network.ServerError(500) to AuthToastMessage.Key("auth.login.errorFailed"),
            )

        for ((error, expected) in cases) {
            val repo = FakeAuthRepository().apply { loginResult = AppResult.Failure(error) }
            val sut = createVm(repo)
            sut.onIntent(AuthIntent.IdentifierChanged("alice"))
            sut.onIntent(AuthIntent.PasswordChanged("wrongpass"))

            sut.effect.test {
                sut.onIntent(AuthIntent.SubmitClicked)
                assertEquals(AuthEffect.ShowErrorToast(expected), awaitItem(), "Failed for error=$error")
                cancelAndIgnoreRemainingEvents()
            }
        }
    }

    @Test
    fun loginErrorMappingParsesStructuredJsonEnvelopeFallback() {
        val oauthJson =
            """{"error":{"code":"unauthorized","message":"Use OAuth",""" +
                """"details":{"reason":"oauth_only","providers":["google"],"has_email":false}}}"""
        val mapped = AuthErrorMapper.mapLoginError(AppError.Network.ClientError(401, oauthJson))
        assertEquals(AuthToastMessage.OAuthOnly(providers = listOf("google"), hasEmail = false), mapped)

        val noCredsJson =
            """{"error":{"code":"unauthorized","message":"No creds","details":{"reason":"no_credentials"}}}"""
        assertEquals(
            AuthToastMessage.Key("auth.login.errorNoCredentials"),
            AuthErrorMapper.mapLoginError(AppError.Network.ClientError(401, noCredsJson)),
        )
    }

    @Test
    fun appleCancellationIsSilentWhileFailureShowsToast() = runTest {
        val repo = FakeAuthRepository().apply { appleResult = AppResult.Failure(AppError.Auth.OAuthCancelled()) }
        val sut = createVm(repo)

        sut.effect.test {
            sut.onIntent(AuthIntent.AppleClicked)
            expectNoEvents()

            repo.appleResult = AppResult.Failure(AppError.Auth.OAuthFailed("apple"))
            sut.onIntent(AuthIntent.AppleClicked)
            assertEquals(
                AuthEffect.ShowErrorToast(AuthToastMessage.Key("auth.oauth.appleFailed")),
                awaitItem(),
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun oauthProviderCancellationIsSilentAndFailureShowsToast() = runTest {
        val repo = FakeAuthRepository().apply { loginResult = AppResult.Failure(AppError.Auth.OAuthCancelled()) }
        val sut = createVm(repo)

        sut.effect.test {
            sut.onIntent(AuthIntent.GoogleClicked)
            expectNoEvents()

            repo.loginResult = AppResult.Failure(AppError.Network.NoConnection())
            sut.onIntent(AuthIntent.TwitterClicked)
            assertEquals(
                AuthEffect.ShowErrorToast(AuthToastMessage.Key("toast.networkError")),
                awaitItem(),
            )
            assertEquals(listOf<AuthStrategy>(AuthStrategy.Google, AuthStrategy.Twitter), repo.loginCalls)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun loadingActionTracksInFlightActionAndBlocksConcurrentRequests() = runTest {
        val standardDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(standardDispatcher)
        val gate = CompletableDeferred<Unit>()
        val repo = FakeAuthRepository().apply { pendingGate = gate }
        val sut = createVm(repo = repo, dispatcher = standardDispatcher)

        sut.onIntent(AuthIntent.GoogleClicked)
        assertEquals(AuthLoadAction.Google, sut.state.value.loading)
        assertTrue(sut.state.value.isBusy)

        // Concurrent tap on Apple and mode toggle are ignored while busy.
        sut.onIntent(AuthIntent.AppleClicked)
        sut.onIntent(AuthIntent.ToggleMode)
        assertEquals(AuthLoadAction.Google, sut.state.value.loading)
        assertEquals(AuthMode.Login, sut.state.value.mode)

        gate.complete(Unit)
        advanceUntilIdle()

        assertNull(sut.state.value.loading)
        assertEquals(listOf<AuthStrategy>(AuthStrategy.Google), repo.loginCalls)
        assertEquals(0, repo.appleCalls)
    }

    @Test
    fun savedStateRestoresFieldsWithoutPersistingPassword() {
        val handle = SavedStateHandle()
        val first = createVm(savedStateHandle = handle)
        first.onIntent(AuthIntent.ToggleMode)
        first.onIntent(AuthIntent.UsernameChanged("bob"))
        first.onIntent(AuthIntent.EmailChanged("bob@example.com"))
        first.onIntent(AuthIntent.DisplayNameChanged("Bob"))
        first.onIntent(AuthIntent.PasswordChanged("supersecret"))

        val restored = createVm(savedStateHandle = handle)
        assertEquals(AuthMode.Signup, restored.state.value.mode)
        assertEquals("bob", restored.state.value.username)
        assertEquals("bob@example.com", restored.state.value.email)
        assertEquals("Bob", restored.state.value.displayName)
        assertEquals("", restored.state.value.password)
    }
}
