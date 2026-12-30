package me.onvo.feature.settings.account

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.format.OnvoFormat
import me.onvo.design.brand.ProviderBrand
import me.onvo.design.brand.ProviderMark
import me.onvo.design.components.ActionRow
import me.onvo.design.components.ErrorState
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.OnvoRow
import me.onvo.design.components.RowAccessory
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.domain.account.AccountClosing
import me.onvo.domain.account.AccountDetails
import me.onvo.domain.account.SignInProvider
import me.onvo.feature.settings.common.AccountExit
import me.onvo.feature.settings.common.SettingsEffects
import me.onvo.feature.settings.common.SettingsPage
import me.onvo.feature.settings.common.SettingsSkeleton
import me.onvo.feature.settings.common.rememberSay
import me.onvo.feature.settings.common.setting
import me.onvo.navigation.AppLink.SettingsSection
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.navigation.SettingsSubpage
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun AccountRoot(
    model: AccountViewModel = koinViewModel(),
    editor: ContactEditorViewModel = koinViewModel(),
    password: PasswordViewModel = koinViewModel(),
    exit: AccountExit = koinInject(),
) {
    val navigator = LocalNavigator.current
    val state by model.state.collectAsStateWithLifecycle()
    val contact by editor.state.collectAsStateWithLifecycle()
    val leaving by exit.running.collectAsStateWithLifecycle()
    val say = rememberSay()
    var showsPersonal by rememberSaveable { mutableStateOf(false) }
    SettingsEffects(model.effects, onCloseEditor = { showsPersonal = false })
    SettingsEffects(editor.effects, onCloseEditor = { editor.onIntent(ContactIntent.Close) })
    AccountScreen(
        state = state,
        onIntent = model::onIntent,
        onEdit = { editor.onIntent(ContactIntent.Open(it)) },
        onEditPersonal = { showsPersonal = true },
        onChangePassword = { password.onIntent(PasswordIntent.Open) },
        onOpen = navigator::open,
        onBack = navigator::back,
        isDeactivating = leaving == AccountExit.Step.Deactivating,
        onDeactivate = { exit.close(AccountClosing.Deactivate, say) },
    )
    ContactEditor(contact, editor::onIntent)
    PasswordSheet(password)
    if (showsPersonal) {
        state.account?.let { ProfileSetup(it.id, isPrompt = false, onDismiss = { showsPersonal = false }) }
    }
}

@Composable
fun AccountScreen(
    state: AccountState,
    onIntent: (AccountIntent) -> Unit,
    onEdit: (Contact) -> Unit,
    onEditPersonal: () -> Unit,
    onChangePassword: () -> Unit,
    onOpen: (Route) -> Unit,
    onBack: () -> Unit,
    isDeactivating: Boolean = false,
    onDeactivate: () -> Unit = {},
) {
    var asksToDeactivate by rememberSaveable { mutableStateOf(false) }
    SettingsPage(
        title = tr("settings.home.signIn"),
        onBack = onBack,
        isRefreshing = state.isRefreshing,
        onRefresh = { onIntent(AccountIntent.Refresh) },
    ) {
        val account = state.account
        when {
            account != null -> {
                SignIn(account, state, onIntent, onEdit)
                Personal(onEditPersonal)
                GroupedSection(title = tr("settings.security.title")) {
                    ActionRow(
                        title = tr("settings.account.changePassword"),
                        onClick = onChangePassword,
                        modifier = Modifier.setting("settings.account.changePassword"),
                        icon = OnvoIcon.Lock,
                        accessory = RowAccessory.Chevron,
                    )
                    ActionRow(
                        title = tr("settings.home.sessions"),
                        onClick = { onOpen(Route.Settings(SettingsSection.Sessions)) },
                        icon = OnvoIcon.Computer,
                        accessory = RowAccessory.Chevron,
                    )
                }
                Providers(account.providers)
                GroupedSection(title = tr("settings.account.dangerZone")) {
                    ActionRow(
                        title = tr("settings.account.deactivate"),
                        onClick = { asksToDeactivate = true },
                        modifier = Modifier.setting("settings.account.deactivate"),
                        detail = tr("settings.account.deactivateDesc"),
                        icon = OnvoIcon.EyeOff,
                        isLoading = isDeactivating,
                    )
                    ActionRow(
                        title = tr("settings.account.delete"),
                        onClick = { onOpen(Route.SettingsPage(SettingsSubpage.CloseAccount)) },
                        icon = OnvoIcon.Trash,
                        isDestructive = true,
                        accessory = RowAccessory.Chevron,
                    )
                }
            }
            state.error != null -> ErrorState(state.error, onRetry = { onIntent(AccountIntent.Refresh) }, isRetrying = state.isRefreshing)
            else -> SettingsSkeleton(3, 2, 2)
        }
    }
    if (asksToDeactivate) DeactivateDialog(onDeactivate) { asksToDeactivate = false }
}

@Composable
internal fun DeactivateDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) = ConfirmDialog(
    title = tr("settings.account.deactivate"),
    message = tr("settings.account.deactivateConfirmBody"),
    confirmTitle = tr("settings.account.deactivate"),
    onConfirm = onConfirm,
    onDismiss = onDismiss,
    isDestructive = true,
)

@Composable
private fun SignIn(
    account: AccountDetails,
    state: AccountState,
    onIntent: (AccountIntent) -> Unit,
    onEdit: (Contact) -> Unit,
) {
    GroupedSection(title = tr("settings.security.signIn")) {
        ContactRow(Contact.Username, OnvoIcon.Mention, account.username?.let { OnvoFormat.leftToRight("@$it") }, onEdit)
        ContactRow(
            contact = Contact.Email,
            icon = OnvoIcon.Mail,
            value = account.email,
            onEdit = onEdit,
            detail =
                account.email?.let {
                    tr(
                        if (account.emailVerified) "settings.security.verified" else "settings.security.notVerified",
                    )
                },
        )
        if (state.needsVerification) {
            val isSent = state.mail == AccountState.Mail.Sent
            ActionRow(
                title = tr(if (isSent) "verifyBanner.sentShort" else "verifyBanner.resend"),
                onClick = { onIntent(AccountIntent.SendVerification) },
                icon = if (isSent) OnvoIcon.Check else OnvoIcon.Send,
                isLoading = state.mail == AccountState.Mail.Sending,
                enabled = !isSent,
            )
        }
        ContactRow(Contact.Phone, OnvoIcon.Phone, account.phone, onEdit)
    }
}

@Composable
private fun ContactRow(
    contact: Contact,
    icon: OnvoIcon,
    value: String?,
    onEdit: (Contact) -> Unit,
    detail: String? = null,
) = ActionRow(
    title = tr(contact.key),
    onClick = { onEdit(contact) },
    modifier = Modifier.setting(contact.key),
    detail = detail,
    icon = icon,
    value = value?.ifBlank { null }?.let(OnvoFormat::leftToRight) ?: tr("settings.account.notSet"),
    accessory = RowAccessory.Chevron,
)

@Composable
private fun Personal(onEditPersonal: () -> Unit) {
    GroupedSection(title = tr("settings.security.personal")) {
        ActionRow(
            title = tr("setup.details"),
            onClick = onEditPersonal,
            modifier = Modifier.setting("setup.details"),
            icon = OnvoIcon.Person,
            accessory = RowAccessory.Chevron,
        )
    }
}

@Composable
private fun Providers(linked: Set<SignInProvider>) {
    GroupedSection(
        modifier = Modifier.setting("settings.security.linked"),
        title = tr("settings.security.linked"),
        footer = tr("settings.security.linkedNote"),
    ) {
        for (provider in SignInProvider.entries) {
            val brand =
                when (provider) {
                    SignInProvider.Google -> ProviderBrand.Google
                    SignInProvider.Apple -> ProviderBrand.Apple
                    SignInProvider.Twitter -> ProviderBrand.X
                }
            OnvoRow(
                title = provider.label,
                value = tr(if (provider in linked) "settings.account.connectedYes" else "settings.account.connectedNo"),
                leading = { Box(Modifier.widthIn(min = 26.dp), Alignment.Center) { ProviderMark(brand) } },
            )
        }
    }
}
