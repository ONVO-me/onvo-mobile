package me.onvo.domain.account

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PreferencesTest {
    @Test
    fun switchesHaveDefaults() {
        val new = AccountPreferences()
        assertTrue(new[SafetyPreference.ProfanityFilter])
        assertTrue(new[SafetyPreference.StoriesForGuests])
        assertFalse(new[SafetyPreference.RegisteredOnly])
        assertFalse(new[InboxPreference.Paused])
        assertTrue(NotificationPreference.entries.all { new[it] })
    }

    @Test
    fun aSwitchThatFollowsAnotherKeepsWhatWasOnScreen() {
        val quiet =
            AccountPreferences(
                notifications =
                    PreferenceSwitches(
                        mapOf(
                            "notify_new_reply" to false,
                            "notify_from_the_future" to true,
                        ),
                    ),
            )
        assertFalse(quiet[NotificationPreference.RoomReady])
        val loud = quiet.with(NotificationPreference.Replies, true)
        assertTrue(loud[NotificationPreference.Replies])
        assertFalse(loud[NotificationPreference.RoomReady])
        assertEquals(true, loud.notifications.saved["notify_from_the_future"])
    }

    @Test
    fun countryRulesAreCleaned() {
        assertEquals(listOf("JO", "SA"), CountryRule(CountryRule.Mode.Allow, listOf("sa", "JO", "SA")).cleaned.countries)
        assertEquals(emptyList(), CountryRule(CountryRule.Mode.Same, listOf("SA")).cleaned.countries)
        assertFalse(CountryRule(CountryRule.Mode.Block).isValid)
        assertTrue(CountryRule(CountryRule.Mode.None).isValid)
    }

    @Test
    fun schedulesMoveBetweenClocks() {
        val night = ClockHours(ClockTime.of(22 * 60), ClockTime.of(7 * 60))
        assertTrue(night.endsNextDay)
        assertEquals("16:30", night.start.utc(330).wire)
        assertEquals("01:30", night.end.utc(330).wire)
        assertEquals(night.start, night.start.utc(-600).local(-600))
        assertEquals("23:05", ClockTime.parse("23:05:00")?.wire)
        assertNull(ClockTime.parse("24:00"))
        assertNull(ClockTime.parse("x"))
        assertEquals(ClockHours.Problem.Same, ClockHours(night.start, night.start).problem(emptyList()))
        assertEquals(ClockHours.Problem.Duplicate, night.problem(listOf(night)))
        assertNull(night.problem(emptyList()))
    }

    @Test
    fun blockedWordsAreRead() {
        fun words(vararg all: String) = BlockedWords.Reading.Words(all.toList())

        fun refused(problem: BlockedWords.Problem) = BlockedWords.Reading.Refused(problem)
        assertEquals(words("spoiler", "art"), BlockedWords.reading(" art ", listOf("spoiler")))
        assertEquals(words("one", "two", "three", "أربعة"), BlockedWords.reading("one, two\nthree، أربعة", emptyList()))
        assertEquals(refused(BlockedWords.Problem.Short), BlockedWords.reading("a", emptyList()))
        assertEquals(refused(BlockedWords.Problem.Duplicate), BlockedWords.reading("Spoiler", listOf("spoiler")))
        assertEquals(words("spoiler", "new"), BlockedWords.reading("spoiler, new", listOf("spoiler")))
        assertEquals(refused(BlockedWords.Problem.Limit), BlockedWords.reading("another", List(200) { "word$it" }))
    }

    @Test
    fun devicesHaveNames() {
        fun name(
            platform: String,
            model: String?,
            maker: String? = null,
        ) = DeviceNames.label(platform, model, maker)
        assertEquals(DeviceNames.Label(DeviceNames.Kind.Phone, "Pixel 9"), name("android", "Pixel 9", "Google"))
        assertEquals("Samsung SM-S928B", name("android", "SM-S928B", "samsung").name)
        assertEquals("Samsung Galaxy", name("android", "Samsung Galaxy", "samsung").name)
        assertEquals("iPhone 16 Pro", name("ios", "iPhone17,1").name)
        assertEquals("iPhone", name("ios", "iPhone99,1").name)
        val cut = "Mozilla/5.0 (iPhone; CPU iPhone OS 26_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Vers"
        assertEquals(DeviceNames.Label(DeviceNames.Kind.Phone, "Safari · iPhone"), name("web", cut))
        assertEquals(DeviceNames.Label(DeviceNames.Kind.Computer, null), name("web", null))
    }
}
