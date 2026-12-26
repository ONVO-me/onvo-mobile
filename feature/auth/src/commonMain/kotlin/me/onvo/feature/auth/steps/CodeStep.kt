package me.onvo.feature.auth.steps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.delay
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.components.CodeField
import me.onvo.design.components.Hint
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.account.AuthRules
import me.onvo.feature.auth.parts.AuthTools
import me.onvo.feature.auth.parts.SentTo
import me.onvo.feature.auth.parts.StepLink
import me.onvo.feature.auth.parts.leftToRight
import me.onvo.feature.auth.parts.message
import me.onvo.feature.auth.signin.SignInIntent
import me.onvo.feature.auth.signin.SignInState
import me.onvo.feature.auth.signin.SignInStep

/** The six digits from the mail. The last one sends them. */
@Composable
internal fun CodeStep(
    state: SignInState,
    tools: AuthTools,
    onIntent: (SignInIntent) -> Unit,
    clock: Clock = Clock.System,
) {
    val now by rememberNow(clock)
    // The clock decides which page this is.
    val current by rememberUpdatedState(state)
    val isExpired by remember { derivedStateOf { current.isExpired(now) } }
    if (isExpired) Expired(state, onIntent) else Entry(state, tools, { now }, onIntent)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Entry(
    state: SignInState,
    tools: AuthTools,
    now: () -> Instant,
    onIntent: (SignInIntent) -> Unit,
) {
    val problem = state.problem(SignInStep.Code)
    AuthStep(state, SignInStep.Code, onIntent, tr("auth.verifyCode.title"), tr("auth.verifyCode.intro"), actions = {
        when {
            // The field sends a full code by itself, but only once.
            state.isBusy || (state.code.text.length == AuthRules.CODE_LENGTH && problem != null) ->
                OnvoButton(tr("dm.retry"), { onIntent(SignInIntent.Next) }, size = ButtonSize.Large, fullWidth = true, isLoading = state.isBusy)
            tools.openMail != null ->
                OnvoButton(
                    title = tr("auth.code.openMail"),
                    onClick = tools.openMail,
                    icon = OnvoIcon.Mail,
                    kind = ButtonKind.Secondary,
                    size = ButtonSize.Large,
                    fullWidth = true,
                )
        }
    }) {
        Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg)) {
            SentTo(
                account = state.registration?.email ?: state.account,
                change = tr("auth.verifyCode.differentEmail"),
                onChange = { onIntent(SignInIntent.UseAnotherEmail) },
                enabled = !state.isAtWork,
            )
            CodeField(
                code = state.code.text,
                onCodeChange = { onIntent(SignInIntent.Type(SignInStep.Code, it)) },
                length = AuthRules.CODE_LENGTH,
                error = problem?.message(),
                enabled = !state.isBusy,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                StepLink(tr("auth.code.paste"), tools.pasteCode, enabled = !state.isBusy)
                Resend(state, now, onIntent)
            }
            Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xs)) {
                Clocked("auth.step.code.validFor") { state.secondsLeft(now()) }
                Hint(tr("auth.step.code.spam"))
            }
        }
    }
}

@Composable
private fun Resend(
    state: SignInState,
    now: () -> Instant,
    onIntent: (SignInIntent) -> Unit,
) {
    val current by rememberUpdatedState(state)
    val isWaiting by remember { derivedStateOf { current.secondsToResend(now()) > 0 } }
    when {
        state.isResending -> Quiet(tr("auth.verifyCode.resendPending"))
        isWaiting ->
            Box(Modifier.heightIn(min = OnvoSize.touch), contentAlignment = Alignment.CenterStart) {
                Clocked("auth.step.code.resendIn") { state.secondsToResend(now()) }
            }
        else -> StepLink(tr("auth.verifyCode.resend"), { onIntent(SignInIntent.Resend) }, enabled = !state.isAtWork)
    }
}

/** A text with a time in it. Only this text is built again every second. */
@Composable
private fun Clocked(
    key: String,
    seconds: () -> Int,
) {
    Text(
        text = tr(key, "time" to leftToRight(AuthRules.clock(seconds()))),
        style = OnvoTheme.type.meta.copy(fontFeatureSettings = "tnum"),
        color = OnvoTheme.colors.textSecondary,
    )
}

@Composable
private fun Quiet(text: String) =
    Box(Modifier.heightIn(min = OnvoSize.touch), contentAlignment = Alignment.CenterStart) {
        Text(text, style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
    }

@Composable
private fun Expired(
    state: SignInState,
    onIntent: (SignInIntent) -> Unit,
) {
    AuthStep(state, SignInStep.Code, onIntent, tr("auth.verifyCode.title"), tr("auth.verifyCode.expired"), actions = {
        OnvoButton(
            title = tr("auth.resume.discard"),
            onClick = { onIntent(SignInIntent.StartAgain) },
            icon = OnvoIcon.Refresh,
            size = ButtonSize.Large,
            fullWidth = true,
            isLoading = state.isBusy,
        )
    }) {
        StepLink(tr("auth.verifyCode.differentEmail"), { onIntent(SignInIntent.UseAnotherEmail) }, enabled = !state.isAtWork)
    }
}

/** The time, once a second, exactly when a second is over. */
@Composable
private fun rememberNow(clock: Clock) =
    produceState(clock.now(), clock) {
        while (true) {
            delay((1_000 - clock.now().toEpochMilliseconds().mod(1_000)).milliseconds)
            value = clock.now()
        }
    }
