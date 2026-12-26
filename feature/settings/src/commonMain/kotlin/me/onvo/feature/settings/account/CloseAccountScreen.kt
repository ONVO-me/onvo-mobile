package me.onvo.feature.settings.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.OnvoRow
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.account.AccountClosing
import me.onvo.feature.settings.common.AccountExit
import me.onvo.feature.settings.common.SettingsPage
import me.onvo.feature.settings.common.rememberSay
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Slot
import me.onvo.navigation.SlotContent
import org.koin.compose.koinInject

@Composable
fun CloseAccountRoot(exit: AccountExit = koinInject()) {
    val running by exit.running.collectAsStateWithLifecycle()
    val say = rememberSay()
    CloseAccountScreen(running, { exit.close(it, say) }, LocalNavigator.current::back)
}

/** What happens, the softer way, and only then the button. Every sentence is something the server does. */
@Composable
fun CloseAccountScreen(
    running: AccountExit.Step?,
    onClose: (AccountClosing) -> Unit,
    onBack: () -> Unit,
) {
    var asked by rememberSaveable { mutableStateOf<AccountClosing?>(null) }
    SettingsPage(tr("settings.account.delete"), onBack) {
        SlotContent(Slot.ClosingPlanNote)
        GroupedSection {
            OnvoRow(tr("settings.close.effects.hidden"), icon = OnvoIcon.EyeOff)
            OnvoRow(tr("settings.close.effects.stories"), icon = OnvoIcon.Trash)
            OnvoRow(tr("settings.close.effects.name"), icon = OnvoIcon.Mention)
            OnvoRow(tr("settings.close.effects.back"), icon = OnvoIcon.Undo)
        }
        Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.lg)) {
            Text(
                text = tr("settings.close.softer"),
                modifier = Modifier.fillMaxWidth(),
                style = OnvoTheme.type.meta,
                color = OnvoTheme.colors.textSecondary,
                textAlign = TextAlign.Center,
            )
            OnvoButton(
                title = tr("settings.account.deactivate"),
                onClick = { asked = AccountClosing.Deactivate },
                icon = OnvoIcon.EyeOff,
                kind = ButtonKind.Secondary,
                size = ButtonSize.Large,
                fullWidth = true,
                isLoading = running == AccountExit.Step.Deactivating,
                enabled = running == null || running == AccountExit.Step.Deactivating,
            )
            OnvoButton(
                title = tr("settings.account.delete"),
                onClick = { asked = AccountClosing.Delete },
                kind = ButtonKind.Destructive,
                size = ButtonSize.Large,
                fullWidth = true,
                isLoading = running == AccountExit.Step.Deleting,
                enabled = running == null || running == AccountExit.Step.Deleting,
            )
        }
    }
    when (asked) {
        AccountClosing.Deactivate -> DeactivateDialog({ onClose(AccountClosing.Deactivate) }) { asked = null }
        AccountClosing.Delete ->
            ConfirmDialog(
                title = tr("settings.account.delete"),
                message = tr("settings.close.restorable.confirm"),
                confirmTitle = tr("settings.account.delete"),
                onConfirm = { onClose(AccountClosing.Delete) },
                onDismiss = { asked = null },
                isDestructive = true,
            )
        null -> Unit
    }
}
