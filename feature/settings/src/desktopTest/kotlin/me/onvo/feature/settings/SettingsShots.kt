package me.onvo.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import kotlin.test.Test
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.error.AppError
import me.onvo.design.components.LocalIsOnline
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.ToastCenter
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.account.AccountDetails
import me.onvo.domain.account.AccountPreferences
import me.onvo.domain.account.BlockedAccount
import me.onvo.domain.account.ClockHours
import me.onvo.domain.account.ClockTime
import me.onvo.domain.account.CountryRule
import me.onvo.domain.account.DailySchedule
import me.onvo.domain.account.Device
import me.onvo.domain.account.InboxPreference
import me.onvo.domain.account.NotificationPreference
import me.onvo.domain.account.SignInProvider
import me.onvo.domain.membership.Membership
import me.onvo.domain.settings.LanguagePreference
import me.onvo.domain.settings.ThemePreference
import me.onvo.feature.settings.account.AccountScreen
import me.onvo.feature.settings.account.AccountState
import me.onvo.feature.settings.account.CloseAccountScreen
import me.onvo.feature.settings.account.Contact
import me.onvo.feature.settings.account.ContactEditor
import me.onvo.feature.settings.account.ContactState
import me.onvo.feature.settings.account.PasswordEditor
import me.onvo.feature.settings.account.PasswordState
import me.onvo.feature.settings.appearance.AppearanceScreen
import me.onvo.feature.settings.appearance.AppearanceState
import me.onvo.feature.settings.blocked.BlockedAccountsScreen
import me.onvo.feature.settings.blocked.BlockedAccountsState
import me.onvo.feature.settings.blocked.BlockedWordsScreen
import me.onvo.feature.settings.blocked.BlockedWordsState
import me.onvo.feature.settings.common.AppVersion
import me.onvo.feature.settings.common.Words
import me.onvo.feature.settings.countries.CountryRuleScreen
import me.onvo.feature.settings.countries.CountryRuleState
import me.onvo.feature.settings.help.HelpScreen
import me.onvo.feature.settings.help.LicensesScreen
import me.onvo.feature.settings.home.SettingsHomeActions
import me.onvo.feature.settings.home.SettingsHomeScreen
import me.onvo.feature.settings.home.SettingsHomeState
import me.onvo.feature.settings.home.SettingsSearch
import me.onvo.feature.settings.preferences.InboxScreen
import me.onvo.feature.settings.preferences.NotificationAccessState
import me.onvo.feature.settings.preferences.NotificationsScreen
import me.onvo.feature.settings.preferences.PreferencesPageState
import me.onvo.feature.settings.preferences.SafetyScreen
import me.onvo.feature.settings.schedules.ScheduleSection
import me.onvo.feature.settings.schedules.SchedulesState
import me.onvo.feature.settings.sessions.SessionsScreen
import me.onvo.feature.settings.sessions.SessionsState
import me.onvo.navigation.PublicAddress
import me.onvo.platform.push.NotificationChannels
import me.onvo.platform.push.PushAccess
import me.onvo.testkit.ShotSpec
import me.onvo.testkit.samples.Samples
import me.onvo.testkit.shoot

/** A picture of every page of the settings, in the states people see. */
class SettingsShots {
    private val now = Instant.parse("2026-12-24T12:00:00Z")
    private val app = AppVersion("2.0.0", "214", "Android 16")

    private fun page(
        name: String,
        height: Int = 915,
        more: List<ShotSpec> = emptyList(),
        isOnline: Boolean = true,
        content: @Composable () -> Unit,
    ) {
        val specs = listOf(ShotSpec(height = height), ShotSpec(height = height, isDark = false), ShotSpec(height = height, language = "ar"))
        shoot(name, specs + more, theme = { spec, page -> OnvoTheme(spec.isDark, spec.language) { page() } }) {
            CompositionLocalProvider(LocalToasts provides ToastCenter(), LocalIsOnline provides isOnline) { content() }
        }
    }

    private val large =
        listOf(
            ShotSpec(width = 320, height = 1400, fontScale = 2f),
            ShotSpec(width = 360, height = 1400, fontScale = 1.5f, language = "ar"),
        )
    private val tablet = listOf(ShotSpec(width = 1280, height = 800, density = 1.5f, isDark = false))

    @Composable
    private fun account() = Samples.me.let { me ->
        AccountDetails(
            id = me.id,
            username = me.username,
            email = "nora@example.com",
            emailVerified = false,
            providers = setOf(SignInProvider.Google),
            phone = "+966501234567",
            displayName = me.name(LocalLanguage.current),
            gender = "female",
            avatarUrl = me.avatarUrl,
            country = "SA",
        )
    }

    @Composable
    private fun mine() = SettingsHomeState(
        account = account(),
        preferences = AccountPreferences(isPrivate = true),
        plan = Membership.Plus,
        isPlanKnown = true,
        connectedAgents = 2,
        areNotificationsOff = true,
        theme = ThemePreference.Dark,
    )

    @Composable
    private fun Home(state: SettingsHomeState) = SettingsHomeScreen(state, {}, "https://onvo.me/nora", app, SettingsHomeActions())

    @Test
    fun home() = page("home", 1560, large + tablet) { Home(mine()) }

    @Test
    fun homeTop() = page("home-phone") { Home(mine()) }

    @Test
    fun homeSearch() = page("home-search") {
        val query = if (LocalLanguage.current == "ar") "رسائل" else "messages"
        Home(mine().copy(query = query, results = SettingsSearch.find(query, LocalLanguage.current).toImmutableList()))
    }

    @Test
    fun homeNothingFound() = page("home-nothing") { Home(mine().copy(query = "zebra")) }

    @Test
    fun homeLoading() = page("home-loading") { Home(SettingsHomeState()) }

    @Test
    fun homeOffline() = page("home-offline", isOnline = false) {
        Home(mine().copy(account = account().copy(username = null, displayName = "Maximiliana von Hohenstaufen-Oettingen the Second")))
    }

    @Test
    fun accountPage() = page("account", 1420, large) {
        AccountScreen(AccountState(account()), {}, {}, {}, {}, {}, {})
    }

    @Test
    fun accountError() = page("account-error") {
        AccountScreen(AccountState(error = AppError.Network.NoConnection()), {}, {}, {}, {}, {}, {})
    }

    @Composable
    private fun BehindSheet(sheet: @Composable () -> Unit) {
        AccountScreen(AccountState(account()), {}, {}, {}, {}, {}, {})
        sheet()
    }

    @Test
    fun username() = page("edit-username", more = large.take(1)) {
        BehindSheet {
            val state = ContactState(Contact.Username, current = "nora", text = "nora_plays", check = ContactState.Check.Free)
            ContactEditor(state, {}, PublicAddress("https://onvo.me"))
        }
    }

    @Test
    fun emailProblem() = page("edit-email") {
        BehindSheet {
            val state = ContactState(Contact.Email, current = "", text = "nora@example", refusal = Words("settings.account.emailInvalid"))
            ContactEditor(state, {}, PublicAddress("https://onvo.me"))
        }
    }

    @Test
    fun password() =
        page("password") { BehindSheet { PasswordEditor(PasswordState(isOpen = true, email = "nora@example.com"), {}, {}, {}) } }

    @Test
    fun passwordDone() = page("password-done") {
        BehindSheet { PasswordEditor(PasswordState(isOpen = true, isDone = true, hasAgents = true), {}, {}, {}) }
    }

    @Test
    fun closeAccount() = page("close-account") { CloseAccountScreen(null, {}, {}) }

    @Test
    fun appearance() = page("appearance", 1240, large) {
        AppearanceScreen(AppearanceState(theme = ThemePreference.Dark, language = LanguagePreference.System), {}, {}, {})
    }

    private val hours =
        SchedulesState(
            persistentListOf(
                SchedulesState.Row("1", ClockHours.Suggested),
                SchedulesState.Row("2", ClockHours(ClockTime.of(13 * 60), ClockTime.of(14 * 60 + 30))),
            ),
        )

    private val preferences =
        AccountPreferences(
            directCountries = CountryRule(CountryRule.Mode.Allow, listOf("SA", "JO", "EG")),
        ).with(NotificationPreference.Likes, false)

    @Test
    fun inbox() = page("inbox", 1180, large) {
        val state =
            PreferencesPageState(
                preferences.with(InboxPreference.NoMusic, true),
                failures = persistentMapOf(InboxPreference.NoMovies to Words("settings.save.offline")),
            )
        InboxScreen(state, {}, {}) { ScheduleSection(DailySchedule.Kind.Archive, SchedulesState(persistentListOf()), {}, false) }
    }

    @Test
    fun inboxPaused() = page("inbox-paused") {
        InboxScreen(PreferencesPageState(preferences.with(InboxPreference.Paused, true)), {}, {}) {
            ScheduleSection(DailySchedule.Kind.Archive, SchedulesState(hasFailed = true), {}, false)
        }
    }

    private val channels =
        persistentListOf(
            NotificationChannels.Channel("1", "Messages", true),
            NotificationChannels.Channel("2", "Rooms and invitations", false),
        )

    @Test
    fun notifications() = page("notifications", 1900, large) {
        NotificationsScreen(PreferencesPageState(preferences), {}, NotificationAccessState(PushAccess.Granted, channels), {}, {}) {
            ScheduleSection(DailySchedule.Kind.Quiet, hours, {}, false)
        }
    }

    @Test
    fun notificationsAsk() = page("notifications-ask") {
        NotificationsScreen(PreferencesPageState(preferences), {}, NotificationAccessState(PushAccess.Askable), {}, {}) {}
    }

    @Test
    fun notificationsOff() = page("notifications-off") {
        NotificationsScreen(PreferencesPageState(), {}, NotificationAccessState(PushAccess.Denied), {}, {}) {}
    }

    @Test
    fun addHours() = page("hours-add", 1500) {
        val editor = SchedulesState.Editor(ClockHours.Suggested, Words("settings.hours.duplicate"))
        InboxScreen(
            PreferencesPageState(preferences),
            {},
            {},
        ) { ScheduleSection(DailySchedule.Kind.Quiet, hours.copy(editor = editor), {}, false) }
    }

    @Test
    fun safety() = page("safety", 1520, large) {
        SafetyScreen(PreferencesPageState(preferences.copy(isPrivate = true), blockedWords = 12, blockedAccounts = 3), {}, {}, {})
    }

    @Test
    fun countries() = page("countries") {
        CountryRuleScreen(CountryRuleState(CountryRule.Channel.Direct, preferences.directCountries), {}, {}, {})
    }

    @Test
    fun ownCountryMissing() = page("countries-own") {
        CountryRuleScreen(
            CountryRuleState(CountryRule.Channel.Questions, CountryRule(CountryRule.Mode.Same), hasCountry = false),
            {},
            {},
            {},
        )
    }

    @Test
    fun addCountries() = page("countries-add") {
        CountryRuleScreen(CountryRuleState(CountryRule.Channel.Direct, preferences.directCountries, isAdding = true), {}, {}, {})
    }

    @Test
    fun blockedAccounts() = page("blocked-accounts", more = large) {
        val people =
            Samples.people.drop(4).take(3).map {
                BlockedAccount(it.id, it.id, false, it.name(LocalLanguage.current), "@${it.username}", it.avatarUrl)
            }
        val guest = BlockedAccount("g", null, true, "Guest", "#a1b2c3", null)
        BlockedAccountsScreen(BlockedAccountsState((people + guest).toImmutableList()), {}, {}, {})
    }

    @Test
    fun nobodyBlocked() = page("blocked-nobody") { BlockedAccountsScreen(BlockedAccountsState(persistentListOf()), {}, {}, {}) }

    @Test
    fun blockedWords() = page("blocked-words", more = large.take(1)) {
        val words = persistentListOf("spoiler", "free coins", "حرق", "click here now", "scam", "giveaway", "رابط")
        BlockedWordsScreen(BlockedWordsState(words, text = "x", problem = Words("settings.words.short")), {}, {})
    }

    @Test
    fun noBlockedWords() = page("blocked-words-none") { BlockedWordsScreen(BlockedWordsState(persistentListOf()), {}, {}) }

    @Test
    fun sessions() = page("sessions", 1080, large) {
        val here = Device("1", true, "android", "16", "Pixel 9 Pro", "Google", "2.0.0", "203.0.113.7", now, now - 40.days)
        val others =
            persistentListOf(
                Device("2", false, "ios", "18.2", "iPhone17,1", "Apple", "2.0.0", "203.0.113.7", now - 12.minutes, now - 90.days),
                Device(
                    "3",
                    false,
                    "web",
                    null,
                    "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 Chrome/131.0",
                    null,
                    null,
                    "198.51.100.24",
                    now - 5.hours,
                    now - 9.days,
                ),
                Device("4", false, null, null, null, null, null, null, now - 30.days, now - 60.days),
            )
        SessionsScreen(SessionsState(isKnown = true, current = here, others = others), {}, {}, {}, {}, now = now)
    }

    @Test
    fun help() = page("help", more = large.take(1)) { HelpScreen({}, {}, {}, {}) }

    @Test
    fun licenses() = page("licenses") { LicensesScreen({}, {}) }
}
