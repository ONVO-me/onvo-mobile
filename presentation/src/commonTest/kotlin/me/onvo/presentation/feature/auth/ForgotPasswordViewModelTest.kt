package me.onvo.presentation.feature.auth

import app.cash.turbine.test
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult

@OptIn(ExperimentalCoroutinesApi::class)
class ForgotPasswordViewModelTest {
    private val testDispatcher = UnconfinedTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(testDispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun testDispatchers(): DispatcherProvider =
        object : DispatcherProvider {
            override val main: CoroutineDispatcher = testDispatcher
            override val io: CoroutineDispatcher = testDispatcher
            override val default: CoroutineDispatcher = testDispatcher
            override val unconfined: CoroutineDispatcher = testDispatcher
        }

    private fun createVm(repo: FakeAuthRepository = FakeAuthRepository()): ForgotPasswordViewModel =
        ForgotPasswordViewModel(authRepository = repo, dispatchers = testDispatchers())

    @Test
    fun filterResetCodeNormalizesToEightAsciiAlphanumericUppercaseChars() {
        assertEquals("AB2CD3FG", filterResetCode(" ab2c-D3fg "))
        assertEquals("12345678", filterResetCode("1234-5678-90AB"))
        assertEquals("ABC123", filterResetCode("aبc!@#123"))
        assertEquals("", filterResetCode("   ---   "))
    }

    @Test
    fun threeStepFlowRequestSubmitDoneSucceeds() = runTest {
        val repo = FakeAuthRepository()
        val sut = createVm(repo)

        assertEquals(ForgotPasswordStep.Request, sut.state.value.step)
        assertFalse(sut.state.value.canRequest)

        sut.onIntent(ForgotPasswordIntent.IdentifierChanged("  alice@example.com  "))
        assertTrue(sut.state.value.canRequest)

        sut.onIntent(ForgotPasswordIntent.RequestCodeClicked)
        assertEquals(ForgotPasswordStep.Submit, sut.state.value.step)
        assertEquals(listOf("alice@example.com"), repo.requestResetCalls)

        sut.onIntent(ForgotPasswordIntent.CodeChanged("ab12-cd34-extra"))
        assertEquals("AB12CD34", sut.state.value.code)
        assertFalse(sut.state.value.canSubmit)

        sut.onIntent(ForgotPasswordIntent.NewPasswordChanged("short"))
        assertTrue(sut.state.value.showLengthError)
        assertFalse(sut.state.value.showMatchError)

        sut.onIntent(ForgotPasswordIntent.NewPasswordChanged("newpassword1"))
        sut.onIntent(ForgotPasswordIntent.ConfirmPasswordChanged("different1"))
        assertFalse(sut.state.value.showLengthError)
        assertTrue(sut.state.value.showMatchError)
        assertFalse(sut.state.value.canSubmit)

        sut.onIntent(ForgotPasswordIntent.ConfirmPasswordChanged("newpassword1"))
        assertFalse(sut.state.value.showMatchError)
        assertTrue(sut.state.value.canSubmit)

        sut.onIntent(ForgotPasswordIntent.SubmitResetClicked)
        assertEquals(ForgotPasswordStep.Done, sut.state.value.step)
        assertEquals(listOf(Triple("alice@example.com", "AB12CD34", "newpassword1")), repo.submitResetCalls)
    }

    @Test
    fun differentAccountClearsCodeAndPasswordsAndReturnsToRequest() {
        val repo = FakeAuthRepository()
        val sut = createVm(repo)

        sut.onIntent(ForgotPasswordIntent.IdentifierChanged("alice"))
        sut.onIntent(ForgotPasswordIntent.RequestCodeClicked)
        sut.onIntent(ForgotPasswordIntent.CodeChanged("ABCD1234"))
        sut.onIntent(ForgotPasswordIntent.NewPasswordChanged("newpassword1"))
        sut.onIntent(ForgotPasswordIntent.ConfirmPasswordChanged("newpassword1"))

        sut.onIntent(ForgotPasswordIntent.DifferentAccountClicked)

        assertEquals(ForgotPasswordStep.Request, sut.state.value.step)
        assertEquals("alice", sut.state.value.identifier)
        assertEquals("", sut.state.value.code)
        assertEquals("", sut.state.value.newPassword)
        assertEquals("", sut.state.value.confirmPassword)
    }

    @Test
    fun requestFailureEmitsGenericErrorToastAndStaysOnRequestStep() = runTest {
        val repo = FakeAuthRepository().apply { requestResetResult = AppResult.Failure(AppError.Network.NoConnection()) }
        val sut = createVm(repo)
        sut.onIntent(ForgotPasswordIntent.IdentifierChanged("alice"))

        sut.effect.test {
            sut.onIntent(ForgotPasswordIntent.RequestCodeClicked)
            assertEquals(
                ForgotPasswordEffect.ShowErrorToast(AuthToastMessage.Key("auth.reset.errorGeneric")),
                awaitItem(),
            )
            assertEquals(ForgotPasswordStep.Request, sut.state.value.step)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun submitValidatesLengthAndMatchBeforeNetworkCall() = runTest {
        val repo = FakeAuthRepository()
        val sut = createVm(repo)
        sut.onIntent(ForgotPasswordIntent.IdentifierChanged("alice"))
        sut.onIntent(ForgotPasswordIntent.RequestCodeClicked)
        sut.onIntent(ForgotPasswordIntent.CodeChanged("ABCD1234"))

        sut.effect.test {
            sut.onIntent(ForgotPasswordIntent.NewPasswordChanged("1234567"))
            sut.onIntent(ForgotPasswordIntent.ConfirmPasswordChanged("1234567"))
            sut.onIntent(ForgotPasswordIntent.SubmitResetClicked)
            assertEquals(
                ForgotPasswordEffect.ShowErrorToast(AuthToastMessage.Key("auth.reset.errorLength")),
                awaitItem(),
            )

            sut.onIntent(ForgotPasswordIntent.NewPasswordChanged("12345678"))
            sut.onIntent(ForgotPasswordIntent.ConfirmPasswordChanged("87654321"))
            sut.onIntent(ForgotPasswordIntent.SubmitResetClicked)
            assertEquals(
                ForgotPasswordEffect.ShowErrorToast(AuthToastMessage.Key("auth.reset.errorMatch")),
                awaitItem(),
            )
            assertTrue(repo.submitResetCalls.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun submitErrorsMapServerMessageGenericAndNetwork() = runTest {
        val cases =
            listOf(
                AppError.Auth.InvalidCredentials(message = "Invalid or expired code") to
                    AuthToastMessage.Raw("Invalid or expired code"),
                AppError.Auth.InvalidCredentials() to AuthToastMessage.Key("auth.reset.errorGeneric"),
                AppError.Network.NoConnection() to AuthToastMessage.Key("toast.networkError"),
            )

        for ((error, expected) in cases) {
            val repo = FakeAuthRepository().apply { submitResetResult = AppResult.Failure(error) }
            val sut = createVm(repo)
            sut.onIntent(ForgotPasswordIntent.IdentifierChanged("alice"))
            sut.onIntent(ForgotPasswordIntent.RequestCodeClicked)
            sut.onIntent(ForgotPasswordIntent.CodeChanged("ABCD1234"))
            sut.onIntent(ForgotPasswordIntent.NewPasswordChanged("password123"))
            sut.onIntent(ForgotPasswordIntent.ConfirmPasswordChanged("password123"))

            sut.effect.test {
                sut.onIntent(ForgotPasswordIntent.SubmitResetClicked)
                assertEquals(ForgotPasswordEffect.ShowErrorToast(expected), awaitItem())
                assertEquals(ForgotPasswordStep.Submit, sut.state.value.step)
                cancelAndIgnoreRemainingEvents()
            }
        }
    }

    @Test
    fun resetIntentRestoresInitialStateAfterDone() = runTest {
        val repo = FakeAuthRepository()
        val sut = createVm(repo)

        sut.onIntent(ForgotPasswordIntent.IdentifierChanged("alice@example.com"))
        sut.onIntent(ForgotPasswordIntent.RequestCodeClicked)
        sut.onIntent(ForgotPasswordIntent.CodeChanged("ABCD1234"))
        sut.onIntent(ForgotPasswordIntent.NewPasswordChanged("password123"))
        sut.onIntent(ForgotPasswordIntent.ConfirmPasswordChanged("password123"))
        sut.onIntent(ForgotPasswordIntent.SubmitResetClicked)
        assertEquals(ForgotPasswordStep.Done, sut.state.value.step)

        sut.onIntent(ForgotPasswordIntent.Reset)

        assertEquals(ForgotPasswordUiState(), sut.state.value)
    }
}
