package me.onvo.feature.auth.links

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.text.Strings
import me.onvo.design.components.EmptyArt
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.SystemBack
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.feature.auth.parts.AuthTools
import me.onvo.feature.auth.parts.NewPasswordFields
import me.onvo.feature.auth.parts.StepPage
import me.onvo.feature.auth.parts.authSurface
import me.onvo.feature.auth.parts.rememberAuthTools
import me.onvo.feature.auth.parts.rememberFirstFocus
import me.onvo.feature.auth.recovery.RecoveryField
import me.onvo.feature.auth.signin.PastedCode
import me.onvo.feature.auth.steps.RecoverCodeStep
import me.onvo.feature.auth.steps.RecoverStep
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Sheet
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** @param token from the link of a mail. Without one it starts with asking for a code. */
@Composable
fun ResetPasswordRoot(
    token: String?,
    identifier: String = "",
) {
    val model = koinViewModel<ResetPasswordViewModel>(key = "reset") { parametersOf(token, identifier) }
    val state by model.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    val language = LocalLanguage.current
    LaunchedEffect(model, language) {
        model.effects.collect { effect ->
            when (effect) {
                ResetPasswordEffect.Close -> navigator.dismiss()
                ResetPasswordEffect.Refused -> haptics.failure()
                ResetPasswordEffect.Updated -> haptics.success()
                ResetPasswordEffect.MailSent -> toasts.success(Strings.text("auth.verifyCode.resent", language))
                ResetPasswordEffect.SignIn -> {
                    navigator.dismiss()
                    navigator.present(Sheet.SignIn())
                }
            }
        }
    }
    val tools = rememberAuthTools(PastedCode::recovery) { model.onIntent(ResetPasswordIntent.Type(RecoveryField.Code, it)) }
    SystemBack(state.page == ResetPage.Recover || state.isPrecious) {
        if (!state.isLeaving) model.onIntent(ResetPasswordIntent.Back)
    }
    ResetPasswordScreen(state, tools, model::onIntent, navigator::dismiss)
}

/** The link in the mail about a forgotten password. */
@Composable
fun ResetPasswordScreen(
    state: ResetPasswordState,
    tools: AuthTools,
    onIntent: (ResetPasswordIntent) -> Unit,
    onClose: () -> Unit,
) {
    val next = { onIntent(ResetPasswordIntent.Next) }
    val back = { onIntent(ResetPasswordIntent.Back) }
    val type = { field: RecoveryField, text: String -> onIntent(ResetPasswordIntent.Type(field, text)) }
    AnimatedContent(state.page, Modifier.fillMaxSize().background(authSurface), { fade() }) { page ->
        when (page) {
            ResetPage.Link ->
                StepPage(tr("auth.reset.title"), null, null, onClose, actions = {
                    OnvoButton(tr("auth.reset.submit"), next, size = ButtonSize.Large, fullWidth = true, isLoading = state.link.isBusy)
                }) { NewPasswordFields(state.link, type, next, rememberFirstFocus()) }
            ResetPage.Recover -> RecoverStep(state.code, type, next, back, onClose)
            ResetPage.RecoverCode ->
                RecoverCodeStep(
                    recovery = state.code,
                    isBusy = state.code.isBusy || state.isLeaving,
                    tools = tools,
                    onType = type,
                    onSubmit = next,
                    onSendAgain = { onIntent(ResetPasswordIntent.SendAgain) },
                    onChange = back,
                    onBack = back,
                    onClose = onClose,
                )
            ResetPage.Dead ->
                Outcome(onClose) {
                    LinkOutcome(OutcomeArt.Bad(EmptyArt.Broken), tr("auth.reset.invalidTitle"), tr("auth.reset.invalidBody")) {
                        OnvoButton(tr("auth.reset.requestAgain"), next, size = ButtonSize.Large, fullWidth = true)
                    }
                }
            ResetPage.Done ->
                Outcome(onClose) {
                    LinkOutcome(OutcomeArt.Good(OnvoIcon.Check), tr("auth.reset.successTitle"), tr("auth.recover.done")) {
                        OnvoButton(tr("auth.login.submit"), next, size = ButtonSize.Large, fullWidth = true, isLoading = state.isLeaving)
                    }
                }
        }
    }
}

@Composable
private fun Outcome(
    onClose: () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        IconButton(OnvoIcon.Close, tr("common.close"), onClose, Modifier.align(Alignment.End))
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { content() }
    }
}
