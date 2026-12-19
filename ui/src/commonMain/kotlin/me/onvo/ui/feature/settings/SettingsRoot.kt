package me.onvo.ui.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nativra.cupertino.icons.CupertinoIcon
import io.github.nativra.cupertino.icons.CupertinoIcons
import me.onvo.presentation.feature.settings.SettingsContract
import me.onvo.presentation.feature.settings.SettingsPrefsEffect
import me.onvo.presentation.feature.settings.SettingsPrefsUiState
import me.onvo.presentation.feature.settings.SettingsPrefsViewModel
import me.onvo.presentation.feature.settings.SettingsViewModel
import me.onvo.ui.common.ObserveAsEvents
import me.onvo.ui.common.ToastCenter
import me.onvo.ui.common.tr
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing

/**
 * Settings root — exact 10 rows + Sign Out in the same 4+1 sections and order as iOS
 * `SettingsView.swift`:
 * 1. Profile, Account, Appearance & language
 * 2. Safety & privacy, Inbox, Notifications
 * 3. Quiet hours, Automatic archive
 * 4. Devices & sessions, onvo Plus
 * 5. Sign out (destructive bordered button)
 */
@Composable
fun SettingsRoot(
    onNavigateProfile: () -> Unit,
    onNavigateAccount: () -> Unit,
    onNavigateSafety: () -> Unit,
    onNavigateInbox: () -> Unit,
    onNavigateNotifications: () -> Unit,
    onBack: () -> Unit = {},
    onNavigateAppearance: () -> Unit = {},
    onNavigateQuietHours: () -> Unit = {},
    onNavigateAutoArchive: () -> Unit = {},
    onNavigateSessions: () -> Unit = {},
    onNavigatePremium: () -> Unit = {},
    onSignedOut: () -> Unit = {},
    @Suppress("unused") viewModel: SettingsViewModel? = koinOrNull(),
    prefsViewModel: SettingsPrefsViewModel? = koinOrNull(),
) {
    val state = prefsViewModel?.state?.collectAsStateWithLifecycle()?.value ?: SettingsPrefsUiState()

    LaunchedEffect(prefsViewModel) {
        prefsViewModel?.load()
    }

    if (viewModel != null) {
        ObserveAsEvents(viewModel.effect) { effect ->
            when (effect) {
                SettingsContract.Effect.NavigateToProfileEdit -> onNavigateProfile()
                SettingsContract.Effect.NavigateToAccount -> onNavigateAccount()
                SettingsContract.Effect.NavigateToSafety -> onNavigateSafety()
                SettingsContract.Effect.NavigateToInboxRules -> onNavigateInbox()
                SettingsContract.Effect.NavigateToNotificationPrefs -> onNavigateNotifications()
            }
        }
    }

    if (prefsViewModel != null) {
        ObserveAsEvents(prefsViewModel.effect) { effect ->
            when (effect) {
                is SettingsPrefsEffect.Error -> ToastCenter.error(effect.error.toSettingsToastMessage())
                SettingsPrefsEffect.SignedOut -> {
                    onSignedOut()
                    onBack()
                }
            }
        }
    }

    SettingsScaffold(
        title = tr("settings.title"),
        onBack = onBack,
        useDoneAction = true,
    ) { modifier ->
        Column(
            modifier =
                modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.md),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
        ) {
            // Section 1: Profile, Account, Appearance
            SettingsGroupCard {
                SettingsNavRow(
                    title = tr("settingsNav.profile"),
                    subtitle = tr("settingsNav.profileDesc"),
                    cupertinoIcon = CupertinoIcons.personCropCircle,
                    onClick = onNavigateProfile,
                )
                SettingsRowDivider(startInset = 50.dp)
                SettingsNavRow(
                    title = tr("settingsNav.account"),
                    subtitle = tr("settingsNav.accountDesc"),
                    vectorIcon = Icons.Outlined.Key,
                    onClick = onNavigateAccount,
                )
                SettingsRowDivider(startInset = 50.dp)
                SettingsNavRow(
                    title = tr("settingsNav.appearance"),
                    subtitle = tr("settingsNav.appearanceDesc"),
                    cupertinoIcon = CupertinoIcons.paintbrush,
                    onClick = onNavigateAppearance,
                )
            }

            // Section 2: Safety, Inbox, Notifications
            SettingsGroupCard {
                SettingsNavRow(
                    title = tr("settingsNav.safety"),
                    subtitle = tr("settingsNav.safetyDesc"),
                    cupertinoIcon = CupertinoIcons.lockShield,
                    onClick = onNavigateSafety,
                )
                SettingsRowDivider(startInset = 50.dp)
                SettingsNavRow(
                    title = tr("settingsNav.inbox"),
                    subtitle = tr("settingsNav.inboxDesc"),
                    cupertinoIcon = CupertinoIcons.tray,
                    onClick = onNavigateInbox,
                )
                SettingsRowDivider(startInset = 50.dp)
                SettingsNavRow(
                    title = tr("settingsNav.notifications"),
                    subtitle = tr("settingsNav.notificationsDesc"),
                    cupertinoIcon = CupertinoIcons.bell,
                    onClick = onNavigateNotifications,
                )
            }

            // Section 3: Quiet hours, Auto-archive
            SettingsGroupCard {
                SettingsNavRow(
                    title = tr("hours.title"),
                    subtitle = tr("hours.hint"),
                    cupertinoIcon = CupertinoIcons.moon,
                    onClick = onNavigateQuietHours,
                )
                SettingsRowDivider(startInset = 50.dp)
                SettingsNavRow(
                    title = tr("hours.archive"),
                    subtitle = tr("hours.archiveHint"),
                    cupertinoIcon = CupertinoIcons.archivebox,
                    onClick = onNavigateAutoArchive,
                )
            }

            // Section 4: Devices & sessions, onvo Plus
            SettingsGroupCard {
                SettingsNavRow(
                    title = tr("settingsNav.sessions"),
                    subtitle = tr("settingsNav.sessionsDesc"),
                    cupertinoIcon = CupertinoIcons.deviceLaptop,
                    onClick = onNavigateSessions,
                )
                SettingsRowDivider(startInset = 50.dp)
                SettingsNavRow(
                    title = tr("settingsNav.premium"),
                    subtitle = tr("settingsNav.premiumDesc"),
                    cupertinoIcon = CupertinoIcons.sparkles,
                    onClick = onNavigatePremium,
                )
            }

            // Section 5: Destructive Sign Out (matches iOS bordered red button)
            OutlinedButton(
                onClick = { prefsViewModel?.signOut() },
                enabled = !state.signingOut,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(OnvoRadius.lg),
                colors =
                    ButtonDefaults.outlinedButtonColors(
                        containerColor = OnvoColor.destructive.copy(alpha = 0.12f),
                        contentColor = OnvoColor.destructive,
                    ),
                border = BorderStroke(0.5.dp, OnvoColor.destructive.copy(alpha = 0.25f)),
                contentPadding = PaddingValues(horizontal = OnvoSpacing.lg, vertical = OnvoSpacing.md),
            ) {
                CupertinoIcon(
                    iconCode = CupertinoIcons.squareArrowRight,
                    size = 18.dp,
                    tint = OnvoColor.destructive,
                )
                Spacer(Modifier.width(OnvoSpacing.sm))
                Text(
                    text = tr("shell.signOut"),
                    style = OnvoFont.body.copy(fontWeight = FontWeight.SemiBold),
                    color = OnvoColor.destructive,
                )
            }

            Spacer(Modifier.height(OnvoSpacing.md))
        }
    }
}
