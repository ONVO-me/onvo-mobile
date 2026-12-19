@file:Suppress("DEPRECATION")

package me.onvo.ui.feature.auth

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.domain.feature.auth.LoginCandidate
import me.onvo.presentation.feature.auth.login.LoginContract
import me.onvo.presentation.feature.auth.login.LoginViewModel
import me.onvo.presentation.feature.auth.reset.ResetPasswordViewModel
import me.onvo.presentation.feature.auth.signup.SignupViewModel
import org.jetbrains.compose.resources.DrawableResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * Temporary compatibility shims for RN-era auth entry points still referenced by
 * `OnvoNavHost`, `composeApp/App.kt`, and desktop screenshot/interaction tests until
 * the shell nav/DI PR switches callers to [AuthRoot] and [ForgotPasswordRoot].
 */
@Deprecated("Replaced by design-system OnvoWordmark / GoogleLogo / XLogo.")
data class LoginIcons(
    val logoWord: DrawableResource,
    val google: DrawableResource,
    val apple: DrawableResource,
    val twitter: DrawableResource,
    val backdrop: DrawableResource,
    val userIcon: DrawableResource? = null,
    val continueArrow: DrawableResource? = null,
)

@Deprecated("Replaced by design-system brand assets.")
val LocalLoginIcons = staticCompositionLocalOf<LoginIcons?> { null }

@Deprecated("Replaced by AuthRoot(onOpenUrl).")
@Composable
fun LoginRoot(
    onNavigateHome: () -> Unit,
    onNavigateSignup: () -> Unit,
    onNavigateForgotPassword: () -> Unit,
    onNavigateToPassword: (LoginCandidate) -> Unit,
    onOpenTerms: () -> Unit = {},
    viewModel: LoginViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        BasicTextField(
            value = state.identifier,
            onValueChange = { viewModel.onIntent(LoginContract.Intent.IdentifierChanged(it)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Deprecated("Replaced by AuthRoot(onOpenUrl).")
@Composable
fun LoginPasswordRoot(
    candidateId: String,
    username: String?,
    fullname: String?,
    avatarUrl: String?,
    emailOrPhone: String?,
    onBack: () -> Unit,
    onNavigateHome: () -> Unit,
    onNavigateForgotPassword: () -> Unit,
    viewModel: LoginViewModel = koinViewModel(),
) {
    Box(modifier = Modifier.fillMaxSize())
}

@Deprecated("Replaced by AuthRoot(onOpenUrl).")
@Composable
fun SignupRoot(
    onNavigateHome: () -> Unit,
    onNavigateLogin: () -> Unit,
    viewModel: SignupViewModel = koinViewModel(),
) {
    Box(modifier = Modifier.fillMaxSize())
}

@Deprecated("Replaced by ForgotPasswordRoot(onDismiss).")
@Composable
fun ResetPasswordRoot(
    onNavigateLogin: () -> Unit,
    viewModel: ResetPasswordViewModel = koinViewModel(),
) {
    Box(modifier = Modifier.fillMaxSize())
}

@Deprecated("Replaced by Settings EditFieldRoot in PR #34.")
@Composable
internal fun LoginPillInput(
    value: String,
    onValueChange: (String) -> Unit,
    @Suppress("unused") placeholder: String,
    @Suppress("unused") leadingIcon: DrawableResource?,
    enabled: Boolean,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        singleLine = true,
        keyboardOptions = keyboardOptions,
        modifier = Modifier.fillMaxWidth(),
    )
}
