package me.onvo.feature.settings.preferences

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.design.components.ActionRow
import me.onvo.design.components.Card
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.RowAccessory
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.account.DailySchedule
import me.onvo.domain.account.NotificationPreference
import me.onvo.feature.settings.common.SettingsEffects
import me.onvo.feature.settings.common.SettingsPage
import me.onvo.feature.settings.common.setting
import me.onvo.feature.settings.schedules.SchedulesRoot
import me.onvo.navigation.LocalNavigator
import me.onvo.platform.push.PushAccess
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun NotificationsRoot(
    model: PreferencesViewModel = koinViewModel(),
    access: NotificationAccessViewModel = koinViewModel(),
) {
    val state by model.state.collectAsStateWithLifecycle()
    val system by access.state.collectAsStateWithLifecycle()
    SettingsEffects(model.effects)
    // Also after a visit to the system settings.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { access.onIntent(NotificationAccessIntent.Look) }
    NotificationsScreen(state, model::onIntent, system, access::onIntent, LocalNavigator.current::back) {
        SchedulesRoot(DailySchedule.Kind.Quiet)
    }
}

/** What ONVO tells this person about, in the list and as a push. */
@Composable
fun NotificationsScreen(
    state: PreferencesPageState,
    onIntent: (PreferencesIntent) -> Unit,
    system: NotificationAccessState,
    onSystem: (NotificationAccessIntent) -> Unit,
    onBack: () -> Unit,
    schedules: @Composable () -> Unit,
) {
    SettingsPage(
        title = tr("settingsNav.notifications"),
        onBack = onBack,
        isRefreshing = state.isRefreshing,
        onRefresh = { onIntent(PreferencesIntent.Refresh) },
    ) {
        when (system.access) {
            PushAccess.Askable ->
                PermissionCard(OnvoIcon.Bell, "settings.alerts.askTitle", "alerts.push.text", "alerts.push.action") {
                    onSystem(NotificationAccessIntent.Ask)
                }
            PushAccess.Denied ->
                PermissionCard(OnvoIcon.BellOff, "settings.alerts.offTitle", "settings.alerts.offAndroid", "alerts.push.settings") {
                    onSystem(NotificationAccessIntent.OpenSettings())
                }
            PushAccess.Granted, PushAccess.Unknown, PushAccess.Unavailable -> Unit
        }
        LoadedPreferences(state.preferences, state.error, state.isRefreshing, {
            onIntent(PreferencesIntent.Refresh)
        }, 4, 2, 3) { Kinds(state, onIntent) }
        if (system.access == PushAccess.Granted) SystemSection(system, onSystem)
        schedules()
    }
}

@Composable
private fun Kinds(
    state: PreferencesPageState,
    onIntent: (PreferencesIntent) -> Unit,
) {
    @Composable
    fun toggle(
        key: NotificationPreference,
        icon: OnvoIcon,
        detail: String? = null,
    ) = PreferenceToggle(key, "settings.notif.${key.wire}", icon, state, onIntent, detail)
    GroupedSection(title = tr("alerts.settings.activity")) {
        toggle(NotificationPreference.Messages, OnvoIcon.Chat)
        toggle(NotificationPreference.Replies, OnvoIcon.Reply)
        toggle(NotificationPreference.Likes, OnvoIcon.Heart)
        toggle(NotificationPreference.Followers, OnvoIcon.PersonPlus)
    }
    GroupedSection(title = tr("alerts.settings.games")) {
        toggle(NotificationPreference.GameComments, OnvoIcon.Games)
        toggle(NotificationPreference.RoomReady, OnvoIcon.Door, tr("alerts.settings.roomReady"))
    }
    GroupedSection(title = tr("alerts.settings.stories")) {
        toggle(NotificationPreference.StoryLikes, OnvoIcon.Heart)
        toggle(NotificationPreference.StoryViews, OnvoIcon.Eye)
        toggle(NotificationPreference.StoryComments, OnvoIcon.Comment)
    }
    GroupedSection(title = tr("settings.alerts.more"), footer = tr("settings.alerts.footer")) {
        toggle(NotificationPreference.Recommendations, OnvoIcon.Sparkles)
    }
}

@Composable
private fun PermissionCard(
    icon: OnvoIcon,
    title: String,
    text: String,
    action: String,
    onAction: () -> Unit,
) = Card(Modifier.setting("settingsNav.notifications"), padding = 20.dp, spacing = OnvoSpacing.lg) {
    Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md)) {
        Icon(icon, null, size = 24.dp, tint = OnvoTheme.colors.accent)
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(tr(title), Modifier.semantics { heading() }, style = OnvoTheme.type.headline, color = OnvoTheme.colors.text)
            Text(tr(text), style = OnvoTheme.type.callout, color = OnvoTheme.colors.textSecondary)
        }
    }
    OnvoButton(tr(action), onAction, fullWidth = true)
}

/** Sound and look of every kind belong to Android, so the rows lead there. */
@Composable
private fun SystemSection(
    system: NotificationAccessState,
    onSystem: (NotificationAccessIntent) -> Unit,
) = GroupedSection(
    modifier = Modifier.setting("settingsNav.notifications"),
    title = tr("settings.alerts.system"),
    footer = tr("settings.alerts.allowedText"),
) {
    ActionRow(
        title = tr("settings.alerts.allowed"),
        onClick = { onSystem(NotificationAccessIntent.OpenSettings()) },
        icon = OnvoIcon.CheckCircle,
        accessory = RowAccessory.External,
    )
    for (channel in system.channels) {
        ActionRow(
            title = channel.name,
            onClick = { onSystem(NotificationAccessIntent.OpenSettings(channel.id)) },
            detail = if (channel.isOn) null else tr("settings.alerts.channelOff"),
            icon = if (channel.isOn) OnvoIcon.Bell else OnvoIcon.BellOff,
            accessory = RowAccessory.External,
        )
    }
}
