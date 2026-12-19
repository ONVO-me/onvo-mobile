package me.onvo.core.time

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

class RelativeTimeTest {
    private val now = Instant.parse("2026-06-18T15:42:00Z")

    @Test
    fun parseIso_handles_plain_fractional_and_invalid_inputs() {
        assertEquals(now, RelativeTime.parseIso("2026-06-18T15:42:00Z"))
        assertEquals(
            Instant.parse("2026-06-18T15:42:00.500Z"),
            RelativeTime.parseIso("2026-06-18T15:42:00.500Z"),
        )
        assertNull(RelativeTime.parseIso(""))
        assertNull(RelativeTime.parseIso("not-a-timestamp"))
        assertEquals("", RelativeTime.short("", now = now, locale = "en"))
        assertEquals("", RelativeTime.full("invalid", now = now, locale = "ar"))
        assertEquals("", RelativeTime.timestamp("invalid", locale = "en", timeZone = TimeZone.UTC))
    }

    @Test
    fun short_english_matches_ios_thresholds() {
        assertEquals("now", RelativeTime.short((now - 0.seconds).toString(), now, "en"))
        assertEquals("now", RelativeTime.short((now - 59.seconds).toString(), now, "en"))
        assertEquals("now", RelativeTime.short((now + 10.seconds).toString(), now, "en"))
        assertEquals("1m", RelativeTime.short((now - 60.seconds).toString(), now, "en"))
        assertEquals("5m", RelativeTime.short((now - 5.minutes).toString(), now, "en"))
        assertEquals("59m", RelativeTime.short((now - 59.minutes).toString(), now, "en"))
        assertEquals("1h", RelativeTime.short((now - 1.hours).toString(), now, "en"))
        assertEquals("20h", RelativeTime.short((now - 20.hours).toString(), now, "en"))
        assertEquals("1d", RelativeTime.short((now - 1.days).toString(), now, "en"))
        assertEquals("29d", RelativeTime.short((now - 29.days).toString(), now, "en"))
        assertEquals("1mo", RelativeTime.short((now - 30.days).toString(), now, "en"))
        assertEquals("12mo", RelativeTime.short((now - 364.days).toString(), now, "en"))
        assertEquals("1y", RelativeTime.short((now - 365.days).toString(), now, "en"))
        assertEquals("2y", RelativeTime.short((now - 730.days).toString(), now, "en"))
    }

    @Test
    fun short_arabic_uses_localized_abbreviations() {
        assertEquals("الآن", RelativeTime.short((now - 10.seconds).toString(), now, "ar"))
        assertEquals("5 د", RelativeTime.short((now - 5.minutes).toString(), now, "ar"))
        assertEquals("20 س", RelativeTime.short((now - 20.hours).toString(), now, "ar"))
        assertEquals("3 ي", RelativeTime.short((now - 3.days).toString(), now, "ar"))
        assertEquals("2 ش", RelativeTime.short((now - 60.days).toString(), now, "ar"))
        assertEquals("2 سنة", RelativeTime.short((now - 730.days).toString(), now, "ar-EG"))
    }

    @Test
    fun full_english_uses_singular_and_plural_forms() {
        assertEquals("just now", RelativeTime.full((now - 30.seconds).toString(), now, "en"))
        assertEquals("1 minute ago", RelativeTime.full((now - 1.minutes).toString(), now, "en"))
        assertEquals("5 minutes ago", RelativeTime.full((now - 5.minutes).toString(), now, "en"))
        assertEquals("1 hour ago", RelativeTime.full((now - 1.hours).toString(), now, "en"))
        assertEquals("3 hours ago", RelativeTime.full((now - 3.hours).toString(), now, "en"))
        assertEquals("1 day ago", RelativeTime.full((now - 1.days).toString(), now, "en"))
        assertEquals("10 days ago", RelativeTime.full((now - 10.days).toString(), now, "en"))
        assertEquals("1 month ago", RelativeTime.full((now - 30.days).toString(), now, "en"))
        assertEquals("4 months ago", RelativeTime.full((now - 120.days).toString(), now, "en"))
        assertEquals("1 year ago", RelativeTime.full((now - 365.days).toString(), now, "en"))
        assertEquals("2 years ago", RelativeTime.full((now - 730.days).toString(), now, "en"))
    }

    @Test
    fun full_arabic_applies_plural_rules_0_1_2_3_to_10_and_11_plus() {
        // 0 (< 60s)
        assertEquals("الآن", RelativeTime.full((now - 0.seconds).toString(), now, "ar"))

        // Minutes: 1, 2, 3..10, 11+
        assertEquals("منذ دقيقة", RelativeTime.full((now - 1.minutes).toString(), now, "ar"))
        assertEquals("منذ دقيقتين", RelativeTime.full((now - 2.minutes).toString(), now, "ar"))
        assertEquals("منذ 3 دقائق", RelativeTime.full((now - 3.minutes).toString(), now, "ar"))
        assertEquals("منذ 10 دقائق", RelativeTime.full((now - 10.minutes).toString(), now, "ar"))
        assertEquals("منذ 11 دقيقة", RelativeTime.full((now - 11.minutes).toString(), now, "ar"))
        assertEquals("منذ 45 دقيقة", RelativeTime.full((now - 45.minutes).toString(), now, "ar"))

        // Hours: 1, 2, 3..10, 11+
        assertEquals("منذ ساعة", RelativeTime.full((now - 1.hours).toString(), now, "ar"))
        assertEquals("منذ ساعتين", RelativeTime.full((now - 2.hours).toString(), now, "ar"))
        assertEquals("منذ 5 ساعات", RelativeTime.full((now - 5.hours).toString(), now, "ar"))
        assertEquals("منذ 12 ساعة", RelativeTime.full((now - 12.hours).toString(), now, "ar"))

        // Days: 1, 2, 3..10, 11+
        assertEquals("منذ يوم", RelativeTime.full((now - 1.days).toString(), now, "ar"))
        assertEquals("منذ يومين", RelativeTime.full((now - 2.days).toString(), now, "ar"))
        assertEquals("منذ 7 أيام", RelativeTime.full((now - 7.days).toString(), now, "ar"))
        assertEquals("منذ 15 يومًا", RelativeTime.full((now - 15.days).toString(), now, "ar"))

        // Months: 1, 2, 3..10, 11+
        assertEquals("منذ شهر", RelativeTime.full((now - 30.days).toString(), now, "ar"))
        assertEquals("منذ شهرين", RelativeTime.full((now - 60.days).toString(), now, "ar"))
        assertEquals("منذ 6 أشهر", RelativeTime.full((now - 180.days).toString(), now, "ar"))
        assertEquals("منذ 11 شهرًا", RelativeTime.full((now - 330.days).toString(), now, "ar"))

        // Years: 1, 2, 3..10, 11+
        assertEquals("منذ سنة", RelativeTime.full((now - 365.days).toString(), now, "ar"))
        assertEquals("منذ سنتين", RelativeTime.full((now - 730.days).toString(), now, "ar"))
        assertEquals("منذ 4 سنوات", RelativeTime.full((now - (365 * 4).days).toString(), now, "ar"))
        assertEquals("منذ 12 سنة", RelativeTime.full((now - (365 * 12).days).toString(), now, "ar"))
    }

    @Test
    fun timestamp_formats_focused_post_time_in_english_and_arabic() {
        assertEquals(
            "3:42 PM · Jun 18, 2026",
            RelativeTime.timestamp("2026-06-18T15:42:00Z", locale = "en", timeZone = TimeZone.UTC),
        )
        assertEquals(
            "3:42 م · 18 يونيو 2026",
            RelativeTime.timestamp("2026-06-18T15:42:00Z", locale = "ar", timeZone = TimeZone.UTC),
        )
        assertEquals(
            "12:05 AM · Jan 1, 2026",
            RelativeTime.timestamp("2026-01-01T00:05:00Z", locale = "en", timeZone = TimeZone.UTC),
        )
        assertEquals(
            "12:05 ص · 1 يناير 2026",
            RelativeTime.timestamp("2026-01-01T00:05:00Z", locale = "ar", timeZone = TimeZone.UTC),
        )
    }
}
