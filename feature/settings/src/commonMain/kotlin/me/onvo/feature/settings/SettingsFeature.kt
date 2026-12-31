package me.onvo.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.navigation3.runtime.EntryProviderScope
import kotlin.time.Clock
import me.onvo.core.dispatcher.AppCoroutineScope
import me.onvo.design.text.tr
import me.onvo.domain.account.CountryRule
import me.onvo.domain.account.DailySchedule
import me.onvo.feature.settings.account.AccountRoot
import me.onvo.feature.settings.account.AccountViewModel
import me.onvo.feature.settings.account.CloseAccountRoot
import me.onvo.feature.settings.account.ContactEditorViewModel
import me.onvo.feature.settings.account.PasswordViewModel
import me.onvo.feature.settings.appearance.AppearanceRoot
import me.onvo.feature.settings.appearance.AppearanceViewModel
import me.onvo.feature.settings.blocked.BlockedAccountsRoot
import me.onvo.feature.settings.blocked.BlockedAccountsViewModel
import me.onvo.feature.settings.blocked.BlockedWordsRoot
import me.onvo.feature.settings.blocked.BlockedWordsViewModel
import me.onvo.feature.settings.common.AccountExit
import me.onvo.feature.settings.common.DeviceOwnerCheck
import me.onvo.feature.settings.common.LocalFocusedSetting
import me.onvo.feature.settings.common.OwnerCheck
import me.onvo.feature.settings.common.SettingsPage
import me.onvo.feature.settings.common.SettingsSystem
import me.onvo.feature.settings.common.settingsSystemModule
import me.onvo.feature.settings.countries.CountryRuleRoot
import me.onvo.feature.settings.countries.CountryRuleViewModel
import me.onvo.feature.settings.crew.CrewRoot
import me.onvo.feature.settings.help.HelpRoot
import me.onvo.feature.settings.help.LicensesRoot
import me.onvo.feature.settings.home.SettingsHomeRoot
import me.onvo.feature.settings.home.SettingsHomeViewModel
import me.onvo.feature.settings.preferences.InboxRoot
import me.onvo.feature.settings.preferences.NotificationAccessViewModel
import me.onvo.feature.settings.preferences.NotificationsRoot
import me.onvo.feature.settings.preferences.PreferencesViewModel
import me.onvo.feature.settings.preferences.SafetyRoot
import me.onvo.feature.settings.schedules.SchedulesViewModel
import me.onvo.feature.settings.sessions.SessionsRoot
import me.onvo.feature.settings.sessions.SessionsViewModel
import me.onvo.navigation.AppLink.SettingsSection
import me.onvo.navigation.Feature
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import me.onvo.navigation.SettingsSubpage
import me.onvo.navigation.Slot
import me.onvo.navigation.SlotContent
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

object SettingsFeature : Feature {
    override val modules =
        listOf(
            settingsSystemModule,
            module {
                single<OwnerCheck> { DeviceOwnerCheck(get()) }
                single { AccountExit(get(), get(), get(), get(), get<AppCoroutineScope>().scope) }
                viewModel { SettingsHomeViewModel(get(), get(), get(), get(), get(), get(), get(), Clock.System) }
                viewModel { AccountViewModel(get(), get()) }
                viewModel { ContactEditorViewModel(get(), get(), get(), get()) }
                viewModel { PasswordViewModel(get(), get(), get(), get(), Clock.System) }
                viewModel { PreferencesViewModel(get(), get(), get()) }
                viewModel { NotificationAccessViewModel(get(), get()) }
                viewModel { (kind: DailySchedule.Kind) -> SchedulesViewModel(kind, get(), get<SettingsSystem>()::utcOffsetMinutes) }
                viewModel { (channel: CountryRule.Channel) -> CountryRuleViewModel(channel, get(), get(), get<AppCoroutineScope>().scope) }
                viewModel { BlockedAccountsViewModel(get()) }
                viewModel { BlockedWordsViewModel(get()) }
                viewModel { SessionsViewModel(get()) }
                viewModel { AppearanceViewModel(get(), get(), get(), get(), get()) }
            },
        )

    override fun EntryProviderScope<Route>.screens() {
        entry<Route.Settings> { route ->
            CompositionLocalProvider(LocalFocusedSetting provides route.focus) { Section(route.section) }
        }
        entry<Route.SettingsPage> { Subpage(it.page) }
    }
}

@Composable
private fun Section(section: SettingsSection?) = when (section) {
    null -> SettingsHomeRoot()
    SettingsSection.Profile -> SlotContent(Slot.SettingsProfile)
    SettingsSection.Account -> AccountRoot()
    SettingsSection.Sessions -> SessionsRoot()
    SettingsSection.Safety -> SafetyRoot()
    SettingsSection.Inbox -> InboxRoot()
    SettingsSection.Notifications -> NotificationsRoot()
    SettingsSection.Appearance -> AppearanceRoot()
    SettingsSection.Crew -> CrewRoot()
    SettingsSection.Agents -> SlotPage("settings.home.agents", Slot.SettingsAgents)
    SettingsSection.Membership -> SlotPage("membership.title", Slot.SettingsMembership)
}

/** A page whose content belongs to another feature. */
@Composable
private fun SlotPage(
    title: String,
    slot: Slot,
) = SettingsPage(tr(title), LocalNavigator.current::back) { SlotContent(slot) }

@Composable
private fun Subpage(page: SettingsSubpage) = when (page) {
    SettingsSubpage.CloseAccount -> CloseAccountRoot()
    SettingsSubpage.DirectCountries -> CountryRuleRoot(CountryRule.Channel.Direct)
    SettingsSubpage.QuestionCountries -> CountryRuleRoot(CountryRule.Channel.Questions)
    SettingsSubpage.BlockedAccounts -> BlockedAccountsRoot()
    SettingsSubpage.BlockedWords -> BlockedWordsRoot()
    SettingsSubpage.Help -> HelpRoot()
    SettingsSubpage.Licenses -> LicensesRoot()
}
