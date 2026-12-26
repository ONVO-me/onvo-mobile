package me.onvo.feature.notifications.list

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import me.onvo.core.text.Strings
import me.onvo.domain.notifications.AppNotification.Destination
import me.onvo.domain.notifications.AppNotification.Kind
import me.onvo.feature.notifications.leo
import me.onvo.feature.notifications.maya
import me.onvo.feature.notifications.notice
import me.onvo.navigation.AppLink
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet

class NoticeRulesTest {
    private fun ages(
        vararg times: String,
        now: String,
        zone: String = "UTC",
    ) = NoticeSection
        .of(times.mapIndexed { index, time -> notice("$index", at = Instant.parse(time)) }, Instant.parse(now), zone)
        .map { it.age to it.rows.size }

    @Test
    fun everySwitchHasAName() {
        for (key in NoticeSwitches.offered) {
            val name = "settings.notif.${key.wire}"
            assertNotEquals(name, Strings.text(name))
        }
    }

    @Test
    fun rowsAreGroupedByDay() {
        assertEquals(
            listOf(NoticeAge.Today to 2, NoticeAge.Yesterday to 1, NoticeAge.Week to 1, NoticeAge.Earlier to 1),
            ages(
                "2026-12-24T17:00:00Z",
                "2026-12-24T00:01:00Z",
                "2026-12-23T23:59:00Z",
                "2026-12-19T12:00:00Z",
                "2026-11-02T12:00:00Z",
                now = "2026-12-24T18:00:00Z",
            ),
        )
    }

    @Test
    fun daysFollowTheTimeZoneOfThePhone() {
        val time = "2026-12-23T23:30:00Z"
        assertEquals(listOf(NoticeAge.Yesterday to 1), ages(time, now = "2026-12-24T10:00:00Z"))
        assertEquals(listOf(NoticeAge.Today to 1), ages(time, now = "2026-12-24T10:00:00Z", zone = "Europe/Berlin"))
    }

    @Test
    fun aPhoneWithASlowClockStillSaysToday() {
        val now = Instant.parse("2026-12-23T23:58:00Z")
        val sections = NoticeSection.of(listOf(notice("1", at = now + 5.minutes)), now, "UTC")
        assertEquals(NoticeAge.Today, sections.single().age)
    }

    @Test
    fun aTapOpensWhatTheRowIsAbout() {
        fun target(
            destination: Destination?,
            kind: Kind = Kind.Like,
        ) = notice("1", kind, destination = destination).target("isla")
        assertNull(target(null))
        assertEquals(NoticeTarget.Page(Route.Thread("20", "31")), target(Destination.Post("20", "31")))
        assertEquals(NoticeTarget.Page(Route.Question("5")), target(Destination.Question("5")))
        assertEquals(NoticeTarget.Page(Route.GameReplies("word-storm", "9")), target(Destination.Game("word-storm", "9")))
        assertEquals(
            NoticeTarget.Viewer(Sheet.Story("3", owner = "isla", panel = AppLink.StoryPanel.Comments)),
            target(Destination.Story("3"), Kind.StoryComment),
        )
    }

    @Test
    fun oneFollowerIsAProfileAndSeveralAreTheOwnList() {
        val place = Destination.Profile("maya")
        assertEquals(NoticeTarget.Page(Route.Profile("maya")), notice("1", Kind.Follow, destination = place).target("isla"))
        val two = notice("1", Kind.Follow, actors = listOf(maya, leo), destination = place)
        assertEquals(NoticeTarget.Page(Route.Followers("isla")), two.target("isla"))
    }

    @Test
    fun everyKindButRepostsHasASwitch() {
        assertEquals(listOf(Kind.Repost), Kind.entries.filter { it.preference == null })
    }
}
