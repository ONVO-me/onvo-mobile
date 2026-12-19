package me.onvo.ui.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nativra.cupertino.icons.CupertinoIcon
import io.github.nativra.cupertino.icons.CupertinoIcons
import io.github.nativra.ui.ExperimentalNativraUiApi
import io.github.nativra.ui.dialog.AdaptiveAlertDialog
import io.github.nativra.ui.dialog.uikit.AlertDialogIosActionStyle
import io.github.nativra.ui.dialog.uikit.AlertDialogIosStyle
import io.github.nativra.ui.dropdown.AdaptiveDropDown
import io.github.nativra.ui.dropdown.AdaptiveDropDownItem
import io.github.nativra.ui.tabs.AdaptiveTabItem
import io.github.nativra.ui.tabs.AdaptiveTabRow
import me.onvo.domain.repository.AccountDeletionType
import me.onvo.domain.settings.LanguagePreference
import me.onvo.domain.settings.ThemePreference
import me.onvo.presentation.feature.settings.AccountEffect
import me.onvo.presentation.feature.settings.AccountField
import me.onvo.presentation.feature.settings.AccountUiState
import me.onvo.presentation.feature.settings.AccountViewModel
import me.onvo.presentation.feature.settings.AppearanceEffect
import me.onvo.presentation.feature.settings.AppearanceViewModel
import me.onvo.presentation.feature.settings.ChangePasswordEffect
import me.onvo.presentation.feature.settings.ChangePasswordViewModel
import me.onvo.presentation.feature.settings.EditFieldEffect
import me.onvo.presentation.feature.settings.EditFieldUiState
import me.onvo.presentation.feature.settings.EditFieldViewModel
import me.onvo.ui.common.ObserveAsEvents
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.tr
import me.onvo.ui.common.trNow
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoSpacing
import org.koin.compose.viewmodel.koinViewModel

/**
 * Account settings (ports iOS `AccountView` in `SettingsDetailViews.swift`):
 * Username, Email, Phone, Gender (with fixed save bug #13), Change Password, and
 * Deactivate/Delete account with centered `AdaptiveAlertDialog` confirmation.
 */
@OptIn(ExperimentalNativraUiApi::class)
@Composable
fun YourAccountRoot(
    onBack: () -> Unit,
    onNavigateUsername: () -> Unit = {},
    onNavigateEmail: () -> Unit = {},
    onNavigatePhone: () -> Unit = {},
    onNavigatePassword: () -> Unit = {},
    onSignedOut: () -> Unit = {},
    viewModel: AccountViewModel? = koinOrNull(),
) {
    val state = viewModel?.state?.collectAsStateWithLifecycle()?.value ?: AccountUiState()
    var confirmAction by remember { mutableStateOf<AccountDeletionType?>(null) }
    var genderMenuOpen by remember { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
        viewModel?.load()
    }

    if (viewModel != null) {
        ObserveAsEvents(viewModel.effect) { effect ->
            when (effect) {
                is AccountEffect.Error -> ToastCenter.error(effect.error.toSettingsToastMessage())
                AccountEffect.AccountRemoved -> {
                    onSignedOut()
                    onBack()
                }
            }
        }
    }

    val notSet = tr("settings.account.notSet")
    val genderOptions =
        listOf(
            "" to notSet,
            "male" to tr("settings.account.genderMale"),
            "female" to tr("settings.account.genderFemale"),
            "other" to tr("settings.account.genderOther"),
        )
    val selectedGenderLabel =
        genderOptions.firstOrNull { it.first == state.gender.selected }?.second ?: notSet

    SettingsScaffold(
        title = tr("settings.account.title"),
        onBack = onBack,
    ) { modifier ->
        Column(
            modifier =
                modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.md),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
        ) {
            SettingsGroupCard(header = tr("settings.account.signInCardTitle")) {
                SettingsNavRow(
                    title = tr("settings.account.username"),
                    trailingValue = state.username?.takeIf { it.isNotBlank() } ?: notSet,
                    onClick = onNavigateUsername,
                )
                SettingsRowDivider()
                SettingsNavRow(
                    title = tr("settings.account.email"),
                    trailingValue = state.email?.takeIf { it.isNotBlank() } ?: notSet,
                    onClick = onNavigateEmail,
                )
                SettingsRowDivider()
                SettingsNavRow(
                    title = tr("settings.account.phone"),
                    trailingValue = state.phone?.takeIf { it.isNotBlank() } ?: notSet,
                    onClick = onNavigatePhone,
                )
                SettingsRowDivider()
                Box {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable(
                                    enabled = !state.savingGender,
                                    role = Role.DropdownList,
                                ) { genderMenuOpen = true }
                                .padding(horizontal = OnvoSpacing.lg, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = tr("settings.account.gender"),
                            style = OnvoFont.body,
                            color = OnvoColor.label,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = selectedGenderLabel,
                            style = OnvoFont.body,
                            color = OnvoColor.secondaryLabel,
                        )
                        Spacer(Modifier.width(6.dp))
                        CupertinoIcon(
                            iconCode = CupertinoIcons.chevronDown,
                            size = 12.dp,
                            tint = OnvoColor.tertiaryLabel,
                        )
                    }
                    AdaptiveDropDown(
                        expanded = genderMenuOpen,
                        onDismissRequest = { genderMenuOpen = false },
                        iosItems =
                            genderOptions.map { (wire, label) ->
                                AdaptiveDropDownItem(
                                    title = label,
                                    onClick = {
                                        genderMenuOpen = false
                                        viewModel?.selectGender(wire)
                                    },
                                )
                            },
                    ) {
                        genderOptions.forEach { (wire, label) ->
                            DropdownMenuItem(
                                text = { Text(label, style = OnvoFont.body) },
                                onClick = {
                                    genderMenuOpen = false
                                    viewModel?.selectGender(wire)
                                },
                            )
                        }
                    }
                }
            }

            SettingsGroupCard {
                SettingsNavRow(
                    title = tr("settings.account.changePassword"),
                    onClick = onNavigatePassword,
                )
            }

            SettingsGroupCard(header = tr("settings.account.dangerZone")) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clickable(
                                enabled = !state.removingAccount,
                                role = Role.Button,
                            ) { confirmAction = AccountDeletionType.Deactivate }
                            .padding(horizontal = OnvoSpacing.lg, vertical = 13.dp),
                ) {
                    Text(
                        text = tr("settings.account.deactivate"),
                        style = OnvoFont.body,
                        color = OnvoColor.brand,
                    )
                }
                SettingsRowDivider()
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clickable(
                                enabled = !state.removingAccount,
                                role = Role.Button,
                            ) { confirmAction = AccountDeletionType.Delete }
                            .padding(horizontal = OnvoSpacing.lg, vertical = 13.dp),
                ) {
                    Text(
                        text = tr("settings.account.delete"),
                        style = OnvoFont.body,
                        color = OnvoColor.destructive,
                    )
                }
            }
        }
    }

    confirmAction?.let { action ->
        val isDelete = action == AccountDeletionType.Delete
        val actionTitle =
            if (isDelete) tr("settings.account.delete") else tr("settings.account.deactivate")
        val actionBody =
            if (isDelete) {
                tr("settings.account.deleteConfirmBody")
            } else {
                tr("settings.account.deactivateConfirmBody")
            }
        AdaptiveAlertDialog(
            onConfirm = {
                confirmAction = null
                viewModel?.performAccountAction(action)
            },
            onDismiss = { confirmAction = null },
            confirmText = actionTitle,
            dismissText = tr("common.cancel"),
            title = actionTitle,
            text = actionBody,
            iosDialogStyle = AlertDialogIosStyle.Alert,
            iosConfirmButtonStyle = AlertDialogIosActionStyle.Destructive,
            iosDismissButtonStyle = AlertDialogIosActionStyle.Cancel,
        )
    }
}

/**
 * Single account-field editor (ports iOS `EditFieldView.swift`) with 300 ms debounced username
 * availability check.
 */
@Composable
fun EditFieldRoot(
    field: AccountField,
    initial: String,
    onBack: () -> Unit,
    onSaved: (String) -> Unit = {},
    viewModel: EditFieldViewModel? = koinOrNull(),
) {
    val state =
        viewModel?.state?.collectAsStateWithLifecycle()?.value
            ?: EditFieldUiState(field = field, initial = initial, value = initial)

    LaunchedEffect(viewModel, field, initial) {
        viewModel?.init(field = field, initial = initial)
    }

    if (viewModel != null) {
        ObserveAsEvents(viewModel.effect) { effect ->
            when (effect) {
                is EditFieldEffect.Saved -> {
                    onSaved(effect.newValue)
                    onBack()
                }
                is EditFieldEffect.Error -> ToastCenter.error(effect.error.toSettingsToastMessage())
            }
        }
    }

    val fieldLabel =
        when (field) {
            AccountField.Username -> tr("settings.account.username")
            AccountField.Email -> tr("settings.account.email")
            AccountField.Phone -> tr("settings.account.phone")
        }
    val keyboardType =
        when (field) {
            AccountField.Email -> KeyboardType.Email
            AccountField.Phone -> KeyboardType.Phone
            AccountField.Username -> KeyboardType.Ascii
        }

    SettingsScaffold(
        title = tr("settings.account.editField", "field" to fieldLabel),
        onBack = onBack,
    ) { modifier ->
        Column(
            modifier =
                modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.md),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
        ) {
            SettingsGroupCard {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = OnvoSpacing.lg, vertical = 13.dp),
                ) {
                    if (state.value.isEmpty()) {
                        Text(
                            text = fieldLabel,
                            style = OnvoFont.body,
                            color = OnvoColor.placeholderText,
                        )
                    }
                    BasicTextField(
                        value = state.value,
                        onValueChange = { viewModel?.onValueChanged(it) },
                        singleLine = true,
                        keyboardOptions =
                            KeyboardOptions(
                                keyboardType = keyboardType,
                                autoCorrectEnabled = false,
                            ),
                        textStyle = OnvoFont.body.copy(color = OnvoColor.label),
                        cursorBrush = SolidColor(OnvoColor.brand),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (field == AccountField.Username && state.value.isNotEmpty() && state.value != state.initial) {
                    SettingsRowDivider()
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = OnvoSpacing.lg, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        when {
                            state.checking -> {
                                CupertinoIcon(
                                    iconCode = CupertinoIcons.ellipsis,
                                    size = 14.dp,
                                    tint = OnvoColor.secondaryLabel,
                                )
                                Text(
                                    text = "…",
                                    style = OnvoFont.caption1,
                                    color = OnvoColor.secondaryLabel,
                                )
                            }
                            state.available == true -> {
                                CupertinoIcon(
                                    iconCode = CupertinoIcons.checkmarkCircleFill,
                                    size = 14.dp,
                                    tint = OnvoColor.green,
                                )
                                Text(
                                    text = tr("settings.account.connectedYes"),
                                    style = OnvoFont.caption1,
                                    color = OnvoColor.green,
                                )
                            }
                            state.available == false -> {
                                CupertinoIcon(
                                    iconCode = CupertinoIcons.xmarkCircleFill,
                                    size = 14.dp,
                                    tint = OnvoColor.destructive,
                                )
                                Text(
                                    text = tr("settings.account.usernameTaken"),
                                    style = OnvoFont.caption1,
                                    color = OnvoColor.destructive,
                                )
                            }
                        }
                    }
                }
            }

            SettingsGroupCard {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .alpha(if (state.canSave) 1f else 0.45f)
                            .clickable(
                                enabled = state.canSave,
                                role = Role.Button,
                                onClick = { viewModel?.save() },
                            )
                            .padding(horizontal = OnvoSpacing.lg, vertical = 13.dp),
                ) {
                    Text(
                        text = if (state.saving) tr("settings.account.save") + "…" else tr("settings.account.save"),
                        style = OnvoFont.body,
                        color = OnvoColor.brand,
                    )
                }
            }
        }
    }
}

/** Backward-compatible entry point for legacy `OnvoNavHost` / desktop tests. */
@Composable
fun UsernameEditRoot(
    onBack: () -> Unit,
    initial: String = "",
    onSaved: (String) -> Unit = {},
) {
    EditFieldRoot(field = AccountField.Username, initial = initial, onBack = onBack, onSaved = onSaved)
}

/** Backward-compatible entry point for legacy `OnvoNavHost`. */
@Composable
fun EmailEditRoot(
    onBack: () -> Unit,
    initial: String = "",
    onSaved: (String) -> Unit = {},
) {
    EditFieldRoot(field = AccountField.Email, initial = initial, onBack = onBack, onSaved = onSaved)
}

/** Backward-compatible entry point for legacy `OnvoNavHost`. */
@Composable
fun PhoneEditRoot(
    onBack: () -> Unit,
    initial: String = "",
    onSaved: (String) -> Unit = {},
) {
    EditFieldRoot(field = AccountField.Phone, initial = initial, onBack = onBack, onSaved = onSaved)
}

/**
 * Change password screen (ports iOS `ChangePasswordView` in `SettingsDetailViews.swift`).
 */
@Composable
fun PasswordEditRoot(
    onBack: () -> Unit,
    viewModel: ChangePasswordViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    ObserveAsEvents(viewModel.effect) { effect ->
        when (effect) {
            ChangePasswordEffect.ValidationTooShort -> ToastCenter.error(trNow("settings.password.errorLength"))
            ChangePasswordEffect.ValidationMismatch -> ToastCenter.error(trNow("settings.password.errorMatch"))
            ChangePasswordEffect.Success -> ToastCenter.success(trNow("settings.password.success"))
            is ChangePasswordEffect.ApiError -> ToastCenter.error(effect.error.toSettingsToastMessage())
        }
    }

    SettingsScaffold(
        title = tr("settings.account.changePassword"),
        onBack = onBack,
    ) { modifier ->
        Column(
            modifier =
                modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.md),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
        ) {
            SettingsGroupCard {
                SecureSettingsField(
                    value = state.current,
                    placeholder = tr("settings.password.currentPlaceholder"),
                    onValueChange = viewModel::onCurrentChanged,
                )
                SettingsRowDivider()
                SecureSettingsField(
                    value = state.newPassword,
                    placeholder = tr("settings.password.newPlaceholder"),
                    onValueChange = viewModel::onNewPasswordChanged,
                )
                SettingsRowDivider()
                SecureSettingsField(
                    value = state.confirm,
                    placeholder = tr("settings.password.confirmPlaceholder"),
                    onValueChange = viewModel::onConfirmChanged,
                )
            }

            SettingsGroupCard {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .alpha(if (!state.working) 1f else 0.45f)
                            .clickable(
                                enabled = !state.working,
                                role = Role.Button,
                                onClick = { viewModel.submit() },
                            )
                            .padding(horizontal = OnvoSpacing.lg, vertical = 13.dp),
                ) {
                    Text(
                        text =
                            if (state.working) {
                                tr("settings.password.submitPending")
                            } else {
                                tr("settings.password.submit")
                            },
                        style = OnvoFont.body,
                        color = OnvoColor.brand,
                    )
                }
            }
        }
    }
}

@Composable
private fun SecureSettingsField(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
) {
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = OnvoSpacing.lg, vertical = 13.dp),
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                style = OnvoFont.body,
                color = OnvoColor.placeholderText,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions =
                KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    autoCorrectEnabled = false,
                ),
            textStyle = OnvoFont.body.copy(color = OnvoColor.label),
            cursorBrush = SolidColor(OnvoColor.brand),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * Appearance & language screen (ports iOS `AppearanceSettingsScreen` in `SettingsView.swift`),
 * using Nativra `AdaptiveTabRow` segmented pickers synced to the server.
 */
@OptIn(ExperimentalNativraUiApi::class)
@Composable
fun AppearanceSettingsRoot(
    onBack: () -> Unit,
    viewModel: AppearanceViewModel = koinViewModel(),
) {
    val theme by viewModel.theme.collectAsStateWithLifecycle()
    val language by viewModel.language.collectAsStateWithLifecycle()

    ObserveAsEvents(viewModel.effect) { effect ->
        when (effect) {
            is AppearanceEffect.Error -> ToastCenter.error(effect.error.toSettingsToastMessage())
        }
    }

    val themeChoices = listOf(ThemePreference.Light, ThemePreference.Dark, ThemePreference.System)
    val themeIndex = themeChoices.indexOf(theme).coerceAtLeast(0)
    val languageChoices = listOf(LanguagePreference.English, LanguagePreference.Arabic)
    val languageIndex = if (language == LanguagePreference.Arabic) 1 else 0

    SettingsScaffold(
        title = tr("settingsNav.appearance"),
        onBack = onBack,
    ) { modifier ->
        Column(
            modifier =
                modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.md),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
        ) {
            SettingsGroupCard(header = tr("appearance.theme")) {
                AdaptiveTabRow(
                    selectedTabIndex = themeIndex,
                    tabs =
                        listOf(
                            AdaptiveTabItem(label = tr("appearance.light")),
                            AdaptiveTabItem(label = tr("appearance.dark")),
                            AdaptiveTabItem(label = tr("appearance.system")),
                        ),
                    onTabSelected = { idx -> viewModel.setTheme(themeChoices[idx]) },
                    equalWidth = true,
                    modifier = Modifier.fillMaxWidth().padding(OnvoSpacing.md),
                )
            }

            SettingsGroupCard(header = tr("appearance.language")) {
                AdaptiveTabRow(
                    selectedTabIndex = languageIndex,
                    tabs =
                        listOf(
                            AdaptiveTabItem(label = tr("appearance.english")),
                            AdaptiveTabItem(label = tr("appearance.arabic")),
                        ),
                    onTabSelected = { idx -> viewModel.setLanguage(languageChoices[idx]) },
                    equalWidth = true,
                    modifier = Modifier.fillMaxWidth().padding(OnvoSpacing.md),
                )
            }

            Spacer(Modifier.height(OnvoSpacing.md))
        }
    }
}
