package me.onvo.core.format

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Both languages print the digits 0 to 9, like the web client. */
class OnvoFormatTest {
    private val date = Instant.parse("2026-12-24T21:08:00Z")

    @Test
    fun counts() {
        val cases =
            mapOf(
                0 to "0",
                999 to "999",
                1000 to "1K",
                1049 to "1K",
                1250 to "1.3K",
                12_345 to "12.3K",
                999_949 to "999.9K",
                999_950 to "1M",
                2_300_000 to "2.3M",
            )
        for ((value, text) in cases) assertEquals(text, OnvoFormat.compact(value))
        assertEquals("1,234,567", OnvoFormat.grouped(1_234_567))
        assertEquals("-1,000", OnvoFormat.grouped(-1000))
        assertEquals("999", OnvoFormat.grouped(999))
        assertEquals("4.0", OnvoFormat.average(4.0))
        assertEquals("4.3", OnvoFormat.average(4.25))
        assertEquals("12.3 MB", OnvoFormat.bytes(12_340_000, "en"))
        assertEquals("640 KB", OnvoFormat.bytes(640_000, "en"))
        assertEquals("0 بايت", OnvoFormat.bytes(0, "ar"))
    }

    @Test
    fun ages() {
        fun ago(
            seconds: Int,
            language: String = "en",
        ) = OnvoFormat.relative(date - seconds.seconds, date, language, "UTC")
        assertEquals("0s", ago(-50))
        assertEquals("59s", ago(59))
        assertEquals("59m", ago(3599))
        assertEquals("23h", ago(86_399))
        assertEquals("6d", ago(604_799))
        assertEquals("7d", ago(604_800))
        assertEquals("29d", ago(29 * 86_400))
        assertEquals("1mo", ago(30 * 86_400))
        assertEquals("1y", ago(365 * 86_400))
        assertEquals("2 د", ago(120, "ar"))
        assertEquals("2 س", ago(7200, "ar"))
        assertEquals("7 ي", ago(604_800, "ar"))
    }

    @Test
    fun `an age says when it reads differently`() {
        for (age in listOf(0, 1, 59, 60, 61, 3599, 3600, 86_399, 86_400, 604_799)) {
            val time = date - age.seconds
            val change = assertNotNullValue(OnvoFormat.relativeChangesIn(time, date))
            val now = OnvoFormat.relative(time, date, "en", "UTC")
            assertEquals(now, OnvoFormat.relative(time, date + change - 1.seconds, "en", "UTC"))
            assertTrue(now != OnvoFormat.relative(time, date + change, "en", "UTC"), "$age")
        }
        assertNull(OnvoFormat.relativeChangesIn(date - (30 * 86_400).seconds, date))
        // The clock of the server may be ahead.
        assertEquals(6.seconds, OnvoFormat.relativeChangesIn(date + 5.seconds, date))
    }

    @Test
    fun `ages in words`() {
        assertEquals("Just now", OnvoFormat.spoken(date - 20.seconds, date, "en"))
        assertEquals("1 minute ago", OnvoFormat.spoken(date - 60.seconds, date, "en"))
        assertEquals("3 hours ago", OnvoFormat.spoken(date - 180.minutes, date, "en"))
        assertEquals("قبل ساعتين", OnvoFormat.spoken(date - 120.minutes, date, "ar"))
        assertEquals("قبل 3 ساعات", OnvoFormat.spoken(date - 180.minutes, date, "ar"))
    }

    @Test
    fun dates() {
        assertEquals("Dec 24, 2026", OnvoFormat.date(date, "en", "UTC"))
        assertEquals("24 ديسمبر 2026", OnvoFormat.date(date, "ar", "UTC"))
        assertEquals("Thu, Dec 24", OnvoFormat.weekday(date, "en", "UTC"))
        assertEquals("الخميس، 24 ديسمبر", OnvoFormat.weekday(date, "ar", "UTC"))
        assertEquals("9:08 PM", OnvoFormat.time(date, false, "en", "UTC"))
        assertEquals("9:08 م", OnvoFormat.time(date, false, "ar", "UTC"))
        assertEquals("21:08", OnvoFormat.time(date, true, "ar", "UTC"))
        assertEquals("Dec 24, 2026 at 21:08", OnvoFormat.dateTime(date, true, "en", "UTC"))
        assertEquals("12:05 AM", OnvoFormat.clock(5, false, "en"))
        assertEquals("12:00 PM", OnvoFormat.clock(12 * 60, false, "en"))
        assertEquals("9:08 PM · Dec 24, 2026", RelativeTime.full(date, false, "en", "UTC"))
    }

    @Test
    fun `the calendar follows the zone`() {
        assertEquals("Dec 25", OnvoFormat.day(date, "en", "Asia/Riyadh"))
        assertEquals("12:08 AM", OnvoFormat.time(date, false, "en", "Asia/Riyadh"))
        assertEquals("Dec 31, 1969", OnvoFormat.date(Instant.fromEpochSeconds(-1), "en", "UTC"))
        assertEquals("Feb 29, 2024", OnvoFormat.date(Instant.parse("2024-02-29T23:59:59Z"), "en", "UTC"))
        assertEquals("Mar 1, 2100", OnvoFormat.date(Instant.parse("2100-03-01T00:00:00Z"), "en", "UTC"))
        // Summer time in Berlin starts at 01:00 UTC.
        assertEquals("01:59", OnvoFormat.time(Instant.parse("2026-03-29T00:59:00Z"), true, "en", "Europe/Berlin"))
        assertEquals("03:00", OnvoFormat.time(Instant.parse("2026-03-29T01:00:00Z"), true, "en", "Europe/Berlin"))
    }

    @Test
    fun `days of a conversation`() {
        val late = Instant.parse("2026-12-24T23:59:00Z")
        val early = Instant.parse("2026-12-25T00:01:00Z")
        assertEquals(false, OnvoFormat.isSameDay(late, early, "UTC"))
        assertEquals(true, OnvoFormat.isSameDay(late, early, "Asia/Riyadh"))
        assertEquals(1, OnvoFormat.daysAgo(late, early, "UTC"))
        assertEquals(0, OnvoFormat.daysAgo(early, late, "UTC"))
    }

    @Test
    fun `times of the server`() {
        assertEquals(date, RelativeTime.parse("2026-12-24T21:08:00.000Z"))
        assertEquals(date, RelativeTime.parse("2026-12-24T21:08:00Z"))
        assertEquals(date, RelativeTime.parse("2026-12-25T00:08:00+03:00"))
        assertNull(RelativeTime.parse(""))
        assertNull(RelativeTime.parse("yesterday"))
        assertEquals("", RelativeTime.short(null))
    }

    @Test
    fun durations() {
        assertEquals("0:07", OnvoFormat.duration(7.seconds))
        assertEquals("3:42", OnvoFormat.duration(222.seconds))
        assertEquals("1:02:09", OnvoFormat.duration(3729.seconds))
    }

    @Test
    fun games() {
        assertEquals("\u20661–8\u2069", GameFormat.players(1, 8))
        assertEquals("8", GameFormat.players(8, 8))
        assertEquals(0f, GameFormat.starFill(null))
        assertEquals(0.9f, GameFormat.starFill(4.46), 0.0001f)
    }

    private fun <T : Any> assertNotNullValue(value: T?): T = value ?: throw AssertionError("Nothing there")
}
