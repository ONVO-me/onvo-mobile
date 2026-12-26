package me.onvo.feature.notifications.list

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import me.onvo.design.components.ActionRow
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.ToggleRow
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr

/** The switches people change most, beside the list on a wide screen. */
@Composable
internal fun PreferencesCard(
    switches: NoticeSwitches,
    onIntent: (NotificationsIntent) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GroupedSection(modifier, title = tr("alerts.preferences")) {
        for (key in NoticeSwitches.offered) {
            ToggleRow(
                title = tr("settings.notif.${key.wire}"),
                isOn = switches.isOn(key),
                onChange = { onIntent(NotificationsIntent.Set(key, it)) },
                enabled = switches.isLoaded,
            )
        }
        ActionRow(tr("alerts.allSettings"), onOpenSettings, icon = OnvoIcon.Settings, accessory = RowAccessory.Chevron)
    }
}
