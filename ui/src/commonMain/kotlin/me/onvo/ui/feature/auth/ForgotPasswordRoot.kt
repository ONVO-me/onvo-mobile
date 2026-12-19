package me.onvo.ui.feature.auth

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nativra.cupertino.icons.CupertinoIcon
import io.github.nativra.cupertino.icons.CupertinoIcons
import io.github.nativra.ui.ExperimentalNativraUiApi
import io.github.nativra.ui.navigation.AdaptiveScaffold
import io.github.nativra.ui.navigation.AdaptiveTopBar
import io.github.nativra.ui.navigation.UIKitUIBarButtonItem
import io.github.nativra.ui.progress.AdaptiveCircularProgressIndicator
import me.onvo.presentation.feature.auth.ForgotPasswordEffect
import me.onvo.presentation.feature.auth.ForgotPasswordIntent
import me.onvo.presentation.feature.auth.ForgotPasswordStep
import me.onvo.presentation.feature.auth.ForgotPasswordUiState
import me.onvo.presentation.feature.auth.ForgotPasswordViewModel
import me.onvo.ui.common.ObserveAsEvents
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.tr
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing
import me.onvo.ui.theme.pressScale
import org.koin.compose.viewmodel.koinViewModel

/**
 * Full-screen 3-step password reset flow ported 1:1 from iOS `ForgotPasswordSheet.swift`:
 *  1. Request code (email/username/phone)
 *  2. Enter 8-character uppercase A-Z0-9 code + new password (confirmed, >=8 chars, live validation)
 *  3. Done confirmation -> return to sign-in
 */
@OptIn(ExperimentalNativraUiApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ForgotPasswordRoot(
    onDismiss: () -> Unit,
    viewModel: ForgotPasswordViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val title = tr("auth.forgot.title")
    val backLabel = tr("auth.forgot.backToLogin")

    ObserveAsEvents(viewModel.effect) { effect ->
        when (effect) {
            is ForgotPasswordEffect.ShowErrorToast -> ToastCenter.error(effect.message.resolve())
        }
    }

    DisposableEffect(viewModel) {
        onDispose {
            viewModel.onIntent(ForgotPasswordIntent.Reset)
        }
    }

    AdaptiveScaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = OnvoColor.systemGroupedBackground,
        topBar = {
            AdaptiveTopBar(
                title = {
                    Text(
                        text = title,
                        style = OnvoFont.headline,
                        color = OnvoColor.label,
                    )
                },
                navigationIcon = {
                    TextButton(onClick = onDismiss) {
                        Text(
                            text = backLabel,
                            style = OnvoFont.body,
                            color = OnvoColor.brand,
                        )
                    }
                },
                colors =
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = OnvoColor.systemGroupedBackground,
                        titleContentColor = OnvoColor.label,
                    ),
                iosTitle = title,
                iosLeadingItems =
                    listOf(
                        UIKitUIBarButtonItem.title(
                            title = backLabel,
                            onClick = onDismiss,
                        ),
                    ),
            )
        },
    ) { contentPadding ->
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(OnvoColor.systemGroupedBackground)
                    .padding(contentPadding)
                    .imePadding()
                    .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            AnimatedContent(
                targetState = state.step,
                transitionSpec = {
                    fadeIn(tween(200)) togetherWith fadeOut(tween(150))
                },
                label = "forgotPasswordStep",
                modifier =
                    Modifier
                        .widthIn(max = 520.dp)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.lg),
            ) { step ->
                when (step) {
                    ForgotPasswordStep.Request ->
                        RequestStep(
                            state = state,
                            onIntent = viewModel::onIntent,
                        )
                    ForgotPasswordStep.Submit ->
                        SubmitStep(
                            state = state,
                            onIntent = viewModel::onIntent,
                        )
                    ForgotPasswordStep.Done ->
                        DoneStep(
                            working = state.working,
                            onDismiss = onDismiss,
                        )
                }
            }
        }
    }
}

@Composable
private fun RequestStep(
    state: ForgotPasswordUiState,
    onIntent: (ForgotPasswordIntent) -> Unit,
) {
    val focusManager = LocalFocusManager.current

    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl)) {
        GroupedFormSection(
            footer = tr("auth.forgot.description"),
        ) {
            FormInputRow(
                value = state.identifier,
                placeholder = tr("auth.forgot.identifierLabel"),
                onValueChange = { onIntent(ForgotPasswordIntent.IdentifierChanged(it)) },
                keyboardOptions =
                    KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Done,
                    ),
                keyboardActions =
                    KeyboardActions(
                        onDone = {
                            focusManager.clearFocus()
                            if (state.canRequest) onIntent(ForgotPasswordIntent.RequestCodeClicked)
                        },
                    ),
            )
        }

        BrandPrimaryButton(
            title = tr("auth.forgot.submit"),
            pendingTitle = tr("auth.forgot.submitPending"),
            working = state.working,
            enabled = state.canRequest,
            onClick = {
                focusManager.clearFocus()
                onIntent(ForgotPasswordIntent.RequestCodeClicked)
            },
        )
    }
}

@Composable
private fun SubmitStep(
    state: ForgotPasswordUiState,
    onIntent: (ForgotPasswordIntent) -> Unit,
) {
    val focusManager = LocalFocusManager.current

    val passwordFooterText =
        when {
            state.showLengthError -> tr("auth.reset.errorLength")
            state.showMatchError -> tr("auth.reset.errorMatch")
            else -> null
        }

    Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl)) {
        GroupedFormSection(
            header = tr("auth.reset.codeLabel"),
            footer = tr("auth.forgot.sentText", "identifier" to state.identifier),
        ) {
            FormInputRow(
                value = state.code,
                placeholder = tr("auth.reset.codePlaceholder"),
                onValueChange = { onIntent(ForgotPasswordIntent.CodeChanged(it)) },
                keyboardOptions =
                    KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Next,
                    ),
                keyboardActions =
                    KeyboardActions(
                        onNext = { focusManager.moveFocus(FocusDirection.Down) },
                    ),
            )
        }

        GroupedFormSection(
            header = tr("auth.reset.newPasswordLabel"),
            footer = passwordFooterText,
            footerIsError = passwordFooterText != null,
        ) {
            FormInputRow(
                value = state.newPassword,
                placeholder = tr("auth.reset.newPasswordPlaceholder"),
                onValueChange = { onIntent(ForgotPasswordIntent.NewPasswordChanged(it)) },
                isPassword = true,
                keyboardOptions =
                    KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Next,
                    ),
                keyboardActions =
                    KeyboardActions(
                        onNext = { focusManager.moveFocus(FocusDirection.Down) },
                    ),
            )
            HorizontalDivider(
                modifier = Modifier.padding(start = OnvoSpacing.lg),
                thickness = 0.5.dp,
                color = OnvoColor.separator,
            )
            FormInputRow(
                value = state.confirmPassword,
                placeholder = tr("auth.reset.confirmPlaceholder"),
                onValueChange = { onIntent(ForgotPasswordIntent.ConfirmPasswordChanged(it)) },
                isPassword = true,
                keyboardOptions =
                    KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                keyboardActions =
                    KeyboardActions(
                        onDone = {
                            focusManager.clearFocus()
                            if (state.canSubmit) onIntent(ForgotPasswordIntent.SubmitResetClicked)
                        },
                    ),
            )
        }

        BrandPrimaryButton(
            title = tr("auth.reset.submit"),
            pendingTitle = tr("auth.reset.submitPending"),
            working = state.working,
            enabled = state.canSubmit,
            onClick = {
                focusManager.clearFocus()
                onIntent(ForgotPasswordIntent.SubmitResetClicked)
            },
        )

        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(OnvoRadius.md))
                    .clickable(
                        enabled = !state.working,
                        role = Role.Button,
                    ) {
                        focusManager.clearFocus()
                        onIntent(ForgotPasswordIntent.DifferentAccountClicked)
                    },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = tr("auth.forgot.differentAccount"),
                style = OnvoFont.body,
                color = OnvoColor.secondaryLabel,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun DoneStep(
    working: Boolean,
    onDismiss: () -> Unit,
) {
    val backLabel = tr("auth.forgot.backToLogin")

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = OnvoSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CupertinoIcon(
                iconCode = CupertinoIcons.checkmarkSealFill,
                size = 52.dp,
                tint = OnvoColor.brand,
            )
            Text(
                text = tr("auth.reset.success"),
                style = OnvoFont.headline,
                color = OnvoColor.label,
                textAlign = TextAlign.Center,
            )
        }

        BrandPrimaryButton(
            title = backLabel,
            pendingTitle = backLabel,
            working = working,
            enabled = true,
            onClick = onDismiss,
        )
    }
}

@Composable
private fun GroupedFormSection(
    header: String? = null,
    footer: String? = null,
    footerIsError: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
    ) {
        if (!header.isNullOrEmpty()) {
            Text(
                text = header.uppercase(),
                style = OnvoFont.footnote,
                color = OnvoColor.secondaryLabel,
                modifier = Modifier.padding(horizontal = OnvoSpacing.lg),
            )
        }

        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(OnvoRadius.md))
                    .background(OnvoColor.secondarySystemGroupedBackground),
            content = content,
        )

        if (!footer.isNullOrEmpty()) {
            Text(
                text = footer,
                style = OnvoFont.footnote,
                color = if (footerIsError) OnvoColor.red else OnvoColor.secondaryLabel,
                modifier = Modifier.padding(horizontal = OnvoSpacing.lg),
            )
        }
    }
}

@Composable
private fun FormInputRow(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    isPassword: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = OnvoFont.body.copy(color = OnvoColor.label),
        cursorBrush = SolidColor(OnvoColor.brand),
        visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.md),
        decorationBox = { innerTextField ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = OnvoFont.body,
                        color = OnvoColor.placeholderText,
                        maxLines = 1,
                    )
                }
                innerTextField()
            }
        },
    )
}

@Composable
private fun BrandPrimaryButton(
    title: String,
    pendingTitle: String,
    working: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val active = enabled && !working
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(OnvoRadius.lg)

    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(vertical = OnvoSpacing.xs)
                .height(50.dp)
                .alpha(if (active) 1f else 0.45f)
                .pressScale(interactionSource)
                .clip(shape)
                .background(OnvoColor.brand, shape = shape)
                .clickable(
                    enabled = active,
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                ).padding(horizontal = OnvoSpacing.lg),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (working) {
                AdaptiveCircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = Color.White,
                    strokeWidth = 2.dp,
                )
            }
            Text(
                text = if (working) pendingTitle else title,
                style = OnvoFont.body.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
                textAlign = TextAlign.Center,
            )
        }
    }
}
