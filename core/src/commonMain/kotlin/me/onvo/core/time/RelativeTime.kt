package me.onvo.core.time

import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * Pure KMP localized relative-time and timestamp formatter (EN + AR).
 *
 * Ports iOS `Core/Util/RelativeTime.swift` while fixing iOS bug #29 where
 * `short()` emitted English-only abbreviations in Arabic UI.
 */
object RelativeTime {
    private const val SECONDS_PER_MINUTE: Long = 60L
    private const val SECONDS_PER_HOUR: Long = 3_600L
    private const val SECONDS_PER_DAY: Long = 86_400L
    private const val SECONDS_PER_MONTH: Long = 2_592_000L // 30 days (matches iOS)
    private const val SECONDS_PER_YEAR: Long = 31_536_000L // 365 days (matches iOS)

    private val EN_MONTHS: List<String> =
        listOf(
            "Jan",
            "Feb",
            "Mar",
            "Apr",
            "May",
            "Jun",
            "Jul",
            "Aug",
            "Sep",
            "Oct",
            "Nov",
            "Dec",
        )

    private val AR_MONTHS: List<String> =
        listOf(
            "يناير",
            "فبراير",
            "مارس",
            "أبريل",
            "مايو",
            "يونيو",
            "يوليو",
            "أغسطس",
            "سبتمبر",
            "أكتوبر",
            "نوفمبر",
            "ديسمبر",
        )

    /**
     * Parses an ISO-8601 timestamp string (with or without fractional seconds),
     * returning `null` for blank or malformed input.
     */
    fun parseIso(iso: String): Instant? {
        val trimmed = iso.trim()
        if (trimmed.isEmpty()) return null
        return runCatching { Instant.parse(trimmed) }.getOrNull()
    }

    /**
     * Compact relative label in English or Arabic.
     *
     * English: `now`, `5m`, `20h`, `3d`, `1mo`, `2y`.
     * Arabic: `الآن`, `5 د`, `20 س`, `3 ي`, `1 ش`, `2 سنة`.
     *
     * Returns `""` when [iso] cannot be parsed.
     */
    fun short(
        iso: String,
        now: Instant = Clock.System.now(),
        locale: String = "en",
    ): String {
        val instant = parseIso(iso) ?: return ""
        return short(instant = instant, now = now, locale = locale)
    }

    fun short(
        instant: Instant,
        now: Instant = Clock.System.now(),
        locale: String = "en",
    ): String {
        val seconds = (now - instant).inWholeSeconds
        val isArabic = isArabicLocale(locale)
        return when {
            seconds < SECONDS_PER_MINUTE -> if (isArabic) "الآن" else "now"
            seconds < SECONDS_PER_HOUR -> {
                val n = seconds / SECONDS_PER_MINUTE
                if (isArabic) "$n د" else "${n}m"
            }
            seconds < SECONDS_PER_DAY -> {
                val n = seconds / SECONDS_PER_HOUR
                if (isArabic) "$n س" else "${n}h"
            }
            seconds < SECONDS_PER_MONTH -> {
                val n = seconds / SECONDS_PER_DAY
                if (isArabic) "$n ي" else "${n}d"
            }
            seconds < SECONDS_PER_YEAR -> {
                val n = seconds / SECONDS_PER_MONTH
                if (isArabic) "$n ش" else "${n}mo"
            }
            else -> {
                val n = seconds / SECONDS_PER_YEAR
                if (isArabic) "$n سنة" else "${n}y"
            }
        }
    }

    /**
     * Full relative label with English singular/plural forms and Arabic plural
     * rules (`0`, `1`, `2`, `3–10`, `11–99`, `100+`).
     *
     * English: `just now`, `1 minute ago`, `5 minutes ago`, `2 hours ago`, ...
     * Arabic: `الآن`, `منذ دقيقة`, `منذ دقيقتين`, `منذ 5 دقائق`, `منذ 15 دقيقة`, ...
     *
     * Returns `""` when [iso] cannot be parsed.
     */
    fun full(
        iso: String,
        now: Instant = Clock.System.now(),
        locale: String = "en",
    ): String {
        val instant = parseIso(iso) ?: return ""
        return full(instant = instant, now = now, locale = locale)
    }

    fun full(
        instant: Instant,
        now: Instant = Clock.System.now(),
        locale: String = "en",
    ): String {
        val seconds = (now - instant).inWholeSeconds
        val isArabic = isArabicLocale(locale)
        return when {
            seconds < SECONDS_PER_MINUTE -> if (isArabic) "الآن" else "just now"
            seconds < SECONDS_PER_HOUR -> {
                val n = seconds / SECONDS_PER_MINUTE
                if (isArabic) {
                    formatArabicAgo(n, "دقيقة", "دقيقتين", "دقائق", "دقيقة")
                } else {
                    formatEnglishAgo(n, "minute", "minutes")
                }
            }
            seconds < SECONDS_PER_DAY -> {
                val n = seconds / SECONDS_PER_HOUR
                if (isArabic) {
                    formatArabicAgo(n, "ساعة", "ساعتين", "ساعات", "ساعة")
                } else {
                    formatEnglishAgo(n, "hour", "hours")
                }
            }
            seconds < SECONDS_PER_MONTH -> {
                val n = seconds / SECONDS_PER_DAY
                if (isArabic) {
                    formatArabicAgo(n, "يوم", "يومين", "أيام", "يومًا")
                } else {
                    formatEnglishAgo(n, "day", "days")
                }
            }
            seconds < SECONDS_PER_YEAR -> {
                val n = seconds / SECONDS_PER_MONTH
                if (isArabic) {
                    formatArabicAgo(n, "شهر", "شهرين", "أشهر", "شهرًا")
                } else {
                    formatEnglishAgo(n, "month", "months")
                }
            }
            else -> {
                val n = seconds / SECONDS_PER_YEAR
                if (isArabic) {
                    formatArabicAgo(n, "سنة", "سنتين", "سنوات", "سنة")
                } else {
                    formatEnglishAgo(n, "year", "years")
                }
            }
        }
    }

    /**
     * Focused-post absolute timestamp, matching iOS `RelativeTime.full(_:)`
     * X-style layout: `"3:42 PM · Jun 18, 2026"` (EN) or `"3:42 م · 18 يونيو 2026"` (AR).
     */
    fun timestamp(
        iso: String,
        locale: String = "en",
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): String {
        val instant = parseIso(iso) ?: return ""
        return timestamp(instant = instant, locale = locale, timeZone = timeZone)
    }

    fun timestamp(
        instant: Instant,
        locale: String = "en",
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): String {
        val local = instant.toLocalDateTime(timeZone)
        val hour24 = local.hour
        val hour12 =
            when {
                hour24 == 0 -> 12
                hour24 > 12 -> hour24 - 12
                else -> hour24
            }
        val isPm = hour24 >= 12
        val minuteStr = local.minute.toString().padStart(2, '0')
        val monthIdx = local.month.ordinal

        return if (isArabicLocale(locale)) {
            val meridiem = if (isPm) "م" else "ص"
            "$hour12:$minuteStr $meridiem · ${local.day} ${AR_MONTHS[monthIdx]} ${local.year}"
        } else {
            val meridiem = if (isPm) "PM" else "AM"
            "$hour12:$minuteStr $meridiem · ${EN_MONTHS[monthIdx]} ${local.day}, ${local.year}"
        }
    }

    private fun isArabicLocale(locale: String): Boolean =
        locale.trim().lowercase().startsWith("ar")

    private fun formatEnglishAgo(
        count: Long,
        singular: String,
        plural: String,
    ): String = if (count == 1L) "1 $singular ago" else "$count $plural ago"

    private fun formatArabicAgo(
        count: Long,
        singular: String,
        dual: String,
        few: String,
        many: String,
    ): String {
        val mod100 = count % 100L
        return when {
            count == 0L -> "الآن"
            count == 1L -> "منذ $singular"
            count == 2L -> "منذ $dual"
            mod100 in 3L..10L -> "منذ $count $few"
            mod100 in 11L..99L -> "منذ $count $many"
            else -> "منذ $count $singular"
        }
    }
}
