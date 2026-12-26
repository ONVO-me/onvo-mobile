package me.onvo.feature.auth.steps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.components.InfoNote
import me.onvo.design.components.NoteTone
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.auth.parts.AccountForAutofill
import me.onvo.feature.auth.parts.DisplayNameField
import me.onvo.feature.auth.parts.IdentifierField
import me.onvo.feature.auth.parts.PasswordField
import me.onvo.feature.auth.parts.ProviderButtons
import me.onvo.feature.auth.parts.StepLink
import me.onvo.feature.auth.parts.StepPage
import me.onvo.feature.auth.parts.StepProgress
import me.onvo.feature.auth.parts.StrengthMeter
import me.onvo.feature.auth.parts.UsernameField
import me.onvo.feature.auth.parts.leftToRight
import me.onvo.feature.auth.parts.message
import me.onvo.feature.auth.parts.rememberFirstFocus
import me.onvo.feature.auth.signin.SignInIntent
import me.onvo.feature.auth.signin.SignInState
import me.onvo.feature.auth.signin.SignInStep
import me.onvo.feature.auth.signin.otherWays

/** One question for members and for new people. */
@Composable
internal fun IdentifierStep(
    state: SignInState,
    onIntent: (SignInIntent) -> Unit,
) {
    val next = { onIntent(SignInIntent.Next) }
    AuthStep(state, SignInStep.Identifier, onIntent, tr("auth.step.email.title"), tr("auth.step.email.text"), actions = {
        OnvoButton(tr("auth.step.continue"), next, size = ButtonSize.Large, fullWidth = true, isLoading = state.isBusy)
    }) {
        IdentifierField(
            text = state.identifier,
            onText = { onIntent(SignInIntent.Type(SignInStep.Identifier, it)) },
            label = tr("auth.login.identifierLabel"),
            prompt = tr("auth.login.identifierPlaceholder"),
            error = state.problem(SignInStep.Identifier)?.message(),
            onDone = next,
            focus = rememberFirstFocus(),
        )
    }
}

@Composable
internal fun PasswordStep(
    state: SignInState,
    onIntent: (SignInIntent) -> Unit,
) {
    val next = { onIntent(SignInIntent.Next) }
    val problem = state.problem(SignInStep.Password)
    val providers = problem.otherWays.filter { it in state.ways }
    val focus = LocalFocusManager.current
    // The way in is a button now, and the keyboard would hide it.
    LaunchedEffect(providers) { if (providers.isNotEmpty()) focus.clearFocus() }
    AuthStep(
        state = state,
        step = SignInStep.Password,
        onIntent = onIntent,
        title = tr("auth.step.password.title"),
        text = tr("auth.step.password.for", "identifier" to leftToRight(state.account)),
        actions = {
            OnvoButton(tr("auth.login.submit"), next, size = ButtonSize.Large, fullWidth = true, isLoading = state.isBusy)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
            if (state.hasRecovered) InfoNote(tr("auth.recover.done"), icon = OnvoIcon.CheckCircle, tone = NoteTone.Highlight)
            AccountForAutofill(state.account)
            PasswordField(
                text = state.password.text,
                onText = { onIntent(SignInIntent.Type(SignInStep.Password, it)) },
                label = tr("auth.login.passwordLabel"),
                prompt = tr("auth.login.passwordPlaceholder"),
                error = problem?.message(state.ways),
                onDone = next,
                focus = rememberFirstFocus(),
            )
            Column {
                StepLink(tr("auth.login.forgot"), { onIntent(SignInIntent.ForgotPassword) }, enabled = !state.isAtWork)
                if (state.canCreateAccount) {
                    val create = tr("auth.step.email.create", "email" to leftToRight(state.account))
                    StepLink(create, { onIntent(SignInIntent.CreateAccount) }, enabled = !state.isAtWork)
                }
            }
            if (providers.isNotEmpty()) {
                Text(tr("auth.step.password.other"), style = OnvoTheme.type.headline, modifier = Modifier.semantics { heading() })
                ProviderButtons(providers, state.running, !state.isAtWork, { onIntent(SignInIntent.Start(it)) })
            }
        }
    }
}

@Composable
internal fun UsernameStep(
    state: SignInState,
    onIntent: (SignInIntent) -> Unit,
) {
    val next = { onIntent(SignInIntent.Next) }
    AuthStep(state, SignInStep.Username, onIntent, tr("auth.step.username.title"), tr("auth.step.username.text"), actions = {
        OnvoButton(tr("auth.step.continue"), next, size = ButtonSize.Large, fullWidth = true, isLoading = state.isBusy)
    }) {
        UsernameField(
            username = state.username,
            onText = { onIntent(SignInIntent.Type(SignInStep.Username, it)) },
            problem = state.problem(SignInStep.Username),
            status = state.nameStatus,
            ideas = state.ideas,
            onPick = { onIntent(SignInIntent.PickIdea(it)) },
            onDone = next,
            focus = rememberFirstFocus(),
        )
    }
}

@Composable
internal fun NameStep(
    state: SignInState,
    onIntent: (SignInIntent) -> Unit,
) {
    val canGoOn = state.canUseName && state.name.isNotBlank()
    val next = { if (canGoOn) onIntent(SignInIntent.Next) }
    AuthStep(state, SignInStep.Name, onIntent, tr("auth.step.name.title"), tr("auth.step.name.text"), actions = {
        OnvoButton(tr("auth.step.continue"), next, size = ButtonSize.Large, fullWidth = true, enabled = canGoOn)
        OnvoButton(
            title = tr("auth.step.skip"),
            onClick = { onIntent(SignInIntent.SkipName) },
            kind = ButtonKind.Secondary,
            size = ButtonSize.Large,
            fullWidth = true,
        )
    }) {
        DisplayNameField(
            text = state.name,
            onText = { onIntent(SignInIntent.Type(SignInStep.Name, it)) },
            error = state.problem(SignInStep.Name)?.message(),
            onDone = next,
            focus = rememberFirstFocus(),
        )
    }
}

@Composable
internal fun NewPasswordStep(
    state: SignInState,
    onIntent: (SignInIntent) -> Unit,
) {
    val next = { onIntent(SignInIntent.Next) }
    val problem = state.problem(SignInStep.NewPassword)
    AuthStep(state, SignInStep.NewPassword, onIntent, tr("auth.step.newPassword.title"), tr("auth.strength.hint"), actions = {
        OnvoButton(tr("auth.step.continue"), next, size = ButtonSize.Large, fullWidth = true, isLoading = state.isBusy)
    }) {
        Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
            AccountForAutofill(state.account)
            PasswordField(
                text = state.newPassword.text,
                onText = { onIntent(SignInIntent.Type(SignInStep.NewPassword, it)) },
                label = tr("auth.login.passwordLabel"),
                prompt = tr("auth.signup.passwordPlaceholder"),
                error = problem?.message(),
                onDone = next,
                focus = rememberFirstFocus(),
                isNew = true,
                action = ImeAction.Next,
            )
            if (problem == null) StrengthMeter(state.strength)
        }
    }
}

/** Once after the first sign-in with a provider: the name the server chose, or a better one. */
@Composable
internal fun HandleStep(
    state: SignInState,
    onIntent: (SignInIntent) -> Unit,
) {
    val next = { onIntent(SignInIntent.Next) }
    AuthStep(state, SignInStep.Handle, onIntent, tr("auth.step.username.title"), tr("auth.step.username.text"), actions = {
        OnvoButton(tr("auth.step.continue"), next, size = ButtonSize.Large, fullWidth = true, isLoading = state.isBusy)
        // A handle can be long, so each button has the whole width.
        OnvoButton(
            title = tr("auth.step.username.keep", "handle" to leftToRight("@${state.givenHandle.orEmpty()}")),
            onClick = { onIntent(SignInIntent.KeepHandle) },
            kind = ButtonKind.Secondary,
            size = ButtonSize.Large,
            fullWidth = true,
            enabled = !state.isAtWork,
        )
    }) {
        UsernameField(
            username = state.handle,
            onText = { onIntent(SignInIntent.Type(SignInStep.Handle, it)) },
            problem = state.problem(SignInStep.Handle),
            status = state.nameStatus,
            ideas = state.ideas,
            onPick = { onIntent(SignInIntent.PickIdea(it)) },
            onDone = next,
            focus = rememberFirstFocus(),
        )
    }
}

/** The frame of a question: progress of a new account, the way back and the cross of the sheet. */
@Composable
internal fun AuthStep(
    state: SignInState,
    step: SignInStep,
    onIntent: (SignInIntent) -> Unit,
    title: String,
    text: String?,
    actions: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val place = SignInStep.registration.indexOf(step)
    val canClose = state.reason != null || step == SignInStep.Handle
    StepPage(
        title = title,
        text = text,
        // After a provider the account exists. There is nothing to go back to.
        onBack = if (step == SignInStep.Handle) null else ({ onIntent(SignInIntent.Back) }),
        onClose = if (canClose) ({ onIntent(SignInIntent.Leave) }) else null,
        progress = if (place >= 0) StepProgress(place + 1, SignInStep.registration.size) else null,
        actions = { actions() },
        content = { content() },
    )
}
