package me.onvo.feature.auth.parts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import me.onvo.core.text.Strings
import me.onvo.design.theme.LocalLanguage
import me.onvo.domain.account.LoginFailure
import me.onvo.domain.account.SignInProvider
import me.onvo.feature.auth.signin.Problem
import me.onvo.feature.auth.signin.ProviderFailure
import me.onvo.navigation.SignInReason

/** What stands under the field. [ways] are the providers that work here. */
@Composable
@ReadOnlyComposable
fun Problem.message(ways: List<SignInProvider> = emptyList()): String = message(LocalLanguage.current, ways)

fun Problem.message(
    language: String,
    ways: List<SignInProvider> = emptyList(),
): String {
    fun text(key: String, vararg values: Pair<String, Any?>) = Strings.text(key, language, values.toMap())
    return when (this) {
        Problem.Empty -> text("auth.step.password.title")
        Problem.IdentifierMissing -> text("auth.forgot.required")
        is Problem.UnknownAccount -> text("auth.step.email.unknown", "identifier" to identifier)
        is Problem.Login -> failure.message(language, ways)
        Problem.UsernameInvalid -> text("auth.signup.errorUsername")
        Problem.UsernameTaken -> text("auth.name.taken")
        Problem.NameInvalid, Problem.Refused -> text("auth.signup.errorGeneric")
        Problem.EmailInvalid -> text("settings.account.emailInvalid")
        Problem.EmailTaken -> text("auth.step.email.taken")
        Problem.PasswordShort -> text("auth.signup.errorPassword")
        Problem.PasswordsDiffer -> text("auth.reset.errorMatch")
        Problem.CodeWrong -> text("auth.verifyCode.invalid")
        Problem.CodeIncomplete -> text("auth.reset.codeIncomplete")
        Problem.CodeNotSent -> text("auth.forgot.sendError")
        Problem.MailDown -> text("auth.error.mail")
        is Problem.Wait -> Strings.plural("auth.error.wait", minutes, language)
        Problem.Limited -> text("toast.rateLimited")
        Problem.Offline -> text("auth.error.offline")
        Problem.Unreachable -> text("auth.error.unreachable")
    }
}

private fun LoginFailure.message(
    language: String,
    ways: List<SignInProvider>,
): String {
    fun text(key: String, vararg values: Pair<String, Any?>) = Strings.text(key, language, values.toMap())
    return when (this) {
        LoginFailure.WrongPassword -> text("auth.login.errorPassword")
        is LoginFailure.UseProvider -> {
            val names = providers.joinToString(" ${text("auth.android.or")} ") { it.label }
            when {
                // Only an email on file and no password yet: the reset code makes one.
                providers.isEmpty() -> text(if (canReset) "auth.login.errorPassword" else "auth.login.noWay")
                providers.none { it in ways } ->
                    text(if (canReset) "auth.login.elsewhere" else "auth.login.elsewhereNoEmail", "providers" to names)
                else -> text(if (canReset) "auth.login.errorOauth" else "auth.login.errorOauthNoEmail", "providers" to names)
            }
        }
        LoginFailure.NoCredentials -> text("auth.login.noWay")
        LoginFailure.Suspended -> text("profile.unavailable.suspended")
        LoginFailure.Limited -> text("auth.login.errorRateLimited")
        LoginFailure.Offline -> text("auth.error.offline")
        LoginFailure.Other -> text("auth.error.unreachable")
    }
}

fun ProviderFailure.message(
    provider: SignInProvider,
    language: String,
): String {
    val values = mapOf("provider" to provider.label)
    return when (this) {
        ProviderFailure.Unavailable -> Strings.text("auth.oauth.unavailable", language, values)
        ProviderFailure.NotStarted -> Strings.text("auth.oauth.startError", language, values)
        ProviderFailure.Refused -> Strings.text("auth.callback.failed", language)
        ProviderFailure.Suspended -> Strings.text("profile.unavailable.suspended", language)
        ProviderFailure.Limited -> Strings.text("toast.rateLimited", language)
        ProviderFailure.Offline -> Strings.text("auth.error.offline", language)
    }
}

/** What the sheet says an account is good for. */
val SignInReason.titleKey: String
    get() = when (this) {
        SignInReason.Post, SignInReason.React -> "auth.reason.post"
        SignInReason.Follow -> "auth.reason.follow"
        SignInReason.Save, SignInReason.Library -> "auth.reason.library"
        SignInReason.Rate -> "auth.reason.rate"
        SignInReason.Bookmarks -> "auth.reason.bookmarks"
        SignInReason.Notifications -> "auth.reason.notifications"
        SignInReason.Messages -> "auth.reason.messages"
        SignInReason.Profile -> "auth.reason.profile"
        SignInReason.Build -> "auth.reason.build"
        SignInReason.Host -> "auth.reason.host"
        SignInReason.Join -> "auth.reason.play"
        SignInReason.Settings -> "auth.reason.settings"
        SignInReason.General, SignInReason.Approve, SignInReason.Plans -> "auth.reason.any"
    }

/** Names, addresses and codes run left to right inside of an Arabic sentence. */
internal fun leftToRight(text: String) = "\u2066$text\u2069"

/** Why no mail with the link to confirm the address was sent. */
internal fun Problem.mailMessage(language: String): String =
    if (this == Problem.CodeNotSent) Strings.text("verifyBanner.error", language) else message(language)
