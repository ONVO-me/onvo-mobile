package me.onvo.ui.feature.auth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nativra.cupertino.icons.CupertinoIcon
import io.github.nativra.cupertino.icons.CupertinoIcons
import io.github.nativra.ui.ExperimentalNativraUiApi
import io.github.nativra.ui.dropdown.AdaptiveDropDown
import io.github.nativra.ui.dropdown.AdaptiveDropDownItem
import io.github.nativra.ui.progress.AdaptiveCircularProgressIndicator
import io.github.nativra.ui.uikit.UIKitImage
import me.onvo.presentation.feature.auth.AuthEffect
import me.onvo.presentation.feature.auth.AuthIntent
import me.onvo.presentation.feature.auth.AuthLoadAction
import me.onvo.presentation.feature.auth.AuthMode
import me.onvo.presentation.feature.auth.AuthUiState
import me.onvo.presentation.feature.auth.AuthViewModel
import me.onvo.ui.common.GoogleLogo
import me.onvo.ui.common.ObserveAsEvents
import me.onvo.ui.common.OnvoBackdrop
import me.onvo.ui.common.OnvoWordmark
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.XLogo
import me.onvo.ui.common.tr
import me.onvo.ui.navigation.PlatformBackHandler
import me.onvo.ui.theme.GlassContainer
import me.onvo.ui.theme.GlassVariant
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoSpacing
import me.onvo.ui.theme.onvoGlass
import me.onvo.ui.theme.pressScale
import org.koin.compose.viewmodel.koinViewModel

private const val WEB_BASE_URL = "https://onvo.me"
private const val BRAND_APP_NAME = "onvo"
private val MARKDOWN_LINK_REGEX = Regex("""\[([^\]]+)]\(([^)]+)\)""")

private enum class AuthField {
    Identifier,
    Username,
    Email,
    DisplayName,
    Password,
}

/**
 * Unified Sign-In / Sign-Up screen ported 1:1 from iOS `AuthView.swift`.
 *
 * Liquid-Glass-driven screen: [OnvoBackdrop], 54dp [OnvoWordmark], [GlassContainer],
 * three providers (Apple · Google · X — full-width capsules on login, 60dp circular row
 * on sign-up), divider, glass capsule inputs, solid primary action, forgot password link,
 * markdown terms hint on sign-up, bottom mode-switch footer hidden while any field is focused,
 * top-trailing help menu, and full-screen [ForgotPasswordRoot].
 */
@OptIn(ExperimentalNativraUiApi::class)
@Composable
fun AuthRoot(
    onOpenUrl: (String) -> Unit,
    viewModel: AuthViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showForgot by remember { mutableStateOf(false) }
    var focusedField by remember { mutableStateOf<AuthField?>(null) }
    val focusManager = LocalFocusManager.current
    val scrollState = rememberScrollState()

    ObserveAsEvents(viewModel.effect) { effect ->
        when (effect) {
            is AuthEffect.ShowErrorToast -> ToastCenter.error(effect.message.resolve())
        }
    }

    PlatformBackHandler(enabled = showForgot) {
        showForgot = false
    }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { focusManager.clearFocus() })
                },
    ) {
        OnvoBackdrop(modifier = Modifier.fillMaxSize())

        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .imePadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(scrollState),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    modifier =
                        Modifier
                            .widthIn(max = 440.dp)
                            .fillMaxWidth()
                            .padding(horizontal = OnvoSpacing.xl)
                            .padding(top = 8.dp, bottom = OnvoSpacing.xl)
                            .animateContentSize(
                                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                            ),
                    verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    AuthHeader(mode = state.mode)

                    GlassContainer(
                        modifier = Modifier.fillMaxWidth(),
                        spacing = 14.dp,
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            AuthProviders(
                                state = state,
                                onApple = { viewModel.onIntent(AuthIntent.AppleClicked) },
                                onGoogle = { viewModel.onIntent(AuthIntent.GoogleClicked) },
                                onTwitter = { viewModel.onIntent(AuthIntent.TwitterClicked) },
                            )

                            AuthDivider()

                            AuthFields(
                                state = state,
                                focusedField = focusedField,
                                onFocusChanged = { field, isFocused ->
                                    if (isFocused) {
                                        focusedField = field
                                    } else if (focusedField == field) {
                                        focusedField = null
                                    }
                                },
                                onIntent = viewModel::onIntent,
                            )

                            AuthSubmitButton(
                                state = state,
                                onClick = {
                                    focusManager.clearFocus()
                                    viewModel.onIntent(AuthIntent.SubmitClicked)
                                },
                            )

                            if (state.mode == AuthMode.Login) {
                                Box(
                                    modifier =
                                        Modifier
                                            .padding(top = 2.dp)
                                            .heightIn(min = 44.dp)
                                            .clip(CircleShape)
                                            .clickable(
                                                enabled = !state.isBusy,
                                                role = Role.Button,
                                            ) {
                                                focusManager.clearFocus()
                                                showForgot = true
                                            }.padding(horizontal = OnvoSpacing.md),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = tr("auth.login.forgot"),
                                        style = OnvoFont.footnote.copy(fontWeight = FontWeight.Medium),
                                        color = OnvoColor.secondaryLabel,
                                    )
                                }
                            }

                            if (state.mode == AuthMode.Signup) {
                                AuthTermsHint(onOpenUrl = onOpenUrl)
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = focusedField == null,
                enter = fadeIn(animationSpec = tween(durationMillis = 200)),
                exit = fadeOut(animationSpec = tween(durationMillis = 200)),
            ) {
                AuthFooter(
                    mode = state.mode,
                    isBusy = state.isBusy,
                    onToggleMode = {
                        focusManager.clearFocus()
                        viewModel.onIntent(AuthIntent.ToggleMode)
                    },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = OnvoSpacing.xl)
                            .padding(bottom = OnvoSpacing.sm),
                )
            }
        }

        AuthHelpMenu(
            onOpenUrl = onOpenUrl,
            modifier =
                Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(horizontal = OnvoSpacing.lg, vertical = 8.dp),
        )

        AnimatedVisibility(
            visible = showForgot,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it }),
        ) {
            ForgotPasswordRoot(
                onDismiss = { showForgot = false },
            )
        }
    }
}

@Composable
private fun AuthHeader(mode: AuthMode) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = OnvoSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        OnvoWordmark(
            modifier = Modifier.height(54.dp),
            tint = OnvoColor.primary,
            contentDescription = BRAND_APP_NAME,
        )
        Text(
            text =
                tr(
                    if (mode == AuthMode.Login) {
                        "auth.login.description"
                    } else {
                        "auth.signup.description"
                    },
                ),
            style = OnvoFont.subheadline,
            color = OnvoColor.secondaryLabel,
            textAlign = TextAlign.Center,
        )
    }
}

@OptIn(ExperimentalNativraUiApi::class)
@Composable
private fun AuthHelpMenu(
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val menuLabel = tr("auth.help.menu")
    val termsLabel = tr("auth.help.terms")
    val privacyLabel = tr("auth.help.privacy")
    val supportLabel = tr("auth.help.support")
    val interactionSource = remember { MutableInteractionSource() }

    Box(modifier = modifier) {
        Box(
            modifier =
                Modifier
                    .size(44.dp)
                    .pressScale(interactionSource)
                    .onvoGlass(variant = GlassVariant.Regular, shape = CircleShape)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Button,
                        onClickLabel = menuLabel,
                    ) { expanded = true },
            contentAlignment = Alignment.Center,
        ) {
            CupertinoIcon(
                iconCode = CupertinoIcons.ellipsis,
                size = 17.dp,
                tint = OnvoColor.primary,
                contentDescription = menuLabel,
            )
        }

        AdaptiveDropDown(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            iosItems =
                listOf(
                    AdaptiveDropDownItem(
                        title = termsLabel,
                        iosIcon = UIKitImage.SystemName("doc.text"),
                        onClick = {
                            expanded = false
                            onOpenUrl("$WEB_BASE_URL/terms")
                        },
                    ),
                    AdaptiveDropDownItem(
                        title = privacyLabel,
                        iosIcon = UIKitImage.SystemName("lock.shield"),
                        onClick = {
                            expanded = false
                            onOpenUrl("$WEB_BASE_URL/privacy")
                        },
                    ),
                    AdaptiveDropDownItem(
                        title = supportLabel,
                        iosIcon = UIKitImage.SystemName("questionmark.circle"),
                        onClick = {
                            expanded = false
                            onOpenUrl("$WEB_BASE_URL/help")
                        },
                    ),
                ),
            materialContent = {
                DropdownMenuItem(
                    text = { Text(text = termsLabel, style = OnvoFont.body) },
                    leadingIcon = {
                        CupertinoIcon(
                            iconCode = CupertinoIcons.docText,
                            size = 18.dp,
                            tint = OnvoColor.primary,
                        )
                    },
                    onClick = {
                        expanded = false
                        onOpenUrl("$WEB_BASE_URL/terms")
                    },
                )
                DropdownMenuItem(
                    text = { Text(text = privacyLabel, style = OnvoFont.body) },
                    leadingIcon = {
                        CupertinoIcon(
                            iconCode = CupertinoIcons.lockShield,
                            size = 18.dp,
                            tint = OnvoColor.primary,
                        )
                    },
                    onClick = {
                        expanded = false
                        onOpenUrl("$WEB_BASE_URL/privacy")
                    },
                )
                DropdownMenuItem(
                    text = { Text(text = supportLabel, style = OnvoFont.body) },
                    leadingIcon = {
                        CupertinoIcon(
                            iconCode = CupertinoIcons.questionCircle,
                            size = 18.dp,
                            tint = OnvoColor.primary,
                        )
                    },
                    onClick = {
                        expanded = false
                        onOpenUrl("$WEB_BASE_URL/help")
                    },
                )
            },
        )
    }
}

@Composable
private fun AuthProviders(
    state: AuthUiState,
    onApple: () -> Unit,
    onGoogle: () -> Unit,
    onTwitter: () -> Unit,
) {
    val appleLabel = tr("auth.oauth.apple")
    val googleLabel = tr("auth.oauth.google")
    val xLabel = tr("auth.oauth.x")

    if (state.mode == AuthMode.Signup) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleProviderButton(
                label = appleLabel,
                kind = AuthLoadAction.Apple,
                state = state,
                onClick = onApple,
            ) {
                Icon(
                    imageVector = AppleLogoVector,
                    contentDescription = null,
                    tint = OnvoColor.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
            CircleProviderButton(
                label = googleLabel,
                kind = AuthLoadAction.Google,
                state = state,
                onClick = onGoogle,
            ) {
                GoogleLogo(modifier = Modifier.size(22.dp))
            }
            CircleProviderButton(
                label = xLabel,
                kind = AuthLoadAction.Twitter,
                state = state,
                onClick = onTwitter,
            ) {
                XLogo(modifier = Modifier.size(19.dp), tint = OnvoColor.primary)
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FullWidthProviderButton(
                title = appleLabel,
                kind = AuthLoadAction.Apple,
                state = state,
                onClick = onApple,
            ) {
                Icon(
                    imageVector = AppleLogoVector,
                    contentDescription = null,
                    tint = OnvoColor.primary,
                    modifier = Modifier.size(19.dp),
                )
            }
            FullWidthProviderButton(
                title = googleLabel,
                kind = AuthLoadAction.Google,
                state = state,
                onClick = onGoogle,
            ) {
                GoogleLogo(modifier = Modifier.size(19.dp))
            }
            FullWidthProviderButton(
                title = xLabel,
                kind = AuthLoadAction.Twitter,
                state = state,
                onClick = onTwitter,
            ) {
                XLogo(modifier = Modifier.size(19.dp), tint = OnvoColor.primary)
            }
        }
    }
}

@Composable
private fun FullWidthProviderButton(
    title: String,
    kind: AuthLoadAction,
    state: AuthUiState,
    onClick: () -> Unit,
    logo: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val dimmed = state.isBusy && state.loading != kind

    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .alpha(if (dimmed) 0.5f else 1f)
                .pressScale(interactionSource)
                .onvoGlass(variant = GlassVariant.Regular, shape = CircleShape)
                .clip(CircleShape)
                .clickable(
                    enabled = !state.isBusy,
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                ).padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.md),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.loading == kind) {
                AdaptiveCircularProgressIndicator(
                    modifier = Modifier.size(19.dp),
                    color = OnvoColor.primary,
                    strokeWidth = 2.dp,
                )
            } else {
                Box(
                    modifier = Modifier.size(19.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    logo()
                }
            }
            Text(
                text = title,
                style = OnvoFont.callout.copy(fontWeight = FontWeight.Medium),
                color = OnvoColor.primary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun CircleProviderButton(
    label: String,
    kind: AuthLoadAction,
    state: AuthUiState,
    onClick: () -> Unit,
    logo: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val dimmed = state.isBusy && state.loading != kind

    Box(
        modifier =
            Modifier
                .size(60.dp)
                .alpha(if (dimmed) 0.5f else 1f)
                .pressScale(interactionSource)
                .onvoGlass(variant = GlassVariant.Regular, shape = CircleShape)
                .clip(CircleShape)
                .semantics { contentDescription = label }
                .clickable(
                    enabled = !state.isBusy,
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClickLabel = label,
                    onClick = onClick,
                ),
        contentAlignment = Alignment.Center,
    ) {
        if (state.loading == kind) {
            AdaptiveCircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = OnvoColor.primary,
                strokeWidth = 2.dp,
            )
        } else {
            logo()
        }
    }
}

@Composable
private fun AuthDivider() {
    val lineColor = OnvoColor.primary.copy(alpha = 0.12f)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .height(1.dp)
                    .background(lineColor),
        )
        Text(
            text = tr("common.or").uppercase(),
            style =
                OnvoFont.caption2.copy(
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp,
                ),
            color = OnvoColor.secondaryLabel,
        )
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .height(1.dp)
                    .background(lineColor),
        )
    }
}

@Composable
private fun AuthFields(
    state: AuthUiState,
    focusedField: AuthField?,
    onFocusChanged: (AuthField, Boolean) -> Unit,
    onIntent: (AuthIntent) -> Unit,
) {
    val focusManager = LocalFocusManager.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        if (state.mode == AuthMode.Signup) {
            GlassTextField(
                placeholder = tr("auth.signup.usernamePlaceholder"),
                value = state.username,
                onValueChange = { onIntent(AuthIntent.UsernameChanged(it)) },
                iconCode = CupertinoIcons.at,
                active = focusedField == AuthField.Username,
                onFocusChanged = { onFocusChanged(AuthField.Username, it) },
                keyboardOptions =
                    KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Next,
                    ),
                keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
            )
            GlassTextField(
                placeholder = tr("auth.signup.emailPlaceholder"),
                value = state.email,
                onValueChange = { onIntent(AuthIntent.EmailChanged(it)) },
                iconCode = CupertinoIcons.envelope,
                active = focusedField == AuthField.Email,
                onFocusChanged = { onFocusChanged(AuthField.Email, it) },
                keyboardOptions =
                    KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next,
                    ),
                keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
            )
            GlassTextField(
                placeholder = tr("auth.signup.displayNamePlaceholder"),
                value = state.displayName,
                onValueChange = { onIntent(AuthIntent.DisplayNameChanged(it)) },
                iconCode = CupertinoIcons.personCropRectangle,
                active = focusedField == AuthField.DisplayName,
                onFocusChanged = { onFocusChanged(AuthField.DisplayName, it) },
                keyboardOptions =
                    KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        autoCorrectEnabled = true,
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Next,
                    ),
                keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
            )
        } else {
            GlassTextField(
                placeholder = tr("auth.login.identifierPlaceholder"),
                value = state.identifier,
                onValueChange = { onIntent(AuthIntent.IdentifierChanged(it)) },
                iconCode = CupertinoIcons.person,
                active = focusedField == AuthField.Identifier,
                onFocusChanged = { onFocusChanged(AuthField.Identifier, it) },
                keyboardOptions =
                    KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next,
                    ),
                keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
            )
        }

        GlassPasswordField(
            placeholder =
                tr(
                    if (state.mode == AuthMode.Login) {
                        "auth.login.passwordPlaceholder"
                    } else {
                        "auth.signup.passwordPlaceholder"
                    },
                ),
            value = state.password,
            showPassword = state.showPassword,
            active = focusedField == AuthField.Password,
            onValueChange = { onIntent(AuthIntent.PasswordChanged(it)) },
            onToggleVisibility = { onIntent(AuthIntent.TogglePasswordVisibility) },
            onFocusChanged = { onFocusChanged(AuthField.Password, it) },
            onSubmit = {
                focusManager.clearFocus()
                onIntent(AuthIntent.SubmitClicked)
            },
        )
    }
}

@Composable
private fun GlassTextField(
    placeholder: String,
    value: String,
    onValueChange: (String) -> Unit,
    iconCode: Int,
    active: Boolean,
    onFocusChanged: (Boolean) -> Unit,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions,
) {
    GlassFieldChrome(active = active) {
        Box(
            modifier = Modifier.width(22.dp),
            contentAlignment = Alignment.Center,
        ) {
            CupertinoIcon(
                iconCode = iconCode,
                size = 16.dp,
                tint = OnvoColor.secondaryLabel,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = OnvoFont.body.copy(color = OnvoColor.primary),
            cursorBrush = SolidColor(OnvoColor.primary),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            modifier =
                Modifier
                    .weight(1f)
                    .onFocusChanged { onFocusChanged(it.isFocused) },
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
}

@Composable
private fun GlassPasswordField(
    placeholder: String,
    value: String,
    showPassword: Boolean,
    active: Boolean,
    onValueChange: (String) -> Unit,
    onToggleVisibility: () -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    onSubmit: () -> Unit,
) {
    val toggleLabel = tr(if (showPassword) "auth.password.hide" else "auth.password.show")

    GlassFieldChrome(active = active) {
        Box(
            modifier = Modifier.width(22.dp),
            contentAlignment = Alignment.Center,
        ) {
            CupertinoIcon(
                iconCode = CupertinoIcons.lock,
                size = 16.dp,
                tint = OnvoColor.secondaryLabel,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = OnvoFont.body.copy(color = OnvoColor.primary),
            cursorBrush = SolidColor(OnvoColor.primary),
            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions =
                KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Go,
                ),
            keyboardActions = KeyboardActions(onGo = { onSubmit() }),
            modifier =
                Modifier
                    .weight(1f)
                    .onFocusChanged { onFocusChanged(it.isFocused) },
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
        Box(
            modifier =
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = toggleLabel,
                        onClick = onToggleVisibility,
                    ),
            contentAlignment = Alignment.Center,
        ) {
            CupertinoIcon(
                iconCode = if (showPassword) CupertinoIcons.eyeSlash else CupertinoIcons.eye,
                size = 15.dp,
                tint = OnvoColor.secondaryLabel,
                contentDescription = toggleLabel,
            )
        }
    }
}

@Composable
private fun GlassFieldChrome(
    active: Boolean,
    content: @Composable RowScope.() -> Unit,
) {
    val borderColor by animateColorAsState(
        targetValue = if (active) OnvoColor.primary.copy(alpha = 0.35f) else Color.Transparent,
        animationSpec = tween(durationMillis = 150),
        label = "authFieldFocusBorder",
    )

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(54.dp)
                .onvoGlass(variant = GlassVariant.Regular, shape = CircleShape)
                .border(width = 1.5.dp, color = borderColor, shape = CircleShape)
                .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun AuthSubmitButton(
    state: AuthUiState,
    onClick: () -> Unit,
) {
    val isDark = OnvoColor.systemBackground.luminance() < 0.5f
    val contentColor = if (isDark) Color.Black else Color.White
    val isSubmitting = state.loading == AuthLoadAction.Submit
    val dimmed = state.isBusy && !isSubmitting
    val interactionSource = remember { MutableInteractionSource() }

    val titleKey =
        when {
            isSubmitting && state.mode == AuthMode.Login -> "auth.login.submitPending"
            isSubmitting && state.mode == AuthMode.Signup -> "auth.signup.submitPending"
            state.mode == AuthMode.Login -> "auth.login.submit"
            else -> "auth.signup.submit"
        }

    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = OnvoSpacing.xs)
                .heightIn(min = 54.dp)
                .alpha(if (dimmed) 0.5f else 1f)
                .pressScale(interactionSource)
                .clip(CircleShape)
                .background(OnvoColor.primary, shape = CircleShape)
                .clickable(
                    enabled = !state.isBusy,
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                ).padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.md),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isSubmitting) {
                AdaptiveCircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = contentColor,
                    strokeWidth = 2.dp,
                )
            }
            Text(
                text = tr(titleKey),
                style = OnvoFont.headline.copy(fontWeight = FontWeight.SemiBold),
                color = contentColor,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun AuthTermsHint(onOpenUrl: (String) -> Unit) {
    val raw =
        tr(
            "auth.signup.terms",
            "terms" to "$WEB_BASE_URL/terms",
            "privacy" to "$WEB_BASE_URL/privacy",
        )
    val linkColor = OnvoColor.primary
    val annotated =
        remember(raw, linkColor, onOpenUrl) {
            buildMarkdownLinksString(
                raw = raw,
                linkColor = linkColor,
                onOpenUrl = onOpenUrl,
            )
        }
    Text(
        text = annotated,
        style = OnvoFont.caption1.copy(color = OnvoColor.secondaryLabel, textAlign = TextAlign.Center),
        modifier = Modifier.padding(top = 2.dp),
    )
}

@Composable
private fun AuthFooter(
    mode: AuthMode,
    isBusy: Boolean,
    onToggleMode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.heightIn(min = 44.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text =
                tr(
                    if (mode == AuthMode.Login) {
                        "auth.login.footerPrefix"
                    } else {
                        "auth.signup.footerPrefix"
                    },
                ),
            style = OnvoFont.subheadline,
            color = OnvoColor.secondaryLabel,
        )
        Text(
            text =
                tr(
                    if (mode == AuthMode.Login) {
                        "auth.login.footerLink"
                    } else {
                        "auth.signup.footerLink"
                    },
                ),
            style = OnvoFont.subheadline.copy(fontWeight = FontWeight.SemiBold),
            color = OnvoColor.primary,
            modifier =
                Modifier
                    .clip(CircleShape)
                    .clickable(
                        enabled = !isBusy,
                        role = Role.Button,
                        onClick = onToggleMode,
                    ).padding(horizontal = 4.dp, vertical = 6.dp),
        )
    }
}

internal fun buildMarkdownLinksString(
    raw: String,
    linkColor: Color,
    onOpenUrl: (String) -> Unit,
): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    for (match in MARKDOWN_LINK_REGEX.findAll(raw)) {
        if (match.range.first > cursor) {
            append(raw.substring(cursor, match.range.first))
        }
        val label = match.groupValues[1]
        val url = match.groupValues[2]
        val link =
            LinkAnnotation.Clickable(
                tag = url,
                styles =
                    TextLinkStyles(
                        style =
                            SpanStyle(
                                color = linkColor,
                                fontWeight = FontWeight.Medium,
                            ),
                    ),
                linkInteractionListener = { onOpenUrl(url) },
            )
        withLink(link) {
            append(label)
        }
        cursor = match.range.last + 1
    }
    if (cursor < raw.length) {
        append(raw.substring(cursor))
    }
}
