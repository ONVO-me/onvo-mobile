package me.onvo.feature.auth

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.test.runTest
import me.onvo.core.error.AppError
import me.onvo.domain.account.AuthRules
import me.onvo.feature.auth.notice.EmailReminder
import me.onvo.feature.auth.recovery.PasswordRecovery
import me.onvo.feature.auth.recovery.RecoveryField
import me.onvo.feature.auth.signin.PasswordStrength
import me.onvo.feature.auth.signin.PastedCode
import me.onvo.feature.auth.signin.Problem
import me.onvo.feature.auth.signin.ProviderFailure
import me.onvo.feature.auth.signin.UsernameIdeas

class RulesTest {
    @Test
    fun adviceAboutPasswords() {
        fun of(text: String) = PasswordStrength.of(text, listOf("maya_plays", "maya.chen@example.com"))
        assertEquals(PasswordStrength.None, of(""))
        assertEquals(PasswordStrength.Short, of("aB3!xyz"))
        for (weak in listOf("password1", "abcdefgh", "98765432", "aaaaaaaa", "Maya2024", "qwerty123", "chenchen")) {
            assertEquals(PasswordStrength.Weak, of(weak), weak)
        }
        for (good in listOf("river7stone", "Kite-9foxes")) assertTrue(of(good) >= PasswordStrength.Good, good)
        for (strong in listOf("correct horse battery staple", "tR7!pq9#LmZ2x")) assertEquals(PasswordStrength.Strong, of(strong), strong)
    }

    @Test
    fun ideasAreAlwaysValidUsernames() {
        assertEquals(listOf("maya_chen", "maya_chen_onvo"), UsernameIdeas.first("maya.chen+onvo@example.com", "").sorted())
        assertEquals("nora_lind", UsernameIdeas.first("x@example.com", "Nora  Lind").first())
        assertEquals(emptyList(), UsernameIdeas.first("12345@example.com", "مايا"))
        for (wanted in listOf("maya", "maya_99", "a".repeat(30), "_1a")) {
            val ideas = UsernameIdeas.instead(wanted)
            assertTrue(ideas.isNotEmpty(), wanted)
            assertTrue(ideas.all(AuthRules::isUsername), ideas.toString())
            assertFalse(wanted in ideas)
            assertEquals(ideas, UsernameIdeas.instead(wanted))
        }
    }

    @Test
    fun waitingIsToldInFullMinutes() {
        assertEquals(Problem.Wait(1), Problem.of(Refusals.limited(5.seconds)))
        assertEquals(Problem.Wait(2), Problem.of(Refusals.limited(61.seconds)))
        assertEquals(Problem.Wait(10), Problem.of(Refusals.limited(10.minutes)))
        assertEquals(Problem.Limited, Problem.of(Refusals.limited()))
        assertEquals(Problem.CodeNotSent, Problem.ofMail(AppError.Network.ServerError(500)))
        assertEquals(Problem.MailDown, Problem.ofMail(Refusals.mailDown))
        assertEquals(Problem.Offline, Problem.ofMail(Refusals.offline))
    }

    @Test
    fun failuresOfProviders() {
        assertNull(ProviderFailure.of(AppError.Auth.OAuthCancelled()))
        assertEquals(ProviderFailure.Refused, ProviderFailure.of(AppError.Auth.OAuthFailed("google")))
        assertEquals(ProviderFailure.Unavailable, ProviderFailure.of(Refusals.mailDown))
        assertEquals(ProviderFailure.Limited, ProviderFailure.of(Refusals.limited()))
        assertEquals(ProviderFailure.Offline, ProviderFailure.of(Refusals.offline))
        assertEquals(ProviderFailure.NotStarted, ProviderFailure.of(AppError.Network.ClientError(400)))
    }

    @Test
    fun laterCountsForAWeekAndOneAccount() {
        val clock = TestClock()
        val reminder = EmailReminder(Drawer())
        assertTrue(reminder.isDue("7", clock.now()))
        reminder.postpone("7", clock.now())
        assertFalse(reminder.isDue("7", clock.now() + 6.days))
        assertTrue(reminder.isDue("7", clock.now() + 7.days))
        assertTrue(reminder.isDue("7", clock.now() - 1.days), "a clock that was set back")
        assertTrue(reminder.isDue("8", clock.now()))
    }

    @Test
    fun aWrongCodeOffersANewOne() = runTest {
        val auth = FakeAuth(TestClock())
        val recovery = PasswordRecovery(auth)
        recovery.start("maya")
        recovery.type(RecoveryField.Identifier, " ")
        assertFalse(recovery.send())
        assertEquals(Problem.IdentifierMissing, recovery.state.value.problem(RecoveryField.Identifier))
        recovery.type(RecoveryField.Identifier, "maya")
        auth.answer(Unit)
        assertTrue(recovery.send())

        recovery.type(RecoveryField.Code, "ABCD")
        assertFalse(recovery.submit())
        assertEquals(Problem.CodeIncomplete, recovery.state.value.problem(RecoveryField.Code))
        assertFalse(recovery.state.value.needsNewCode)

        recovery.type(RecoveryField.Code, "ABCD 2345")
        recovery.type(RecoveryField.Password, "new password")
        recovery.type(RecoveryField.Confirmation, "new passwort")
        assertFalse(recovery.submit())
        assertEquals(Problem.PasswordsDiffer, recovery.state.value.problem(RecoveryField.Confirmation))

        recovery.type(RecoveryField.Confirmation, "new password")
        auth.refuse(Refusals.unauthorized("Invalid or expired reset code"))
        assertFalse(recovery.submit())
        assertTrue(recovery.state.value.needsNewCode)
        assertEquals("new password", recovery.state.value.password.text)
    }

    @Test
    fun aDeadLinkSaysSo() = runTest {
        val auth = FakeAuth(TestClock())
        assertTrue(PasswordRecovery(auth, "x").state.value.isLinkDead)
        val link = PasswordRecovery(auth, "a".repeat(48))
        assertFalse(link.state.value.isLinkDead)
        link.type(RecoveryField.Password, "new password")
        link.type(RecoveryField.Confirmation, "new password")
        auth.refuse(Refusals.unauthorized("This reset link is invalid or has expired."))
        assertFalse(link.submit())
        assertTrue(link.state.value.isLinkDead)
    }

    @Test
    fun `a code is found in what was copied`() {
        assertEquals("482913", PastedCode.registration("482913"))
        assertEquals("482913", PastedCode.registration("Your ONVO code is 482 913. It works for 30 minutes."))
        assertEquals("482913", PastedCode.registration("٤٨٢٩١٣"))
        assertEquals(null, PastedCode.registration("Call 0301234567"))
        assertEquals("ABCD2345", PastedCode.recovery(" abcd 2345\n"))
        assertEquals("ABCD2345", PastedCode.recovery("Reset your password with ABCD-2345"))
        assertEquals("ABCDEFGH", PastedCode.recovery("ABCDEFGH"))
        assertEquals(null, PastedCode.recovery("your password"))
    }
}
