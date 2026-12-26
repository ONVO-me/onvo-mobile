package me.onvo.feature.auth.signin

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAutofillManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.text.Strings
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.SystemBack
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoMotion
import me.onvo.domain.session.SessionStore
import me.onvo.feature.auth.parts.AuthTools
import me.onvo.feature.auth.parts.authSurface
import me.onvo.feature.auth.parts.message
import me.onvo.feature.auth.parts.rememberAuthTools
import me.onvo.feature.auth.parts.rememberSupport
import me.onvo.feature.auth.recovery.RecoveryField
import me.onvo.feature.auth.steps.CodeStep
import me.onvo.feature.auth.steps.HandleStep
import me.onvo.feature.auth.steps.IdentifierStep
import me.onvo.feature.auth.steps.NameStep
import me.onvo.feature.auth.steps.NewPasswordStep
import me.onvo.feature.auth.steps.PasswordStep
import me.onvo.feature.auth.steps.RecoverCodeStep
import me.onvo.feature.auth.steps.RecoverStep
import me.onvo.feature.auth.steps.UsernameStep
import me.onvo.feature.auth.system.SavedPasswords
import me.onvo.feature.auth.welcome.WelcomeLinks
import me.onvo.feature.auth.welcome.WelcomeScreen
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.PublicAddress
import me.onvo.navigation.SignInReason
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** The whole screen of a phone without an account. Looking around leaves it. */
@Composable
fun WelcomeRoot() {
    val session = koinInject<SessionStore>()
    SignInRoot(reason = null, onLeave = session::lookAround)
}

/** The same questions for a guest who wants something that needs an account. */
@Composable
fun SignInSheetRoot(reason: SignInReason) {
    val navigator = LocalNavigator.current
    SignInRoot(reason, navigator::dismiss)
}

@Composable
private fun SignInRoot(
    reason: SignInReason?,
    onLeave: () -> Unit,
) {
    val model = koinViewModel<SignInViewModel>(key = "sign-in") { parametersOf(reason) }
    val state by model.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    val language = LocalLanguage.current
    val autofill = LocalAutofillManager.current
    val passwords = koinInject<SavedPasswords>()
    LaunchedEffect(model, language) {
        fun text(key: String) = Strings.text(key, language)
        model.effects.collect { effect ->
            when (effect) {
                is SignInEffect.Done -> {
                    haptics.success()
                    // One question about saving the password is enough.
                    if (passwords.asksItself) autofill?.cancel() else autofill?.commit()
                    if (effect.isNew) toasts.success(text("auth.step.code.done"))
                }
                SignInEffect.Leave -> {
                    autofill?.cancel()
                    onLeave()
                }
                SignInEffect.Refused -> haptics.failure()
                is SignInEffect.ProviderFailed -> {
                    haptics.failure()
                    toasts.error(effect.failure.message(effect.provider, language))
                }
                SignInEffect.MailSent -> toasts.success(text("auth.verifyCode.resent"))
                is SignInEffect.MailNotSent -> {
                    haptics.failure()
                    toasts.error(effect.problem.message(language))
                }
            }
        }
    }
    val isRecovering = state.step == SignInStep.RecoverCode
    val tools = rememberAuthTools(if (isRecovering) PastedCode::recovery else PastedCode::registration) { code ->
        model.onIntent(
            if (isRecovering) SignInIntent.TypeRecovery(RecoveryField.Code, code) else SignInIntent.Type(SignInStep.Code, code),
        )
    }
    val site = koinInject<PublicAddress>()
    val support = rememberSupport()
    val links = remember(navigator, site, support) {
        object : WelcomeLinks {
            override fun page(path: String) = navigator.openUrl(site.page(path))

            override fun support() = support()
        }
    }
    // While the app takes the login over there is no way back.
    SystemBack(state.step != null || state.isDone) { if (!state.isDone) model.onIntent(SignInIntent.Back) }
    SignInScreen(state, tools, links, model::onIntent)
}

/** The first page and the questions behind it. */
@Composable
fun SignInScreen(
    state: SignInState,
    tools: AuthTools,
    links: WelcomeLinks,
    onIntent: (SignInIntent) -> Unit,
) {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val isStill = LocalReduceMotion.current
    val focus = LocalFocusManager.current
    LaunchedEffect(state.step == null) { if (state.step == null) focus.clearFocus() }
    AnimatedContent(
        targetState = state.path.size to state.step,
        modifier = Modifier.fillMaxSize().background(authSurface),
        transitionSpec = {
            val isForward = targetState.first >= initialState.first
            if (isStill) fadeIn(tween(FADE)) togetherWith fadeOut(tween(FADE)) else push(isForward != isRtl)
        },
        contentKey = { it.second },
    ) { (_, step) -> Page(step, state, tools, links, onIntent) }
}

@Composable
private fun Page(
    step: SignInStep?,
    state: SignInState,
    tools: AuthTools,
    links: WelcomeLinks,
    onIntent: (SignInIntent) -> Unit,
) {
    val onBack = { onIntent(SignInIntent.Back) }
    val onClose = if (state.reason == null) null else ({ onIntent(SignInIntent.Leave) })
    val onType = { field: RecoveryField, text: String -> onIntent(SignInIntent.TypeRecovery(field, text)) }
    when (step) {
        null -> WelcomeScreen(state, links, onIntent)
        SignInStep.Identifier -> IdentifierStep(state, onIntent)
        SignInStep.Password -> PasswordStep(state, onIntent)
        SignInStep.Username -> UsernameStep(state, onIntent)
        SignInStep.Name -> NameStep(state, onIntent)
        SignInStep.NewPassword -> NewPasswordStep(state, onIntent)
        SignInStep.Code -> CodeStep(state, tools, onIntent)
        SignInStep.Handle -> HandleStep(state, onIntent)
        SignInStep.Recover -> RecoverStep(state.recovery, onType, { onIntent(SignInIntent.Next) }, onBack, onClose)
        SignInStep.RecoverCode ->
            RecoverCodeStep(
                recovery = state.recovery,
                isBusy = state.isAtWork,
                tools = tools,
                onType = onType,
                onSubmit = { onIntent(SignInIntent.Next) },
                onSendAgain = { onIntent(SignInIntent.SendRecoveryAgain) },
                onChange = { onIntent(SignInIntent.ChangeRecoveryAccount) },
                onBack = onBack,
                onClose = onClose,
            )
    }
}

/** The next question comes from the end of the line, the one before moves a little and fades. */
private fun push(fromRight: Boolean): ContentTransform {
    val way = if (fromRight) 1 else -1
    return (slideInHorizontally(OnvoMotion.layout()) { it / 3 * way } + fadeIn(tween(FADE, FADE / 3)))
        .togetherWith(slideOutHorizontally(OnvoMotion.layout()) { -it / 5 * way } + fadeOut(tween(FADE)))
}

private const val FADE = 180
