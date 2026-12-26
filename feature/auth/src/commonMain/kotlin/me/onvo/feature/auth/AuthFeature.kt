package me.onvo.feature.auth

import androidx.compose.runtime.Composable
import me.onvo.feature.auth.links.AuthorizeViewModel
import me.onvo.feature.auth.links.ResetPasswordRoot
import me.onvo.feature.auth.links.ResetPasswordViewModel
import me.onvo.feature.auth.links.VerifyEmailRoot
import me.onvo.feature.auth.links.VerifyEmailViewModel
import me.onvo.feature.auth.notice.AccountNoticeRoot
import me.onvo.feature.auth.notice.AccountNoticeViewModel
import me.onvo.feature.auth.notice.EmailReminder
import me.onvo.feature.auth.signin.SignInMemory
import me.onvo.feature.auth.signin.SignInSheetRoot
import me.onvo.feature.auth.signin.SignInViewModel
import me.onvo.feature.auth.signin.WelcomeRoot
import me.onvo.feature.auth.system.authSystemModule
import me.onvo.navigation.Feature
import me.onvo.navigation.Sheet
import me.onvo.navigation.SheetScope
import me.onvo.navigation.SheetStyle
import me.onvo.navigation.SignInReason
import me.onvo.navigation.Slot
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

object AuthFeature : Feature {
    override val modules = listOf(
        authSystemModule,
        module {
            single { SignInMemory(get()) }
            single { EmailReminder(get()) }
            viewModel { (reason: SignInReason?) -> SignInViewModel(reason, get(), get(), get(), get()) }
            viewModel { (token: String?, identifier: String) -> ResetPasswordViewModel(token, identifier, get(), get(), get(), get()) }
            viewModel { (token: String) -> VerifyEmailViewModel(token, get(), get(), get()) }
            viewModel { (url: String) -> AuthorizeViewModel(url, get(), get()) }
            viewModel { AccountNoticeViewModel(get(), get(), get(), get(), get()) }
        },
    )

    override fun SheetScope.sheets() {
        // Covers, because a careless swipe would lose what was typed. They have a cross.
        sheet<Sheet.SignIn>(SheetStyle.Cover) { SignInSheetRoot(it.reason) }
        sheet<Sheet.ResetPassword>(SheetStyle.Cover) { ResetPasswordRoot(it.token) }
        sheet<Sheet.RecoverPassword>(SheetStyle.Cover) { ResetPasswordRoot(token = null, identifier = it.email) }
        sheet<Sheet.VerifyEmail>(SheetStyle.Fitted) { VerifyEmailRoot(it.token) }
        // Sheet.Authorize is owned by AgentsFeature (keeps the single SheetScope registration).
    }

    override val slots = mapOf<Slot, @Composable () -> Unit>(
        Slot.Welcome to { WelcomeRoot() },
        Slot.AccountNotice to { AccountNoticeRoot() },
    )
}
