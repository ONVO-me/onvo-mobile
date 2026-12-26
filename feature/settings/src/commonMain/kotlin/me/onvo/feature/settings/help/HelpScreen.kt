package me.onvo.feature.settings.help

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.onvo.design.components.ActionRow
import me.onvo.design.components.Card
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.pressableRow
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.settings.common.SettingsPage
import me.onvo.feature.settings.common.rememberProductMail
import me.onvo.navigation.AppLink.SettingsSection
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.PublicAddress
import me.onvo.navigation.Route
import me.onvo.navigation.SettingsSubpage
import me.onvo.navigation.Sheet
import org.koin.compose.koinInject

@Composable
fun HelpRoot(public: PublicAddress = koinInject()) {
    val navigator = LocalNavigator.current
    val mail = rememberProductMail()
    HelpScreen(
        onWrite = mail::askForHelp,
        onOpen = navigator::open,
        onOpenPage = { navigator.present(Sheet.Page(public.page(it))) },
        onBack = navigator::back,
    )
}

/** What people ask most, each with the way to the place that solves it, and somebody to write to. */
@Composable
fun HelpScreen(
    onWrite: () -> Unit,
    onOpen: (Route) -> Unit,
    onOpenPage: (name: String) -> Unit,
    onBack: () -> Unit,
) {
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    SettingsPage(tr("settings.about.help"), onBack) {
        Card(padding = 20.dp, spacing = OnvoSpacing.lg) {
            Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xs)) {
                Text(tr("settings.help.title"), style = OnvoTheme.type.title2, color = OnvoTheme.colors.text)
                Text(tr("settings.help.contactText"), style = OnvoTheme.type.callout, color = OnvoTheme.colors.textSecondary)
            }
            OnvoButton(tr("settings.help.contact"), onWrite, icon = OnvoIcon.Mail, fullWidth = true)
        }
        GroupedSection(title = tr("settings.help.answers")) {
            for ((name, icon, route) in answers) {
                Answer(name, icon, name == opened, { opened = if (opened == name) null else name }) { onOpen(route) }
            }
        }
        GroupedSection(title = tr("settings.help.legal")) {
            ActionRow(tr("settings.about.terms"), { onOpenPage("terms") }, icon = OnvoIcon.Document, accessory = RowAccessory.Chevron)
            ActionRow(tr("settings.about.privacy"), { onOpenPage("privacy") }, icon = OnvoIcon.Lock, accessory = RowAccessory.Chevron)
        }
    }
}

@Composable
private fun Answer(
    name: String,
    icon: OnvoIcon,
    isOpen: Boolean,
    onToggle: () -> Unit,
    onGo: () -> Unit,
) {
    val turn by animateFloatAsState(if (isOpen) 180f else 0f)
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .pressableRow(onClick = onToggle)
                .semantics {
                    if (isOpen) {
                        collapse {
                            onToggle()
                            true
                        }
                    } else {
                        expand {
                            onToggle()
                            true
                        }
                    }
                }.heightIn(min = 54.dp)
                .padding(horizontal = OnvoSpacing.lg, vertical = 10.dp),
            Arrangement.spacedBy(OnvoSpacing.md),
            Alignment.CenterVertically,
        ) {
            Icon(icon, null, size = 22.dp, tint = OnvoTheme.colors.text)
            Text(tr("settings.help.$name.q"), Modifier.weight(1f), style = OnvoTheme.type.callout, color = OnvoTheme.colors.text)
            Icon(OnvoIcon.ChevronDown, null, Modifier.rotate(turn), size = 18.dp, tint = OnvoTheme.colors.textTertiary)
        }
        AnimatedVisibility(isOpen) {
            Column(
                // In line with the question.
                Modifier.padding(start = 50.dp, end = OnvoSpacing.lg, bottom = OnvoSpacing.lg),
                Arrangement.spacedBy(OnvoSpacing.md),
            ) {
                Text(tr("settings.help.$name.a"), style = OnvoTheme.type.callout, color = OnvoTheme.colors.textSecondary)
                OnvoButton(tr("settings.help.open"), onGo, kind = ButtonKind.Secondary, size = ButtonSize.Small)
            }
        }
    }
}

private val answers =
    listOf(
        Triple("password", OnvoIcon.Lock, Route.Settings(SettingsSection.Account, "settings.account.changePassword")),
        Triple("device", OnvoIcon.Shield, Route.Settings(SettingsSection.Sessions)),
        Triple("bother", OnvoIcon.Ban, Route.Settings(SettingsSection.Safety)),
        Triple("alerts", OnvoIcon.BellOff, Route.Settings(SettingsSection.Notifications)),
        Triple("name", OnvoIcon.Mention, Route.Settings(SettingsSection.Account, "settings.account.username")),
        Triple("leave", OnvoIcon.SignOut, Route.SettingsPage(SettingsSubpage.CloseAccount)),
    )
