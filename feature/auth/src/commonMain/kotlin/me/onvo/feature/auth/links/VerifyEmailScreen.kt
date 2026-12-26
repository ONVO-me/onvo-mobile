package me.onvo.feature.auth.links

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.text.Strings
import me.onvo.design.components.EmptyArt
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.Spinner
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.auth.parts.mailMessage
import me.onvo.navigation.LocalNavigator
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun VerifyEmailRoot(token: String) {
    val model = koinViewModel<VerifyEmailViewModel>(key = "verify") { parametersOf(token) }
    val state by model.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    val language = LocalLanguage.current
    LaunchedEffect(model, language) {
        model.effects.collect { effect ->
            when (effect) {
                VerifyEmailEffect.Verified -> haptics.success()
                VerifyEmailEffect.Sent -> {
                    toasts.success(Strings.text("verifyBanner.sent", language))
                    navigator.dismiss()
                }
                is VerifyEmailEffect.NotSent -> {
                    haptics.failure()
                    toasts.error(effect.problem.mailMessage(language))
                }
            }
        }
    }
    VerifyEmailScreen(state, model::onIntent, navigator::dismiss)
}

@Composable
fun VerifyEmailScreen(
    state: VerifyEmailState,
    onIntent: (VerifyEmailIntent) -> Unit,
    onClose: () -> Unit,
) {
    val title = tr("auth.verifyEmail.title")
    AnimatedContent(state.phase, transitionSpec = { fade() }, contentAlignment = Alignment.Center) { phase ->
        when (phase) {
            VerifyPhase.Working -> Working()
            VerifyPhase.Done ->
                LinkOutcome(OutcomeArt.Good(OnvoIcon.Check), title, tr("auth.verifyEmail.successText")) { GoToApp(onClose) }
            VerifyPhase.Refused, VerifyPhase.Missing -> {
                val text = if (phase == VerifyPhase.Missing) "auth.verifyEmail.missingToken" else "auth.verifyEmail.failed"
                LinkOutcome(OutcomeArt.Bad(EmptyArt.Broken), title, tr(text)) {
                    if (state.canSendAgain) {
                        OnvoButton(
                            title = tr("verifyBanner.resend"),
                            onClick = { onIntent(VerifyEmailIntent.SendAgain) },
                            size = ButtonSize.Large,
                            fullWidth = true,
                            isLoading = state.isSending,
                        )
                    } else {
                        GoToApp(onClose)
                    }
                }
            }
            VerifyPhase.Offline, VerifyPhase.Unreachable -> {
                val isOffline = phase == VerifyPhase.Offline
                val text = if (isOffline) "auth.error.offline" else "auth.error.unreachable"
                LinkOutcome(OutcomeArt.Bad(EmptyArt.Offline), title, tr(text)) {
                    OnvoButton(tr("dm.retry"), { onIntent(VerifyEmailIntent.Retry) }, size = ButtonSize.Large, fullWidth = true)
                }
            }
        }
    }
}

@Composable
private fun GoToApp(onClose: () -> Unit) =
    OnvoButton(tr("auth.verifyEmail.goToApp"), onClose, size = ButtonSize.Large, fullWidth = true)

@Composable
private fun Working() {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 300.dp).padding(OnvoSpacing.xl).semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg, Alignment.CenterVertically),
    ) {
        Spinner(size = 36.dp, color = OnvoTheme.colors.accent)
        Text(tr("auth.verifyEmail.pending"), style = OnvoTheme.type.headline, textAlign = TextAlign.Center)
        Text(
            tr("auth.verifyEmail.canClose"),
            style = OnvoTheme.type.meta,
            color = OnvoTheme.colors.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}
