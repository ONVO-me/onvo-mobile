package me.onvo.feature.settings.preferences

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.design.components.ActionRow
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.RowAccessory
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.domain.account.DailySchedule
import me.onvo.domain.account.DirectAudience
import me.onvo.domain.account.InboxPreference
import me.onvo.domain.account.PreferenceField
import me.onvo.feature.settings.common.SettingsEffects
import me.onvo.feature.settings.common.SettingsPage
import me.onvo.feature.settings.common.setting
import me.onvo.feature.settings.schedules.SchedulesRoot
import me.onvo.navigation.LocalNavigator
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun InboxRoot(model: PreferencesViewModel = koinViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    SettingsEffects(model.effects)
    InboxScreen(state, model::onIntent, LocalNavigator.current::back) { SchedulesRoot(DailySchedule.Kind.Archive) }
}

/** Who may write, and what. */
@Composable
fun InboxScreen(
    state: PreferencesPageState,
    onIntent: (PreferencesIntent) -> Unit,
    onBack: () -> Unit,
    schedules: @Composable () -> Unit,
) {
    SettingsPage(
        title = tr("settingsNav.inbox"),
        onBack = onBack,
        isRefreshing = state.isRefreshing,
        onRefresh = { onIntent(PreferencesIntent.Refresh) },
    ) {
        LoadedPreferences(
            state.preferences,
            state.error,
            state.isRefreshing,
            { onIntent(PreferencesIntent.Refresh) },
            3,
            3,
        ) { preferences ->
            // The choices below keep their values and count again after the pause.
            val isOpen = !preferences[InboxPreference.Paused]
            GroupedSection(title = tr("settings.inbox.who")) {
                PreferenceToggle(
                    InboxPreference.Paused,
                    "settings.inboxPrefs.stop_all",
                    OnvoIcon.Pause,
                    state,
                    onIntent,
                    detail = tr("settings.inbox.pausedText"),
                )
                PreferenceToggle(
                    InboxPreference.FollowingOnly,
                    "settings.inboxPrefs.allow_only_following",
                    OnvoIcon.PersonCheck,
                    state,
                    onIntent,
                    detail = tr("settings.inbox.followingText"),
                    enabled = isOpen,
                )
            }
            GroupedSection(title = tr("settings.inbox.dm.title"), footer = tr("settings.inbox.dm.hint")) {
                Column {
                    var choosing by remember(isOpen) { mutableStateOf(false) }
                    Box {
                        ActionRow(
                            title = tr("settings.inbox.dm.from"),
                            onClick = { choosing = true },
                            modifier = Modifier.setting("settings.inbox.dm.from"),
                            icon = OnvoIcon.People,
                            detail = tr(preferences.directAudience.titleKey),
                            accessory = RowAccessory.Chevron,
                            enabled = isOpen,
                        )
                        OnvoMenu(
                            isOpen = choosing,
                            onDismiss = { choosing = false },
                            items = DirectAudience.entries.map { audience ->
                                MenuEntry(tr(audience.titleKey), isChecked = audience == preferences.directAudience) {
                                    onIntent(PreferencesIntent.SetDirectAudience(audience))
                                }
                            },
                        )
                    }
                    Failure(state.failures[PreferenceField.DirectMessages])
                }
                PreferenceToggle(
                    InboxPreference.FilterRequests,
                    "settings.inbox.filterRequests",
                    OnvoIcon.Filter,
                    state,
                    onIntent,
                    detail = tr("settings.inbox.filterRequestsText"),
                    enabled = isOpen,
                )
            }
            GroupedSection(title = tr("settings.inbox.questions")) {
                PreferenceToggle(
                    InboxPreference.StopAnonymous,
                    "settings.inbox.stopAnonymous",
                    OnvoIcon.EyeOff,
                    state,
                    onIntent,
                    enabled = isOpen,
                )
                PreferenceToggle(
                    InboxPreference.PlusOnly,
                    "settings.inbox.plusOnly",
                    OnvoIcon.Crown,
                    state,
                    onIntent,
                    enabled = isOpen,
                )
            }
            GroupedSection(title = tr("settings.inbox.content"), footer = tr("settings.inbox.contentText")) {
                PreferenceToggle(
                    InboxPreference.NoImages,
                    "settings.inboxPrefs.stop_images",
                    OnvoIcon.Image,
                    state,
                    onIntent,
                    enabled = isOpen,
                )
                PreferenceToggle(
                    InboxPreference.NoMusic,
                    "settings.inboxPrefs.stop_music",
                    OnvoIcon.Music,
                    state,
                    onIntent,
                    enabled = isOpen,
                )
                PreferenceToggle(
                    InboxPreference.NoMovies,
                    "settings.inboxPrefs.stop_movie",
                    OnvoIcon.Film,
                    state,
                    onIntent,
                    enabled = isOpen,
                )
            }
        }
        schedules()
    }
}
