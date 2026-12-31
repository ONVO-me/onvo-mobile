package me.onvo.feature.settings.preferences

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.design.components.ActionRow
import me.onvo.design.components.GroupedSection
import me.onvo.design.components.RowAccessory
import me.onvo.design.components.ToggleRow
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.domain.account.AccountPreferences
import me.onvo.domain.account.CountryRule
import me.onvo.domain.account.SafetyPreference
import me.onvo.feature.settings.common.SettingsEffects
import me.onvo.feature.settings.common.SettingsPage
import me.onvo.feature.settings.common.setting
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.navigation.SettingsSubpage
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun SafetyRoot(model: PreferencesViewModel = koinViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    SettingsEffects(model.effects)
    SafetyScreen(state, model::onIntent, { navigator.open(Route.SettingsPage(it)) }, navigator::back)
}

/** Who sees what, and who gets through. */
@Composable
fun SafetyScreen(
    state: PreferencesPageState,
    onIntent: (PreferencesIntent) -> Unit,
    onOpen: (SettingsSubpage) -> Unit,
    onBack: () -> Unit,
) {
    var asksToGoPublic by rememberSaveable { mutableStateOf(false) }
    SettingsPage(
        title = tr("settings.home.safety"),
        onBack = onBack,
        isRefreshing = state.isRefreshing,
        onRefresh = { onIntent(PreferencesIntent.Refresh) },
    ) {
        LoadedPreferences(
            state.preferences,
            state.error,
            state.isRefreshing,
            { onIntent(PreferencesIntent.Refresh) },
            4,
            3,
            2,
            2,
        ) { preferences ->
            Profile(preferences, state, onIntent) { asksToGoPublic = true }
            GroupedSection(title = tr("settings.privacy.filters")) {
                PreferenceToggle(
                    SafetyPreference.RegisteredOnly,
                    "settings.safety.allow_only_registered",
                    OnvoIcon.PersonCheck,
                    state,
                    onIntent,
                    tr("settings.privacy.registeredText"),
                )
                PreferenceToggle(
                    SafetyPreference.VerifiedOnly,
                    "settings.safety.allow_only_verified",
                    OnvoIcon.Verified,
                    state,
                    onIntent,
                    tr("settings.privacy.verifiedText"),
                )
                PreferenceToggle(
                    SafetyPreference.ProfanityFilter,
                    "settings.safety.profanity_filter",
                    OnvoIcon.EyeOff,
                    state,
                    onIntent,
                    tr("settings.privacy.filterText"),
                )
            }
            GroupedSection(title = tr("settings.privacy.byCountry"), footer = tr("settings.privacy.byCountryText")) {
                CountryRow(
                    "settings.privacy.direct",
                    OnvoIcon.Chat,
                    preferences.directCountries,
                ) { onOpen(SettingsSubpage.DirectCountries) }
                CountryRow(
                    "settings.privacy.questions",
                    OnvoIcon.Question,
                    preferences.questionCountries,
                ) { onOpen(SettingsSubpage.QuestionCountries) }
            }
            GroupedSection {
                ActionRow(
                    title = tr("settings.safety.blockedWords"),
                    onClick = { onOpen(SettingsSubpage.BlockedWords) },
                    icon = OnvoIcon.Text,
                    value = state.blockedWords?.toString(),
                    accessory = RowAccessory.Chevron,
                )
                ActionRow(
                    title = tr("settings.safety.blocked"),
                    onClick = { onOpen(SettingsSubpage.BlockedAccounts) },
                    icon = OnvoIcon.Ban,
                    value = state.blockedAccounts?.toString(),
                    accessory = RowAccessory.Chevron,
                )
            }
        }
    }
    if (asksToGoPublic) {
        ConfirmDialog(
            title = tr("settings.privacy.publicTitle"),
            message = tr("settings.privacy.publicText"),
            confirmTitle = tr("settings.privacy.publicAction"),
            onConfirm = { onIntent(PreferencesIntent.SetPrivate(false)) },
            onDismiss = { asksToGoPublic = false },
        )
    }
}

@Composable
private fun Profile(
    preferences: AccountPreferences,
    state: PreferencesPageState,
    onIntent: (PreferencesIntent) -> Unit,
    onAskToGoPublic: () -> Unit,
) = GroupedSection(title = tr("settings.privacy.profile")) {
    ToggleRow(
        title = tr("privacy.account"),
        isOn = preferences.isPrivate,
        // Going public can not be taken back: the waiting requests are gone.
        onChange = { if (it) onIntent(PreferencesIntent.SetPrivate(true)) else onAskToGoPublic() },
        modifier = Modifier.setting("privacy.account"),
        detail = tr("privacy.hint"),
        icon = OnvoIcon.Lock,
        enabled = !state.isSavingPrivacy,
    )
    state.showGender?.let { showGender ->
        ToggleRow(
            title = tr("privacy.gender"),
            isOn = showGender,
            onChange = { onIntent(PreferencesIntent.SetShowGender(it)) },
            modifier = Modifier.setting("privacy.gender"),
            icon = OnvoIcon.Gender,
            enabled = !state.isSavingGender,
        )
    }
    PreferenceToggle(
        SafetyPreference.HideStoryViews,
        "settings.safety.hide_stories_view",
        OnvoIcon.Incognito,
        state,
        onIntent,
        tr("settings.privacy.storiesText"),
    )
    PreferenceToggle(
        SafetyPreference.HideLikes,
        "settings.safety.hide_likes",
        OnvoIcon.Heart,
        state,
        onIntent,
        tr("settings.privacy.likesText"),
    )
    PreferenceToggle(
        SafetyPreference.StoriesForGuests,
        "settings.safety.allow_anon_stories",
        OnvoIcon.Globe,
        state,
        onIntent,
        detail = tr(if (preferences.isPrivate) "settings.privacy.anonStoriesPrivate" else "settings.privacy.anonStoriesText"),
        enabled = !preferences.isPrivate,
    )
}

@Composable
private fun CountryRow(
    title: String,
    icon: OnvoIcon,
    rule: CountryRule,
    onOpen: () -> Unit,
) = ActionRow(
    title = tr(title),
    onClick = onOpen,
    detail =
        listOfNotNull(
            tr("settings.country.${rule.mode.wire}"),
            if (rule.mode.usesList) trPlural("settings.privacy.countries", rule.countries.size) else null,
        ).joinToString(" · "),
    icon = icon,
    accessory = RowAccessory.Chevron,
)
