package me.onvo.feature.settings

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.onvo.core.error.AppError
import me.onvo.core.state.LoadState
import me.onvo.domain.account.AccountDetails
import me.onvo.domain.account.AccountPreferences
import me.onvo.domain.account.BlockedAccount
import me.onvo.domain.account.ClockHours
import me.onvo.domain.account.ClockTime
import me.onvo.domain.account.CountryRule
import me.onvo.domain.account.CountryRule.Channel
import me.onvo.domain.account.CountryRule.Mode
import me.onvo.domain.account.DailySchedule
import me.onvo.domain.account.Device
import me.onvo.domain.account.InboxPreference
import me.onvo.feature.settings.blocked.BlockedAccountsIntent
import me.onvo.feature.settings.blocked.BlockedAccountsViewModel
import me.onvo.feature.settings.blocked.BlockedWordsIntent
import me.onvo.feature.settings.blocked.BlockedWordsViewModel
import me.onvo.feature.settings.blocked.words
import me.onvo.feature.settings.common.SettingsEffect
import me.onvo.feature.settings.common.Words
import me.onvo.feature.settings.common.words
import me.onvo.feature.settings.countries.CountryRuleIntent
import me.onvo.feature.settings.countries.CountryRuleViewModel
import me.onvo.feature.settings.home.SettingsSearch
import me.onvo.feature.settings.preferences.PreferencesIntent
import me.onvo.feature.settings.preferences.PreferencesViewModel
import me.onvo.feature.settings.schedules.SchedulesIntent
import me.onvo.feature.settings.schedules.SchedulesViewModel
import me.onvo.feature.settings.sessions.SessionsIntent
import me.onvo.feature.settings.sessions.SessionsViewModel

@OptIn(ExperimentalCoroutinesApi::class)
class PreferencesTest {
    private val dispatcher = StandardTestDispatcher()
    private val preferences = FakePreferences()
    private val accounts = FakeAccount()

    @BeforeTest fun start() = Dispatchers.setMain(dispatcher)

    @AfterTest fun stop() = Dispatchers.resetMain()

    // Switches

    @Test
    fun aRefusedSwitchSaysWhyAtItsRow() = runTest(dispatcher) {
        preferences.answer = offline
        val model = PreferencesViewModel(preferences, FakeSession())
        model.onIntent(PreferencesIntent.Set(InboxPreference.Paused, true))
        runCurrent()
        assertEquals(
            "settings.save.offline",
            model.state.value.failures[InboxPreference.Paused]
                ?.key,
        )
        assertEquals(
            false,
            model.state.value.preferences
                ?.get(InboxPreference.Paused),
        )
    }

    @Test
    fun goingPublicWaitsForTheServerAndIsAskedOnce() = runTest(dispatcher) {
        preferences.preferences.value = preferences.preferences.value.copy(shown = AccountPreferences(isPrivate = true))
        preferences.gate = CompletableDeferred()
        val session = FakeSession()
        val model = PreferencesViewModel(preferences, session)
        runCurrent()
        repeat(2) { model.onIntent(PreferencesIntent.SetPrivate(false)) }
        runCurrent()
        repeat(2) { model.onIntent(PreferencesIntent.SetPrivate(false)) }
        runCurrent()
        assertTrue(model.state.value.isSavingPrivacy)
        assertEquals(
            true,
            model.state.value.preferences
                ?.isPrivate,
        )
        preferences.gate?.complete(Unit)
        runCurrent()
        assertEquals(
            false,
            model.state.value.preferences
                ?.isPrivate,
        )
        assertFalse(model.state.value.isSavingPrivacy)
        assertEquals(listOf("private false"), preferences.calls)
        assertEquals(1, session.refreshes)
    }

    // Countries

    private fun TestScope.countries(rule: CountryRule = CountryRule.Everyone): CountryRuleViewModel {
        preferences.preferences.value = preferences.preferences.value.copy(shown = AccountPreferences(directCountries = rule))
        return CountryRuleViewModel(Channel.Direct, preferences, accounts, this).also { runCurrent() }
    }

    @Test
    fun severalCountriesAreOneRequest() = runTest(dispatcher) {
        val model = countries()
        model.onIntent(CountryRuleIntent.Choose(Mode.Allow))
        assertTrue(model.state.value.isAdding)
        advanceTimeBy(2_000)
        assertEquals(emptyList(), preferences.calls, "An empty list is not a rule yet")
        for (code in listOf("SA", "JO", "EG", "JO")) {
            model.onIntent(CountryRuleIntent.Toggle(code))
            advanceTimeBy(300)
        }
        assertEquals(
            listOf("EG", "SA"),
            model.state.value.rule
                ?.countries,
        )
        advanceTimeBy(801)
        runCurrent()
        assertEquals(listOf("countries allow EG+SA"), preferences.calls)
    }

    @Test
    fun theListSurvivesTheOtherList() = runTest(dispatcher) {
        val model = countries(CountryRule(Mode.Allow, listOf("SA")))
        model.onIntent(CountryRuleIntent.Choose(Mode.Block))
        assertFalse(model.state.value.isAdding)
        assertEquals(CountryRule(Mode.Block, listOf("SA")), model.state.value.rule)
        model.onIntent(CountryRuleIntent.Leave)
        runCurrent()
        advanceTimeBy(2_000)
        assertEquals(listOf("countries block SA"), preferences.calls)
    }

    @Test
    fun aRefusedRuleGoesBackUnlessSomethingNewerWasChosen() = runTest(dispatcher) {
        val model = countries()
        preferences.answer = refused(500)
        model.onIntent(CountryRuleIntent.Choose(Mode.None))
        runCurrent()
        assertEquals(
            Mode.All,
            model.state.value.rule
                ?.mode,
        )
        assertIs<SettingsEffect.Say>(model.effects.first())

        preferences.gate = CompletableDeferred()
        model.onIntent(CountryRuleIntent.Choose(Mode.None))
        runCurrent()
        model.onIntent(CountryRuleIntent.Choose(Mode.Allow))
        preferences.gate?.complete(Unit)
        runCurrent()
        assertEquals(
            Mode.Allow,
            model.state.value.rule
                ?.mode,
        )
    }

    @Test
    fun ownCountryOnlyNeedsACountry() = runTest(dispatcher) {
        accounts.account.value = LoadState.Loaded(AccountDetails("u1"))
        assertFalse(countries(CountryRule(Mode.Same)).state.value.hasCountry)
    }

    // Hours

    private fun hours(
        start: Int,
        end: Int,
    ) = ClockHours(ClockTime.of(start * 60), ClockTime.of(end * 60))

    @Test
    fun hoursAreShownOnTheClockOfTheDevice() = runTest(dispatcher) {
        val (late, early) = hours(19, 4) to hours(2, 3)
        preferences.schedules.value =
            LoadState.Loaded(
                listOf(
                    DailySchedule("a", DailySchedule.Kind.Quiet, late.start, late.end),
                    DailySchedule("b", DailySchedule.Kind.Quiet, early.start, early.end),
                    DailySchedule("c", DailySchedule.Kind.Archive, early.start, early.end),
                ),
            )
        val model = SchedulesViewModel(DailySchedule.Kind.Quiet, preferences) { 180 }
        runCurrent()
        assertEquals(
            listOf("b" to hours(5, 6), "a" to hours(22, 7)),
            model.state.value.rows
                ?.map { it.id to it.hours },
        )
    }

    @Test
    fun aScheduleIsSentInUtcAndOnlyOnce() = runTest(dispatcher) {
        val model = SchedulesViewModel(DailySchedule.Kind.Quiet, preferences) { 180 }
        runCurrent()
        model.onIntent(SchedulesIntent.StartAdding)
        model.onIntent(SchedulesIntent.Pick(hours(8, 8)))
        model.onIntent(SchedulesIntent.Save)
        assertEquals(
            "settings.hours.same",
            model.state.value.editor
                ?.problem
                ?.key,
        )
        model.onIntent(SchedulesIntent.Pick(hours(22, 7)))
        assertNull(
            model.state.value.editor
                ?.problem,
        )
        repeat(2) { model.onIntent(SchedulesIntent.Save) }
        runCurrent()
        assertEquals(listOf("add 19:00-04:00"), preferences.calls)
        assertNull(model.state.value.editor)
        model.onIntent(SchedulesIntent.StartAdding)
        model.onIntent(SchedulesIntent.Save)
        assertEquals(
            "settings.hours.duplicate",
            model.state.value.editor
                ?.problem
                ?.key,
        )
    }

    @Test
    fun aRemovedScheduleCanComeBack() = runTest(dispatcher) {
        val night = hours(22, 7)
        preferences.schedules.value = LoadState.Loaded(listOf(DailySchedule("a", DailySchedule.Kind.Quiet, night.start, night.end)))
        val model = SchedulesViewModel(DailySchedule.Kind.Quiet, preferences) { 0 }
        runCurrent()
        model.onIntent(SchedulesIntent.Remove(assertNotNull(model.state.value.rows).single()))
        runCurrent()
        assertEquals(
            0,
            model.state.value.rows
                ?.size,
        )
        val undo = assertNotNull(assertIs<SettingsEffect.Say>(model.effects.first()).undo)
        repeat(2) {
            undo()
            runCurrent()
        }
        assertEquals(listOf("remove a", "add 22:00-07:00"), preferences.calls)
    }

    // Lists

    @Test
    fun wordsAreReadBeforeTheyAreSaved() = runTest(dispatcher) {
        preferences.blockedWords.value = LoadState.Loaded(listOf("spam"))
        val model = BlockedWordsViewModel(preferences)
        runCurrent()
        for ((text, key) in listOf("x" to "settings.words.short", "SPAM" to "settings.words.duplicate")) {
            model.onIntent(BlockedWordsIntent.Type(text))
            model.onIntent(BlockedWordsIntent.Add)
            assertEquals(
                key,
                model.state.value.problem
                    ?.key,
            )
        }
        model.onIntent(BlockedWordsIntent.Type("scam، spam\ncheap deal"))
        model.onIntent(BlockedWordsIntent.Add)
        runCurrent()
        assertEquals(listOf("words spam+scam+cheap deal"), preferences.calls)
        assertEquals("", model.state.value.text)
        model.onIntent(BlockedWordsIntent.Remove("spam"))
        runCurrent()
        assertEquals(
            listOf("scam", "cheap deal"),
            model.state.value.words
                ?.toList(),
        )
    }

    @Test
    fun anUnknownListIsNeverReplaced() = runTest(dispatcher) {
        preferences.blockedWords.value = LoadState.Failed(AppError.Network.NoConnection())
        val model = BlockedWordsViewModel(preferences)
        runCurrent()
        model.onIntent(BlockedWordsIntent.Type("spam"))
        model.onIntent(BlockedWordsIntent.Add)
        model.onIntent(BlockedWordsIntent.Remove("spam"))
        runCurrent()
        assertEquals(emptyList(), preferences.calls)
    }

    @Test
    fun aFailedWordStaysInTheField() = runTest(dispatcher) {
        preferences.answer = offline
        val model = BlockedWordsViewModel(preferences)
        runCurrent()
        model.onIntent(BlockedWordsIntent.Type("spam"))
        model.onIntent(BlockedWordsIntent.Add)
        runCurrent()
        assertEquals("spam", model.state.value.text)
        assertFalse(model.state.value.isSaving)
    }

    @Test
    fun unblockingNamesThePerson() = runTest(dispatcher) {
        val guest = BlockedAccount("1", null, isGuest = true, label = "x", handle = "#a1b2c3", avatarUrl = null)
        val gone = BlockedAccount("2", "u2", isGuest = false, label = "Deleted account", handle = "@deleted_2", avatarUrl = null)
        assertEquals(Words("guest.name"), guest.words())
        assertEquals(Words("settings.blocked.deleted"), gone.words())
        preferences.blockedAccounts.value = LoadState.Loaded(listOf(guest, gone))
        val model = BlockedAccountsViewModel(preferences)
        runCurrent()
        model.onIntent(BlockedAccountsIntent.Unblock(guest))
        runCurrent()
        assertEquals("Unblocked ONVO Guest", assertIs<SettingsEffect.Say>(model.effects.first()).words.text("en"))
        assertEquals(
            1,
            model.state.value.rows
                ?.size,
        )
    }

    // Devices

    @Test
    fun sessionsSplitIntoThisOneAndOthers() = runTest(dispatcher) {
        val here = Device("1", isCurrent = true, platform = "android", model = "Pixel 9")
        val there = Device("2", platform = "web")
        val devices = FakeDevices(here, there)
        val model = SessionsViewModel(devices)
        runCurrent()
        assertEquals(
            "1",
            model.state.value.current
                ?.id,
        )
        devices.answer = refused(500)
        model.onIntent(SessionsIntent.SignOut(there))
        runCurrent()
        assertEquals("settings.devices.signOutError", assertIs<SettingsEffect.Say>(model.effects.first()).words.key)
        devices.answer = done
        model.onIntent(SessionsIntent.SignOut(there))
        runCurrent()
        assertEquals("Logged out of Web browser", assertIs<SettingsEffect.Say>(model.effects.first()).words.text("en"))
        assertEquals(emptyList(), model.state.value.others)
    }

    // Words and search

    @Test
    fun errorsBecomeOurOwnWords() {
        assertNull(AppError.Auth.SessionExpired().words("x"))
        assertEquals(Words("auth.error.wait", count = 2), AppError.Network.RateLimited(61).words("x"))
        assertEquals(
            "settings.save.limited",
            AppError.Network
                .RateLimited(4)
                .words("x")
                ?.key,
        )
        assertEquals(
            "x",
            AppError.Network
                .ServerError(500)
                .words("x")
                ?.key,
        )
    }

    private fun found(
        query: String,
        language: String = "en",
    ) = SettingsSearch.find(query, language).map { it.title }

    @Test
    fun settingsAreFoundByTheWordsOfPeople() {
        assertEquals("appearance.theme", found("dark mode").first())
        assertEquals("settings.account.changePassword", found("PASSWORD").first())
        assertEquals("hours.quiet", found("sleep").first())
        assertTrue("settings.safety.blockedWords" in found("muted words"))
        assertEquals("appearance.theme", found("الوضع الداكن", "ar").first())
        assertEquals("settings.account.email", found("ايميل", "ar").first())
        assertTrue("settings.account.changePassword" in found("password", "ar"), "Words of the other language count too")
        assertEquals(emptyList(), found("   "))
        assertEquals(emptyList(), found("zzzz"))
    }

    @Test
    fun everyEntryHasItsTexts() {
        for (entry in SettingsSearch.all) {
            for (key in listOfNotNull(entry.title, entry.place, entry.words)) {
                for (language in listOf("en", "ar")) assertTrue(Words(key).text(language) != key, "$key is missing in $language")
            }
        }
        assertEquals(
            SettingsSearch.all.size,
            SettingsSearch.all
                .map { it.route }
                .toSet()
                .size,
        )
    }
}
