package me.onvo.feature.auth

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.domain.account.LoginFailure
import me.onvo.domain.account.SignInProvider
import me.onvo.domain.people.Author
import me.onvo.feature.auth.recovery.RecoveryField
import me.onvo.feature.auth.signin.NameStatus
import me.onvo.feature.auth.signin.Problem
import me.onvo.feature.auth.signin.ProviderFailure
import me.onvo.feature.auth.signin.SignInEffect
import me.onvo.feature.auth.signin.SignInIntent
import me.onvo.feature.auth.signin.SignInMemory
import me.onvo.feature.auth.signin.SignInState
import me.onvo.feature.auth.signin.SignInStep
import me.onvo.feature.auth.signin.SignInStep.Code
import me.onvo.feature.auth.signin.SignInStep.Handle
import me.onvo.feature.auth.signin.SignInStep.Identifier
import me.onvo.feature.auth.signin.SignInStep.Name
import me.onvo.feature.auth.signin.SignInStep.NewPassword
import me.onvo.feature.auth.signin.SignInStep.Password
import me.onvo.feature.auth.signin.SignInStep.Recover
import me.onvo.feature.auth.signin.SignInStep.RecoverCode
import me.onvo.feature.auth.signin.SignInStep.Username
import me.onvo.feature.auth.signin.SignInViewModel
import me.onvo.feature.auth.system.SavedLogin
import me.onvo.navigation.SignInReason

@OptIn(ExperimentalCoroutinesApi::class)
class SignInViewModelTest {
    private val clock = TestClock()
    private val auth = FakeAuth(clock)
    private val drawer = Drawer()
    private val memory = SignInMemory(drawer)
    private val passwords = FakePasswords()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun model(saved: SavedStateHandle = SavedStateHandle()) =
        SignInViewModel(SignInReason.General, auth, memory, passwords, saved, clock)

    private val SignInViewModel.now: SignInState get() = state.value

    private fun SignInViewModel.type(step: SignInStep, text: String) = onIntent(SignInIntent.Type(step, text))

    private fun SignInViewModel.next() = onIntent(SignInIntent.Next)

    /** At the question for the password, with the address and the name answered. */
    private fun atNewPassword(): SignInViewModel {
        val model = model()
        model.onIntent(SignInIntent.StartWithEmail)
        model.type(Identifier, "new@example.com")
        auth.answer(false)
        model.next()
        model.type(Username, "newbie")
        auth.answer(false)
        model.next()
        model.onIntent(SignInIntent.SkipName)
        model.type(NewPassword, "long enough")
        return model
    }

    /** At the code, with everything answered. */
    private fun atCode(): SignInViewModel {
        val model = atNewPassword()
        auth.answer(auth.registration())
        model.next()
        assertEquals(Code, model.now.step)
        return model
    }

    private fun SignInViewModel.enter(code: String) = type(Code, code)

    // Signing in

    @Test
    fun aKnownPersonIsAskedForThePassword() = runTest {
        val model = model()
        model.onIntent(SignInIntent.StartWithEmail)
        model.type(Identifier, " @maya ")
        auth.answer(true)
        model.next()
        assertEquals(listOf(Identifier, Password), model.now.path)
        model.type(Password, "secret password")
        auth.answer(Unit)
        model.effects.test {
            model.next()
            assertEquals(SignInEffect.Done(isNew = false), awaitItem())
        }
        assertEquals(listOf("exists maya", "login maya secret password"), auth.asked)
        assertTrue(model.now.isDone)
        assertEquals("", model.now.password.text, "a password is gone as soon as it worked")
        assertEquals(listOf("maya secret password"), passwords.offered)
        assertEquals(SignInMemory.EMAIL, memory.lastWay)
    }

    @Test
    fun anUnknownNameStaysAndAnUnknownAddressRegisters() = runTest {
        val model = model()
        model.onIntent(SignInIntent.StartWithEmail)
        model.type(Identifier, "nobody")
        auth.answer(false)
        model.next()
        assertEquals(Problem.UnknownAccount("nobody"), model.now.problem(Identifier))
        assertEquals(listOf(Identifier), model.now.path)
        model.type(Identifier, "new@example.com")
        assertNull(model.now.problem(Identifier), "a problem goes away with the text it was about")
        auth.answer(false)
        model.next()
        assertEquals(listOf(Identifier, Username), model.now.path)
        assertEquals(listOf("new"), model.now.ideas)
    }

    @Test
    fun tooManyQuestionsLeaveBothWaysOpen() = runTest {
        val model = model()
        model.onIntent(SignInIntent.StartWithEmail)
        model.type(Identifier, "new@example.com")
        auth.refuse(Refusals.limited())
        model.next()
        assertEquals(listOf(Identifier, Password), model.now.path)
        assertTrue(model.now.canCreateAccount)
        model.onIntent(SignInIntent.CreateAccount)
        assertEquals(listOf(Identifier, Username), model.now.path)
    }

    @Test
    fun aWrongPasswordKeepsTheIdentifier() = runTest {
        val model = model()
        model.onIntent(SignInIntent.StartWithEmail)
        model.type(Identifier, "maya")
        auth.answer(true)
        model.next()
        model.type(Password, "wrong")
        auth.refuse(Refusals.unauthorized(details = mapOf("reason" to "invalid_password")))
        model.next()
        assertEquals(Problem.Login(LoginFailure.WrongPassword), model.now.problem(Password))
        assertEquals("maya", model.now.identifier)
        assertTrue(passwords.offered.isEmpty(), "a wrong password is not worth saving")
        model.type(Password, "wrong again")
        assertNull(model.now.problem(Password))
    }

    @Test
    fun nothingIsSentWithoutAnAnswer() = runTest {
        val model = model()
        model.onIntent(SignInIntent.StartWithEmail)
        model.next()
        assertEquals(Problem.IdentifierMissing, model.now.problem(Identifier))
        model.onIntent(SignInIntent.CreateAccount)
        model.type(Username, "ab-c")
        model.next()
        assertEquals(Problem.UsernameInvalid, model.now.problem(Username))
        model.onIntent(SignInIntent.SkipName)
        model.type(NewPassword, "short")
        model.next()
        assertEquals(Problem.PasswordShort, model.now.problem(NewPassword))
        assertEquals(emptyList(), auth.asked)
    }

    @Test
    fun aSecondTapAsksNothing() = runTest {
        val model = model()
        model.onIntent(SignInIntent.StartWithEmail)
        model.type(Identifier, "maya")
        auth.gate = CompletableDeferred()
        auth.answer(true)
        model.next()
        model.next()
        model.onIntent(SignInIntent.Start(SignInProvider.Google))
        auth.gate?.complete(Unit)
        assertEquals(listOf("exists maya"), auth.asked)
        assertEquals(listOf(Identifier, Password), model.now.path)
    }

    // The password manager and a known face

    @Test
    fun aSavedLoginNeedsNoTyping() = runTest {
        passwords.login = SavedLogin("maya", "secret password")
        val model = model()
        auth.answer(Unit)
        model.onIntent(SignInIntent.StartWithEmail)
        assertEquals(listOf("login maya secret password"), auth.asked)
        assertTrue(model.now.isDone)
        assertTrue(passwords.offered.isEmpty(), "it is saved already")
    }

    @Test
    fun anOldSavedPasswordEndsAtItsQuestion() = runTest {
        passwords.login = SavedLogin("maya", "old password")
        val model = model()
        auth.refuse(Refusals.unauthorized(details = mapOf("reason" to "invalid_password")))
        model.onIntent(SignInIntent.StartWithEmail)
        assertEquals(listOf(Identifier, Password), model.now.path)
        model.onIntent(SignInIntent.Back)
        model.onIntent(SignInIntent.Back)
        model.onIntent(SignInIntent.StartWithEmail)
        assertEquals(1, auth.asked.size, "the manager asks once per sign-in")
    }

    @Test
    fun aKnownFaceComesBackTheWayItWent() = runTest {
        memory.remember(Author("7", "maya", "Maya Chen"))
        memory.lastWay = SignInMemory.EMAIL
        val typed = model()
        assertEquals("Maya Chen", typed.now.face?.name)
        typed.onIntent(SignInIntent.ContinueAsFace)
        assertEquals(listOf(Identifier, Password), typed.now.path)
        assertEquals("maya", typed.now.identifier)

        memory.lastWay = SignInProvider.Google.wire
        val tapped = model()
        auth.answer(FakeLogin())
        auth.answer(Unit)
        tapped.onIntent(SignInIntent.ContinueAsFace)
        assertEquals(listOf("open google", "install"), auth.asked)
        assertNull(memory.face, "somebody who is signed in needs no reminder")
    }

    // Registering

    @Test
    fun aNewAccountFromTheAddressToTheCode() = runTest {
        val model = atCode()
        assertEquals(listOf(Identifier, Username, Name, NewPassword, Code), model.now.path)
        assertEquals("register newbie new@example.com null", auth.asked.last())
        auth.answer(Unit)
        model.effects.test {
            model.enter("١٢٣٤٥٦")
            assertEquals(SignInEffect.Done(isNew = true), awaitItem())
        }
        assertEquals("confirm 123456", auth.asked.last(), "the last digit sends the code")
        assertEquals(listOf("new@example.com long enough"), passwords.offered)
    }

    @Test
    fun aTakenNameGoesBackToItsQuestion() = runTest {
        val model = atNewPassword()
        model.type(Name, "Newbie")
        auth.refuse(Refusals.conflict("Username taken"))
        model.next()
        assertEquals(listOf(Identifier, Username), model.now.path)
        assertEquals(Problem.UsernameTaken, model.now.problem(Username))
        assertEquals(NameStatus.Taken, model.now.nameStatus)
        assertEquals("Newbie", model.now.name)
        assertEquals("long enough", model.now.newPassword.text)
    }

    @Test
    fun aTakenAddressGoesBackToTheFirstQuestion() = runTest {
        val model = atNewPassword()
        auth.refuse(Refusals.conflict("Email taken"))
        model.next()
        assertEquals(listOf(Identifier), model.now.path)
        assertEquals(Problem.EmailTaken, model.now.problem(Identifier))
    }

    @Test
    fun theFifthWrongCodeEndsTheRegistration() = runTest {
        val model = atCode()
        for (attempt in 1..4) {
            auth.refuse(Refusals.unauthorized("Invalid verification code"))
            model.enter("00000$attempt")
            assertEquals(Problem.CodeWrong, model.now.problem(Code))
            assertEquals("", model.now.code.text)
            assertFalse(model.now.isExpired(clock.now()))
        }
        auth.refuse(Refusals.unauthorized("Invalid verification code"))
        model.enter("000005")
        assertTrue(model.now.hasExpired)
        assertNull(auth.saved)

        // Everything is still there, so one tap sends a new code.
        auth.answer(auth.registration())
        model.onIntent(SignInIntent.StartAgain)
        assertFalse(model.now.isExpired(clock.now()))
        assertEquals(1, model.now.path.count { it == Code })
        assertNotNull(auth.saved)
    }

    @Test
    fun withoutAConnectionTheCodeStays() = runTest {
        val model = atCode()
        auth.refuse(Refusals.offline)
        model.enter("123456")
        assertEquals("123456", model.now.code.text)
        assertEquals(Problem.Offline, model.now.problem(Code))
        assertNotNull(auth.saved)
        auth.answer(Unit)
        model.next()
        assertTrue(model.now.isDone)
    }

    @Test
    fun aNameTakenWhileTheCodeWasOnItsWay() = runTest {
        val model = atCode()
        auth.refuse(Refusals.conflict("Username taken"))
        model.enter("123456")
        assertEquals(listOf(Identifier, Username), model.now.path)
        assertEquals(Problem.UsernameTaken, model.now.problem(Username))
        assertNull(auth.saved)
    }

    @Test
    fun anotherMailIsPossibleAfterAMinuteAndGivesNoTime() = runTest {
        val model = atCode()
        assertEquals(1800, model.now.secondsLeft(clock.now()))
        assertEquals(60, model.now.secondsToResend(clock.now()))
        val before = auth.asked.size
        model.onIntent(SignInIntent.Resend)
        assertEquals(before, auth.asked.size)
        clock += 60.seconds
        auth.answer(Unit)
        model.effects.test {
            model.onIntent(SignInIntent.Resend)
            assertEquals(SignInEffect.MailSent, awaitItem())
        }
        assertEquals(1740, model.now.secondsLeft(clock.now()))
        assertEquals(60, model.now.secondsToResend(clock.now()))
        clock += 1740.seconds
        assertTrue(model.now.isExpired(clock.now()))
    }

    @Test
    fun aMailThatCannotBeSentSaysWhy() = runTest {
        val model = atNewPassword()
        auth.refuse(Refusals.mailDown)
        model.next()
        assertEquals(NewPassword, model.now.step)
        assertEquals(Problem.MailDown, model.now.problem(NewPassword))

        auth.answer(auth.registration())
        model.next()
        clock += 60.seconds
        model.effects.test {
            skipItems(1)
            auth.refuse(Refusals.mailDown)
            model.onIntent(SignInIntent.Resend)
            assertEquals(SignInEffect.MailNotSent(Problem.MailDown), awaitItem())
            assertEquals(0, model.now.secondsToResend(clock.now()), "nothing was sent, so there is nothing to wait for")
            auth.refuse(Refusals.limited(91.seconds))
            model.onIntent(SignInIntent.Resend)
            assertEquals(SignInEffect.MailNotSent(Problem.Wait(2)), awaitItem())
            assertEquals(91, model.now.secondsToResend(clock.now()))
            clock += 91.seconds
            auth.refuse(Refusals.unauthorized("Registration expired or not found"))
            model.onIntent(SignInIntent.Resend)
            assertEquals(SignInEffect.Refused, awaitItem())
        }
        assertTrue(model.now.hasExpired)
    }

    /** A mail takes many seconds. Nobody is thrown forward out of a page they went back to. */
    @Test
    fun anAnswerDoesNotMoveSomebodyWhoWentBack() = runTest {
        val model = atNewPassword()
        auth.gate = CompletableDeferred()
        auth.answer(auth.registration())
        model.next()
        repeat(3) { model.onIntent(SignInIntent.Back) }
        auth.gate?.complete(Unit)
        assertEquals(listOf(Identifier), model.now.path)
        assertNotNull(model.now.registration, "the code can still be entered")

        auth.gate = CompletableDeferred()
        auth.answer(true)
        model.next()
        model.type(Identifier, "somebody else")
        auth.gate?.complete(Unit)
        assertEquals(listOf(Identifier), model.now.path)
    }

    @Test
    fun anotherAddressKeepsTheOtherAnswers() = runTest {
        val model = atCode()
        model.onIntent(SignInIntent.UseAnotherEmail)
        assertEquals(listOf(Identifier), model.now.path)
        assertEquals(listOf("new@example.com", "newbie"), listOf(model.now.identifier, model.now.username))
        assertNull(auth.saved)
    }

    // The username while it is typed

    @Test
    fun aPauseAsksWhetherTheNameIsFree() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val model = model()
        model.onIntent(SignInIntent.CreateAccount)
        auth.answer(true)
        for (text in listOf("m", "ma", "may", "maya")) model.type(Username, text)
        runCurrent()
        assertEquals(emptyList(), auth.asked)
        pause()
        assertEquals(listOf("exists maya"), auth.asked)
        assertEquals(NameStatus.Taken, model.now.nameStatus)
        assertTrue(model.now.ideas.isNotEmpty() && "maya" !in model.now.ideas)

        auth.answer(false)
        model.onIntent(SignInIntent.PickIdea(model.now.ideas.first()))
        pause()
        assertEquals(NameStatus.Free, model.now.nameStatus)
        model.next()
        pause()
        assertEquals(Name, model.now.step)
        assertEquals(2, auth.asked.size, "what is known is not asked again")
    }

    @Test
    fun theNameCheckIsSilentAfterTheServerHadEnough() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val model = model()
        model.onIntent(SignInIntent.CreateAccount)
        auth.refuse(Refusals.limited())
        model.type(Username, "maya")
        pause()
        model.type(Username, "maya2")
        pause()
        assertEquals(1, auth.asked.size)
        assertEquals(NameStatus.Unknown, model.now.nameStatus)
        clock += 61.seconds
        auth.answer(false)
        model.type(Username, "maya3")
        pause()
        assertEquals(NameStatus.Free, model.now.nameStatus)
    }

    private fun TestScope.pause() {
        advanceTimeBy(700)
        runCurrent()
    }

    // After a restart

    @Test
    fun aRegistrationSurvivesARestartUntilItEnds() = runTest {
        auth.saved = auth.registration(minutes = 1)
        val model = model()
        assertEquals("new@example.com", model.now.registration?.email)
        model.onIntent(SignInIntent.Resume)
        assertEquals(listOf(Code), model.now.path)
        clock += 61.seconds
        assertTrue(model.now.isExpired(clock.now()))
        model.onIntent(SignInIntent.StartAgain)
        assertEquals(listOf(Identifier, Username), model.now.path, "the password was never stored, so the questions start again")
        assertEquals("new@example.com", model.now.identifier)
        assertEquals(emptyList(), auth.asked)

        auth.saved = auth.registration(minutes = -1)
        assertNull(model().now.registration)
        assertNull(auth.saved)
    }

    @Test
    fun theSystemMayCloseTheAppWhileSomebodyLooksForTheMail() = runTest {
        val saved = SavedStateHandle()
        val first = model(saved)
        first.onIntent(SignInIntent.StartWithEmail)
        first.type(Identifier, "maya")
        auth.answer(true)
        first.next()
        first.type(Password, "never stored")
        first.onIntent(SignInIntent.ForgotPassword)
        auth.answer(Unit)
        first.next()
        assertEquals(RecoverCode, first.now.step)

        val second = model(saved)
        assertEquals(listOf(Identifier, Password, Recover, RecoverCode), second.now.path)
        assertEquals("maya", second.now.recovery.sentTo)
        assertEquals("", second.now.password.text)
        assertFalse(saved.keys().any { key -> saved.get<Any?>(key).toString().contains("never stored") })
    }

    // A forgotten password

    @Test
    fun aNewPasswordSignsInAtOnce() = runTest {
        val model = atRecoveryCode()
        auth.answer(Unit)
        auth.answer(Unit)
        model.next()
        assertEquals("new password code ABCD2345 maya", auth.asked[2])
        assertEquals("login maya new password", auth.asked[3])
        assertTrue(model.now.isDone)
    }

    @Test
    fun aNewPasswordThatDoesNotSignInIsAskedFor() = runTest {
        val model = atRecoveryCode()
        auth.answer(Unit)
        auth.refuse(Refusals.offline)
        model.next()
        assertEquals(listOf(Identifier, Password), model.now.path)
        assertTrue(model.now.hasRecovered)
        assertEquals("", model.now.recovery.password.text)
    }

    private fun atRecoveryCode(): SignInViewModel {
        val model = model()
        model.onIntent(SignInIntent.StartWithEmail)
        model.type(Identifier, "maya")
        auth.answer(true)
        model.next()
        model.onIntent(SignInIntent.ForgotPassword)
        assertEquals("maya", model.now.recovery.identifier)
        auth.answer(Unit)
        model.next()
        model.onIntent(SignInIntent.TypeRecovery(RecoveryField.Code, "abcd 2345"))
        model.onIntent(SignInIntent.TypeRecovery(RecoveryField.Password, "new password"))
        model.onIntent(SignInIntent.TypeRecovery(RecoveryField.Confirmation, "new password"))
        return model
    }

    // Google and X

    @Test
    fun aNewAccountIsAskedForItsName() = runTest {
        val model = model()
        auth.answer(FakeLogin(newUsername = "maya_4821"))
        model.onIntent(SignInIntent.Start(SignInProvider.Google))
        assertEquals(listOf(Handle), model.now.path)
        assertEquals("maya_4821", model.now.handle)

        model.type(Handle, "maya")
        auth.answers.clear()
        auth.refuse(Refusals.conflict("Username taken"))
        model.next()
        assertEquals(Problem.UsernameTaken, model.now.problem(Handle))

        model.type(Handle, "@maya_new")
        auth.answers.clear()
        auth.answer(Unit)
        auth.answer(Unit)
        model.next()
        assertEquals(listOf("open google", "choose maya", "choose maya_new", "install"), auth.asked)
        assertEquals("google", memory.lastWay)
    }

    @Test
    fun closingTheQuestionKeepsTheName() = runTest {
        for (way in listOf(SignInIntent.Back, SignInIntent.Leave, SignInIntent.KeepHandle, SignInIntent.Next)) {
            auth.asked.clear()
            val model = model()
            auth.answer(FakeLogin(newUsername = "maya_4821"))
            model.onIntent(SignInIntent.Start(SignInProvider.Google))
            auth.answer(Unit)
            model.onIntent(way)
            assertEquals(listOf("open google", "install"), auth.asked)
            assertTrue(model.now.isDone)
        }
    }

    @Test
    fun stoppingAtTheProviderIsNoFailure() = runTest {
        val model = model()
        model.effects.test {
            auth.refuse(me.onvo.core.error.AppError.Auth.OAuthCancelled())
            model.onIntent(SignInIntent.Start(SignInProvider.Google))
            expectNoEvents()
            auth.refuse(Refusals.suspended)
            model.onIntent(SignInIntent.Start(SignInProvider.Twitter))
            assertEquals(SignInEffect.ProviderFailed(ProviderFailure.Suspended, SignInProvider.Twitter), awaitItem())
        }
        assertNull(model.now.running)
        assertNull(memory.lastWay)
    }

    @Test
    fun answersAreNotInAnyText() = runTest {
        val model = atNewPassword()
        assertFalse(model.now.toString().contains("long enough"))
        assertFalse(SignInIntent.Type(Password, "secret").toString().contains("secret"))
        clock += 1.minutes
    }
}
