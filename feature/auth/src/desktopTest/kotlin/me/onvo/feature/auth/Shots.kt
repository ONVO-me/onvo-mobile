package me.onvo.feature.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.account.LoginFailure
import me.onvo.domain.account.PendingRegistration
import me.onvo.domain.account.SignInProvider
import me.onvo.domain.people.Author
import me.onvo.domain.session.LoginEnding
import me.onvo.feature.auth.links.AuthorizeScreen
import me.onvo.feature.auth.links.AuthorizeState
import me.onvo.feature.auth.links.ResetPage
import me.onvo.feature.auth.links.ResetPasswordScreen
import me.onvo.feature.auth.links.ResetPasswordState
import me.onvo.feature.auth.links.VerifyEmailScreen
import me.onvo.feature.auth.links.VerifyEmailState
import me.onvo.feature.auth.links.VerifyPhase
import me.onvo.feature.auth.notice.AccountNotice
import me.onvo.feature.auth.notice.AccountNoticeState
import me.onvo.feature.auth.parts.AuthTools
import me.onvo.feature.auth.recovery.RecoveryField
import me.onvo.feature.auth.recovery.RecoveryState
import me.onvo.feature.auth.signin.KnownFace
import me.onvo.feature.auth.signin.NameStatus
import me.onvo.feature.auth.signin.Problem
import me.onvo.feature.auth.signin.Secret
import me.onvo.feature.auth.signin.SignInMemory
import me.onvo.feature.auth.signin.SignInScreen
import me.onvo.feature.auth.signin.SignInState
import me.onvo.feature.auth.signin.SignInStep
import me.onvo.feature.auth.welcome.WelcomeLinks
import me.onvo.navigation.SignInReason
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.extremeShots
import me.onvo.testkit.shoot
import me.onvo.testkit.standardShots

/** Pictures of every page. They are looked at by people, the tests only make sure that they can be drawn. */
class Shots {
    private val ways = persistentListOf(SignInProvider.Google, SignInProvider.Twitter)
    private val fresh = SignInState(ways = ways)
    private val now = Clock.System.now()
    private val waiting = PendingRegistration("token", "maya@example.com", now + 24.minutes)
    private val author = Author("7", "maya", "Maya Haddad")
    private val tools = AuthTools(openMail = {})
    private val nowhere = object : WelcomeLinks {
        override fun page(path: String) = Unit

        override fun support() = Unit
    }

    private fun at(vararg steps: SignInStep) = fresh.copy(path = steps.toList().toPersistentList(), identifier = "maya@example.com")

    private fun picture(
        name: String,
        state: SignInState,
        specs: List<ShotSpec> = standardShots,
    ) = page(name, specs) { SignInScreen(state, tools, nowhere) {} }

    private fun page(
        name: String,
        specs: List<ShotSpec> = standardShots,
        content: @Composable () -> Unit,
    ) = shoot(name, specs, theme = { spec, inner -> OnvoTheme(spec.isDark, spec.language) { inner() } }) {
        Box(Modifier.fillMaxSize().background(OnvoTheme.colors.canvas)) { content() }
    }

    private fun sheet(name: String, content: @Composable () -> Unit) =
        page(name) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Bottom) {
                Box(Modifier.background(OnvoTheme.colors.sheet), contentAlignment = Alignment.BottomCenter) { content() }
            }
        }

    @Test
    fun welcome() {
        picture("welcome", fresh, standardShots + extremeShots)
        picture("welcome-returning", fresh.copy(lastWay = SignInProvider.Google.wire))
        picture("welcome-waiting", fresh.copy(registration = waiting))
        picture("welcome-face", fresh.copy(face = KnownFace("maya", "Maya Haddad"), lastWay = SignInMemory.EMAIL))
        picture("welcome-guest", fresh.copy(reason = SignInReason.Rate), standardShots + extremeShots)
        picture("welcome-running", fresh.copy(running = SignInProvider.Google))
    }

    @Test
    fun signIn() {
        picture("identifier", at(SignInStep.Identifier).copy(reason = SignInReason.Rate), standardShots + extremeShots)
        val unknown = at(SignInStep.Identifier).copy(identifier = "mayahaddad")
        picture("identifier-unknown", unknown.complain(Problem.UnknownAccount("mayahaddad"), SignInStep.Identifier))
        val password = at(SignInStep.Identifier, SignInStep.Password)
        picture("password", password.copy(password = Secret("nothing!")))
        picture("password-wrong", password.copy(password = Secret("nothing!")).complain(Problem.Login(LoginFailure.WrongPassword), SignInStep.Password))
        val social = Problem.Login(LoginFailure.UseProvider(listOf(SignInProvider.Google), canReset = true))
        picture("password-provider", password.complain(social, SignInStep.Password), standardShots + extremeShots)
    }

    @Test
    fun register() {
        val username = at(SignInStep.Identifier, SignInStep.Username).copy(username = "maya")
        picture("username", username.copy(username = "maya_plays", nameStatus = NameStatus.Free))
        picture(
            "username-taken",
            username.copy(nameStatus = NameStatus.Taken, ideas = persistentListOf("maya_plays", "maya27", "maya_onvo")),
            standardShots + extremeShots,
        )
        picture("name", at(SignInStep.Username, SignInStep.Name).copy(name = "Maya Haddad"))
        picture("new-password", at(SignInStep.Name, SignInStep.NewPassword).copy(newPassword = Secret("orbit-lemon-42")))
        val code = at(SignInStep.NewPassword, SignInStep.Code).copy(registration = waiting, resendAt = now + 41.seconds)
        picture("code", code.copy(code = Secret("482")), standardShots + extremeShots)
        picture("code-wrong", code.copy(code = Secret("482913")).complain(Problem.CodeWrong, SignInStep.Code))
        picture("code-expired", code.copy(hasExpired = true))
        picture("handle", at(SignInStep.Handle).copy(givenHandle = "maya_haddad_4821", handle = "maya_haddad_4821"))
    }

    @Test
    fun recovery() {
        val recovery = RecoveryState(identifier = "maya@example.com", sentTo = "maya@example.com")
        picture("recover", at(SignInStep.Password, SignInStep.Recover).copy(recovery = recovery))
        val code = at(SignInStep.Recover, SignInStep.RecoverCode)
        picture("recover-code", code.copy(recovery = recovery), standardShots + extremeShots)
        val wrong = recovery.copy(code = Secret("ABCD2345"), password = Secret("orbit-lemon-42")).complain(Problem.CodeWrong, RecoveryField.Code)
        picture("recover-code-wrong", code.copy(recovery = wrong))
        page("reset-link") { ResetPasswordScreen(ResetPasswordState(), tools, {}, {}) }
        page("reset-dead") { ResetPasswordScreen(ResetPasswordState(link = RecoveryState(isLinkDead = true), asked = ResetPage.Link), tools, {}, {}) }
        page("reset-done") { ResetPasswordScreen(ResetPasswordState(link = RecoveryState(isDone = true)), tools, {}, {}) }
    }

    @Test
    fun links() {
        for (phase in VerifyPhase.entries) {
            sheet("verify-${phase.name.lowercase()}") { VerifyEmailScreen(VerifyEmailState(phase, canSendAgain = true), {}, {}) }
        }
        sheet("authorize") { AuthorizeScreen(AuthorizeState("ONVO TV", author), {}, {}) }
        sheet("authorize-failed") { AuthorizeScreen(AuthorizeState("ONVO TV", author, hasFailed = true), {}, {}) }
        sheet("authorize-invalid") { AuthorizeScreen(AuthorizeState(), {}, {}) }
    }

    @Test
    fun notices() {
        page("notices", standardShots + extremeShots) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                val face = KnownFace("maya", "Maya Haddad")
                for (state in listOf(
                    AccountNoticeState(LoginEnding.Expired, face),
                    AccountNoticeState(LoginEnding.Blocked),
                    AccountNoticeState(asksForEmail = true),
                )) {
                    AccountNotice(state, true, {}, {}, {})
                }
            }
        }
    }
}
