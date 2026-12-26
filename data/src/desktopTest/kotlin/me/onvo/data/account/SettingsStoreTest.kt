package me.onvo.data.account

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import me.onvo.core.error.AppError
import me.onvo.core.error.status
import me.onvo.core.state.LoadState
import me.onvo.core.state.value
import me.onvo.domain.account.AccountClosing
import me.onvo.domain.account.AccountPreferences
import me.onvo.domain.account.ClockHours
import me.onvo.domain.account.ClockTime
import me.onvo.domain.account.CountryRule
import me.onvo.domain.account.DailySchedule
import me.onvo.domain.account.InboxPreference
import me.onvo.domain.account.LinkCardStyle
import me.onvo.domain.account.NotificationPreference
import me.onvo.domain.account.PreferenceField
import me.onvo.domain.account.ProfileUpdate
import me.onvo.domain.account.SafetyPreference
import me.onvo.domain.session.SessionGeneration

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsStoreTest {
    private val save = "POST settings/preferences"

    private fun account(preferences: String = "{}") = data(
        """{"plus_active":false,"user":{"id":"7","username":"maya","email":"maya@example.com","email_verified":true},"preferences":$preferences,"links":[]}""",
    )

    private fun TestScope.store(server: FakeServer) = SettingsStore(server.api, server.values, server.tokens, backgroundScope, server.now)

    private fun TestScope.server(preferences: String = "{}") = FakeServer(this).apply { on("GET settings", account(preferences)) }

    private val SettingsStore.shown: AccountPreferences get() = checkNotNull(preferences.value.shown)

    @Test
    fun recordedAnswersAreRead() = runTest {
        val server = FakeServer(this).apply { on("GET settings", fixture("settings/settings")) }
        val store = store(server)
        val account = store.load().ok()
        assertEquals("you", account.username)
        assertNull(account.gender, "unspecified is no answer")
        assertEquals(3, account.links.size)
        assertEquals(emptySet(), account.providers)
        assertEquals(LoadState.Loaded(account), store.account.value)
        assertTrue(store.shown[NotificationPreference.RoomReady])
        server.on("GET settings", fixture("settings/settings-country-rules"))
        store.loadPreferences(force = true).ok()
        assertEquals(CountryRule(CountryRule.Mode.Block, listOf("IN")), store.shown.directCountries)
        assertEquals(CountryRule.Everyone, store.shown.questionCountries)
    }

    @Test
    fun aSwitchShowsAtOnceAndStays() = runTest {
        val server = server()
        val store = store(server)
        store.load().ok()
        val change = async { store.set(InboxPreference.Paused, true) }
        runCurrent()
        assertTrue(store.shown[InboxPreference.Paused])
        assertTrue(InboxPreference.Paused in store.preferences.value.saving)
        change.await().ok()
        assertEquals(listOf<String?>("""{"section":"inbox","value":{"stop_all":true}}"""), server.bodies(save))
        assertEquals(emptySet<PreferenceField>(), store.preferences.value.saving)
        assertTrue(store.shown[InboxPreference.Paused])
    }

    @Test
    fun aRefusedSwitchGoesBackAndSaysWhy() = runTest {
        val server = server()
        val store = store(server)
        store.load().ok()
        server.on(save, refusal(429))
        assertEquals(429, store.set(SafetyPreference.HideLikes, true).failed().status)
        assertFalse(store.shown[SafetyPreference.HideLikes])
        assertNotNull(store.preferences.value.failures[SafetyPreference.HideLikes])
        server.forget(save)
        store.set(SafetyPreference.HideLikes, true).ok()
        assertNull(store.preferences.value.failures[SafetyPreference.HideLikes])
    }

    @Test
    fun quickTapsAreMergedAndTheLastOneWins() = runTest {
        val server = server()
        val store = store(server)
        store.load().ok()

        fun body(value: Boolean): String? = """{"section":"inbox","value":{"stop_music":$value}}"""
        // The first tap goes out at once. The ones that come while it is on its way wait together.
        listOf(true, false, true, false).map { async { store.set(InboxPreference.NoMusic, it) } }.awaitAll().forEach { it.ok() }
        assertEquals(listOf(body(true), body(false)), server.bodies(save))
        assertFalse(store.shown[InboxPreference.NoMusic])
        listOf(true, false, true).map { async { store.set(InboxPreference.NoMusic, it) } }.awaitAll().forEach { it.ok() }
        assertEquals(3, server.bodies(save).size, "in the end nothing was left to change")
        assertTrue(store.shown[InboxPreference.NoMusic])
    }

    @Test
    fun manyNotificationSwitchesAreSavedOneRequestAtATime() = runTest {
        val server = server("""{"notifications":{"notify_new_like":true,"notify_from_the_future":false,"notify_recommendation":false}}""")
        val store = store(server)
        store.load().ok()
        val keys =
            listOf(
                NotificationPreference.Replies,
                NotificationPreference.Likes,
                NotificationPreference.Followers,
                NotificationPreference.StoryLikes,
                NotificationPreference.GameComments,
            )
        keys.map { async { store.set(it, false) } }.awaitAll().forEach { it.ok() }
        assertEquals(1, server.mostAtOnce)
        assertTrue(server.bodies(save).size <= 2)
        val last =
            server
                .sent(save)
                .last()
                .body
                .getValue("value")
                .jsonObject
        for (key in keys) assertEquals(JsonPrimitive(false), last[key.wire], key.wire)
        // It followed the replies until now, and keeps what the person saw.
        assertEquals(JsonPrimitive(true), last["notify_room_ready"])
        assertEquals(JsonPrimitive(false), last["notify_from_the_future"])
        assertEquals(JsonPrimitive(false), last["notify_recommendation"])
        assertTrue(keys.none { store.shown[it] })
    }

    @Test
    fun notificationsAreReadAgainWhenTheCopyIsOld() = runTest {
        val server = server("""{"notifications":{"notify_new_like":true}}""")
        val store = store(server)
        store.load().ok()
        store.set(NotificationPreference.Likes, false).ok()
        store.set(NotificationPreference.Followers, false).ok()
        assertEquals(2, server.sent("GET settings").size)
        // Another device changed something in the meantime.
        server.on("GET settings", account("""{"notifications":{"notify_story_like":false}}"""))
        advanceTimeBy(61_000)
        store.set(NotificationPreference.Replies, false).ok()
        val last =
            server
                .sent(save)
                .last()
                .body
                .getValue("value")
                .jsonObject
        assertEquals(JsonPrimitive(false), last["notify_story_like"])
    }

    @Test
    fun nothingIsSavedOverSettingsThatDidNotLoad() = runTest {
        val server = server().apply { on("GET settings", refusal(500)) }
        val store = store(server)
        store.load().failed()
        assertIs<LoadState.Failed>(store.account.value)
        store.set(NotificationPreference.Likes, false).failed()
        assertEquals(emptyList(), server.bodies(save))
        // A section that can not be read is as bad.
        server.on("GET settings", account("[]"))
        store.set(NotificationPreference.Likes, false).failed()
        assertEquals(emptyList(), server.bodies(save))
    }

    @Test
    fun anEarlierReadDoesNotUndoAChange() = runTest {
        val server = server()
        val store = store(server)
        store.load().ok()
        val read = async { store.load(force = true) }
        runCurrent()
        store.set(InboxPreference.Paused, true).ok()
        read.await().ok()
        assertTrue(store.shown[InboxPreference.Paused])
        assertEquals(1, server.mostAtOnce)
    }

    @Test
    fun countryRules() = runTest {
        val server = server("""{"inbox":{"stop_music":true,"question_countries":{"mode":"what"}}}""")
        val store = store(server)
        store.load().ok()
        assertEquals(CountryRule.Mode.None, store.shown.questionCountries.mode, "a damaged rule lets nobody through")
        store.setCountries(CountryRule.Channel.Direct, CountryRule(CountryRule.Mode.Allow)).ok()
        assertEquals(emptyList(), server.bodies(save), "an empty list is not sent")
        store.setCountries(CountryRule.Channel.Direct, CountryRule(CountryRule.Mode.Allow, listOf("SA", "JO", "SA"))).ok()
        assertEquals(
            listOf<String?>("""{"section":"inbox","value":{"dm_countries":{"mode":"allow","countries":["JO","SA"]}}}"""),
            server.bodies(save),
        )
        assertEquals(listOf("JO", "SA"), store.shown.directCountries.countries)
        assertTrue(store.shown[InboxPreference.NoMusic])
    }

    @Test
    fun privacyWaitsForTheServer() = runTest {
        val server = server()
        val store = store(server)
        store.load().ok()
        server.on(save, refusal(500))
        store.setPrivate(true).failed()
        assertFalse(store.shown.isPrivate)
        server.forget(save)
        val change = async { store.setPrivate(true) }
        runCurrent()
        assertFalse(store.shown.isPrivate)
        assertTrue(PreferenceField.PrivateAccount in store.preferences.value.saving)
        change.await().ok()
        assertTrue(store.shown.isPrivate)
        assertEquals("""{"section":"privacy_status","value":"private"}""", server.bodies(save).last())
    }

    @Test
    fun theLinkCardIsWhatTheServerSaved() = runTest {
        val server = server().apply { on("PUT settings/og", fixture("settings/write-og")) }
        val store = store(server)
        store.load().ok()
        store.setLinkCard(LinkCardStyle("#8b5cf6")).ok()
        assertEquals("""{"accent":"#8b5cf6","tagline":null}""", server.bodies("PUT settings/og").single())
        assertEquals("Ask me about starting", store.shown.card?.tagline)
    }

    @Test
    fun accountFields() = runTest {
        val server = server()
        val store = store(server)
        store.load().ok()

        fun shown() = checkNotNull(store.account.value.value)
        store.setEmail("new@example.com").ok()
        assertEquals("new@example.com" to false, shown().email to shown().emailVerified)
        store.setCountry("JO").ok()
        assertEquals(listOf<String?>("""{"country":"JO"}"""), server.bodies("POST settings/profile"))
        store.setGender("female").ok()
        store.setGender("").ok()
        assertNull(shown().gender)
        server.on("POST settings/username", refusal(409))
        assertIs<AppError.Auth.UsernameAlreadyTaken>(store.setUsername("sana").failed())
        assertEquals("maya", shown().username)
        store.updateProfile(ProfileUpdate(displayName = "Maya", bio = "", showRoom = true)).ok()
        assertEquals("Maya", shown().displayName)
        assertNull(shown().bio)
        assertTrue(shown().showRoom)
        assertEquals("""{"display_name":"Maya","bio":"","show_room":true}""", server.bodies("POST settings/profile").last())
    }

    @Test
    fun aWrongPasswordIsNotTheEndOfTheLogin() = runTest {
        val server = server().apply { on("POST auth/password/change", refusal(401, "current password incorrect", code = "unauthorized")) }
        assertIs<AppError.Auth.InvalidCredentials>(store(server).changePassword("wrong", "long enough").failed())
        assertEquals("access", server.tokens.access)
    }

    @Test
    fun closingTheAccountSignsOut() = runTest {
        val server = server()
        val store = store(server)
        store.load().ok()
        server.on("POST settings/account/delete", refusal(500))
        store.close(AccountClosing.entries.first()).failed()
        assertEquals("access", server.tokens.access)
        server.forget("POST settings/account/delete")
        store.close(AccountClosing.entries.first()).ok()
        assertNull(server.tokens.access)
        runCurrent()
        assertNull(store.preferences.value.shown)
    }

    @Test
    fun theLanguageIsSentAgainAfterAFailure() = runTest {
        val server = server().apply { on(save, lost) }
        val store = store(server)
        store.setLanguage("ar")
        server.forget(save)
        store.load(force = true).ok()
        store.load(force = true).ok()
        assertEquals(List<String?>(2) { """{"section":"language","value":"ar"}""" }, server.bodies(save))
    }

    @Test
    fun theLastVisitIsThereWithoutAConnection() = runTest {
        val folder = Path(Files.createTempDirectory("onvo-settings").toString())
        val server = FakeServer(this, folder).apply { on("GET settings", account("""{"privacy_status":"private"}""")) }
        store(server).load().ok()
        advanceUntilIdle()
        server.on("GET settings", lost)
        val later = store(server)
        later.load()
        assertTrue(later.shown.isPrivate)
    }

    @Test
    fun goingBackAndForthDoesNotAskAgain() = runTest {
        val server = server()
        val store = store(server)
        store.load().ok()
        store.loadPreferences().ok()
        assertEquals(1, server.calls.size)
        advanceTimeBy(61_000)
        store.load().ok()
        assertEquals(2, server.calls.size)
    }

    @Test
    fun theNextAccountSeesNothingOfTheLastOne() = runTest {
        val server = server("""{"privacy_status":"private"}""")
        val store = store(server)
        store.load().ok()
        val change = async { store.set(InboxPreference.Paused, true) }
        runCurrent()
        SessionGeneration.advance()
        assertIs<AppError.Auth.SessionExpired>(change.await().failed())
        runCurrent()
        assertNull(store.preferences.value.shown)
        assertEquals(LoadState.Idle, store.account.value)
        assertEquals(LoadState.Idle, store.blockedWords.value)
    }

    @Test
    fun aScreenThatClosesDoesNotStopAChange() = runTest {
        val server = server()
        val store = store(server)
        store.load().ok()
        val screen = launch { store.set(InboxPreference.Paused, true) }
        runCurrent()
        screen.cancel()
        advanceTimeBy(100)
        assertEquals(1, server.bodies(save).size)
        assertTrue(store.shown[InboxPreference.Paused])
        assertEquals(emptySet<PreferenceField>(), store.preferences.value.saving)
    }

    @Test
    fun listsTakeRowsAwayAtOnceAndBringThemBack() = runTest {
        val server = FakeServer(this).apply { on("GET settings/blocked", fixture("settings/blocked")) }
        val store = store(server)
        store.loadBlockedAccounts().ok()
        val rows = checkNotNull(store.blockedAccounts.value.value)
        assertEquals(listOf(true, false), rows.map { it.isGuest })
        server.on("DELETE settings/blocked/3", refusal(500))
        val removal = async { store.unblock("3") }
        runCurrent()
        assertEquals(
            listOf("2"),
            store.blockedAccounts.value.value
                ?.map { it.id },
        )
        removal.await().failed()
        assertEquals(rows, store.blockedAccounts.value.value)
        store.unblock("2").ok()
        assertEquals(
            listOf("3"),
            store.blockedAccounts.value.value
                ?.map { it.id },
        )
    }

    @Test
    fun schedules() = runTest {
        val server =
            FakeServer(this).apply {
                on("GET settings/schedules", fixture("settings/schedules"))
                on("POST settings/schedules", data("""{"id":"9"}"""))
            }
        val store = store(server)
        store.loadSchedules().ok()
        val new = store.addSchedule(DailySchedule.Kind.Archive, ClockHours(ClockTime.of(60), ClockTime.of(120))).ok()
        assertEquals("""{"type":"auto_archive","starts_at":"01:00","ends_at":"02:00"}""", server.bodies("POST settings/schedules").single())
        assertEquals(
            listOf("1", "9"),
            store.schedules.value.value
                ?.map { it.id },
        )
        store.removeSchedule(new.id).ok()
        assertEquals(
            listOf("1"),
            store.schedules.value.value
                ?.map { it.id },
        )
    }

    @Test
    fun blockedWordsAreWhatTheServerSays() = runTest {
        val path = "settings/safety/blocked-words"
        val server =
            FakeServer(this).apply {
                on("GET $path", fixture("settings/blocked-words"))
                on("POST $path", data("""{"blocked_words":["giveaway","crypto","art"]}"""))
            }
        val store = store(server)
        store.loadBlockedWords().ok()
        store.setBlockedWords(listOf("giveaway", "crypto", " ART")).ok()
        assertEquals(listOf("giveaway", "crypto", "art"), store.blockedWords.value.value)
        server.on("POST $path", refusal(500))
        store.setBlockedWords(emptyList()).failed()
        assertEquals(
            3,
            store.blockedWords.value.value
                ?.size,
        )
    }
}
