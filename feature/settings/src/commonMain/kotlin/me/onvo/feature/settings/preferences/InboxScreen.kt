package me.onvo.feature.settings.preferences

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.design.components.GroupedSection
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.domain.account.DailySchedule
import me.onvo.domain.account.InboxPreference
import me.onvo.feature.settings.common.SettingsEffects
import me.onvo.feature.settings.common.SettingsPage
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
                    InboxPreference.FollowersOnly,
                    "settings.inboxPrefs.dm_followers_only",
                    OnvoIcon.People,
                    state,
                    onIntent,
                    detail = tr("settings.inboxPrefs.followersHint"),
                    enabled = isOpen,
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
            GroupedSection(title = tr("settings.inbox.content"), footer = tr("settings.inbox.contentText")) {
                PreferenceToggle(
                    InboxPreference.NoDrawings,
                    "settings.inboxPrefs.stop_drawing",
                    OnvoIcon.Pencil,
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
