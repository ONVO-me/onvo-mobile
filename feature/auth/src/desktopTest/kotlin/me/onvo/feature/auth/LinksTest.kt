package me.onvo.feature.auth

import app.cash.turbine.test
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.error.AppError
import me.onvo.domain.account.AccountDetails
import me.onvo.domain.session.LoginEnding
import me.onvo.domain.session.SessionState
import me.onvo.feature.auth.links.AuthorizeEffect
import me.onvo.feature.auth.links.AuthorizeIntent
import me.onvo.feature.auth.links.AuthorizeViewModel
import me.onvo.feature.auth.links.ResetPage
import me.onvo.feature.auth.links.ResetPasswordEffect
import me.onvo.feature.auth.links.ResetPasswordIntent
import me.onvo.feature.auth.links.ResetPasswordViewModel
import me.onvo.feature.auth.links.VerifyEmailIntent
import me.onvo.feature.auth.links.VerifyEmailViewModel
import me.onvo.feature.auth.links.VerifyPhase
import me.onvo.feature.auth.notice.AccountNoticeIntent
import me.onvo.feature.auth.notice.AccountNoticeViewModel
import me.onvo.feature.auth.notice.EmailReminder
import me.onvo.feature.auth.recovery.RecoveryField
import me.onvo.feature.auth.signin.SignInMemory

@OptIn(ExperimentalCoroutinesApi::class)
class LinksTest {
    private val clock = TestClock()
    private val auth = FakeAuth(clock)
    private val drawer = Drawer()
    private val memory = SignInMemory(drawer)
    private val session = FakeSession()
    private val account = FakeAccount(AccountDetails(id = "7", email = "maya@example.com", emailVerified = false))
    private val token = "a".repeat(48)

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    // The mail address

    @Test
    fun aLinkWithoutATokenAsksNothing() = runTest {
        assertEquals(VerifyPhase.Missing, VerifyEmailViewModel("", auth, account, session).state.value.phase)
        assertEquals(emptyList(), auth.asked)
    }

    @Test
    fun aConfirmedAddressShowsEverywhere() = runTest {
        session.state.value = FakeSession.member(isEmailVerified = false)
        auth.answer(Unit)
        assertEquals(VerifyPhase.Done, VerifyEmailViewModel(token, auth, account, session).state.value.phase)
        assertEquals(1, session.refreshes)
        assertEquals(1, account.loads)
    }

    @Test
    fun anOldLinkOffersAnotherMailToItsOwnerOnly() = runTest {
        auth.refuse(Refusals.unauthorized())
        val guest = VerifyEmailViewModel(token, auth, account, session)
        assertEquals(VerifyPhase.Refused, guest.state.value.phase)
        assertFalse(guest.state.value.canSendAgain)

        session.state.value = FakeSession.member(isEmailVerified = false)
        auth.refuse(Refusals.offline)
        val member = VerifyEmailViewModel(token, auth, account, session)
        assertEquals(VerifyPhase.Offline, member.state.value.phase)
        auth.refuse(Refusals.unauthorized())
        member.onIntent(VerifyEmailIntent.Retry)
        assertTrue(member.state.value.canSendAgain)
    }

    // The password

    private fun reset(token: String? = this.token, identifier: String = "") = ResetPasswordViewModel(token, identifier, auth, session, memory, FakePasswords())

    @Test
    fun aLinkSetsThePasswordAndLeadsToTheSignIn() = runTest {
        val model = reset()
        model.onIntent(ResetPasswordIntent.Type(RecoveryField.Password, "new password"))
        assertTrue(model.state.value.isPrecious)
        model.onIntent(ResetPasswordIntent.Type(RecoveryField.Confirmation, "new password"))
        model.effects.test {
            auth.answer(Unit)
            model.onIntent(ResetPasswordIntent.Next)
            assertEquals(ResetPasswordEffect.Updated, awaitItem())
            assertEquals(ResetPage.Done, model.state.value.page)
            model.onIntent(ResetPasswordIntent.Next)
            assertEquals(ResetPasswordEffect.SignIn, awaitItem())
        }
    }

    @Test
    fun theLoginOfThisDeviceMayHaveEndedWithIt() = runTest {
        session.state.value = FakeSession.member()
        session.onRefresh = { session.state.value = SessionState.Guest }
        val model = reset()
        model.onIntent(ResetPasswordIntent.Type(RecoveryField.Password, "new password"))
        model.onIntent(ResetPasswordIntent.Type(RecoveryField.Confirmation, "new password"))
        auth.answer(Unit)
        model.onIntent(ResetPasswordIntent.Next)
        model.effects.test {
            assertEquals(ResetPasswordEffect.Updated, awaitItem())
            model.onIntent(ResetPasswordIntent.Next)
            assertEquals(ResetPasswordEffect.SignIn, awaitItem())
        }
    }

    @Test
    fun aDeadLinkLeadsToACode() = runTest {
        val model = reset("short")
        assertEquals(ResetPage.Dead, model.state.value.page)
        model.onIntent(ResetPasswordIntent.AskForCode)
        model.onIntent(ResetPasswordIntent.Type(RecoveryField.Identifier, "maya"))
        auth.answer(Unit)
        model.onIntent(ResetPasswordIntent.Next)
        assertEquals(ResetPage.RecoverCode, model.state.value.page)
        model.onIntent(ResetPasswordIntent.Back)
        assertEquals(ResetPage.Recover, model.state.value.page)
        model.onIntent(ResetPasswordIntent.Back)
        assertEquals(ResetPage.Dead, model.state.value.page)
    }

    @Test
    fun theSettingsStartWithACode() = runTest {
        val model = reset(token = null, identifier = "maya@example.com")
        assertEquals(ResetPage.Recover, model.state.value.page)
        assertEquals("maya@example.com", model.state.value.code.identifier)
        model.effects.test {
            model.onIntent(ResetPasswordIntent.Back)
            assertEquals(ResetPasswordEffect.Close, awaitItem())
        }
    }

    // Another app

    @Test
    fun onlyAKnownAddressIsOpened() = runTest {
        val strange = AuthorizeViewModel("https://onvo.me/authorize?client_id=tv&redirect_uri=https%3A%2F%2Fevil.example", auth, session)
        assertNull(strange.state.value.appName)
        strange.effects.test {
            strange.onIntent(AuthorizeIntent.Refuse)
            strange.onIntent(AuthorizeIntent.Approve)
            expectNoEvents()
        }
        val tv = AuthorizeViewModel("https://onvo.me/authorize?client_id=tv&redirect_uri=onvotv%3A%2F%2Fauth&state=1", auth, session)
        assertEquals("ONVO TV", tv.state.value.appName)
        tv.effects.test {
            tv.onIntent(AuthorizeIntent.Refuse)
            assertEquals(AuthorizeEffect.GoTo("onvotv://auth?error=access_denied&state=1"), awaitItem())
            auth.refuse(Refusals.offline)
            tv.onIntent(AuthorizeIntent.Approve)
            assertTrue(tv.state.value.hasFailed)
            auth.refuse(AppError.Network.ClientError(400))
            tv.onIntent(AuthorizeIntent.Approve)
            assertNull(tv.state.value.appName)
        }
    }

    // Above the tabs

    private fun notice() = AccountNoticeViewModel(auth, account, session, memory, EmailReminder(drawer), clock)

    @Test
    fun aLoginThatEndedLeavesAFaceAndASignOutDoesNot() = runTest {
        session.state.value = FakeSession.member()
        val model = notice()
        session.state.value = SessionState.Guest
        session.ended.value = LoginEnding.Expired
        assertEquals(LoginEnding.Expired, model.state.value.ending)
        assertEquals("maya", model.state.value.face?.username)
        model.onIntent(AccountNoticeIntent.CloseEnding)
        assertNull(model.state.value.ending)
        assertEquals("Maya Chen", memory.face?.name, "the sign-in still knows who it was")

        session.state.value = FakeSession.member(username = "leo")
        session.state.value = SessionState.SignedOut
        assertNull(memory.face)
    }

    @Test
    fun aBlockedAccountLeavesNoFace() = runTest {
        session.state.value = FakeSession.member()
        val model = notice()
        session.state.value = SessionState.Guest
        session.ended.value = LoginEnding.Blocked
        assertEquals(LoginEnding.Blocked, model.state.value.ending)
        assertNull(memory.face)
    }

    @Test
    fun theReminderWaitsAWeekAfterLater() = runTest {
        session.state.value = FakeSession.member(isEmailVerified = false)
        val model = notice()
        assertTrue(model.state.value.asksForEmail)
        model.onIntent(AccountNoticeIntent.Later)
        assertFalse(model.state.value.asksForEmail)
        assertFalse(notice().state.value.asksForEmail)
        clock += 8.days
        assertTrue(notice().state.value.asksForEmail)
        auth.answer(Unit)
        val again = notice()
        again.onIntent(AccountNoticeIntent.SendMail)
        assertFalse(again.state.value.asksForEmail)
    }

    @Test
    fun anAccountWithoutAnAddressIsNotReminded() = runTest {
        account.server = AccountDetails(id = "7", email = null)
        session.state.value = FakeSession.member(isEmailVerified = false)
        assertFalse(notice().state.value.asksForEmail)
    }
}
