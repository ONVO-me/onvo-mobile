package me.onvo.core.format

import kotlin.math.floor
import kotlin.math.roundToLong
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import me.onvo.core.text.Strings

/**
 * Counts and times as every ONVO client prints them. Both languages use the digits 0 to 9,
 * whatever the region of the device would prefer.
 *
 * [language] is "en" or "ar". `zone` is an IANA name, null means the zone of the device.
 */
object OnvoFormat {
    // Counts

    /** 999, 1K, 1.2K, 12.3K, 2M. */
    fun compact(value: Long): String {
        fun short(
            tenths: Long,
            unit: String,
        ) = decimal(tenths) + unit
        return when {
            value < 1000 -> value.toString()
            // Above that it would read 1000K.
            value < 999_950 -> if (value % 1000 < 100) "${value / 1000}K" else short((value + 50) / 100, "K")
            else -> short((value + 50_000) / 100_000, "M")
        }
    }

    fun compact(value: Int): String = compact(value.toLong())

    /** 1,234,567. */
    fun grouped(value: Long): String {
        val digits = value.toString().removePrefix("-")
        val groups =
            digits
                .reversed()
                .chunked(3)
                .joinToString(",")
                .reversed()
        return if (value < 0) "-$groups" else groups
    }

    fun grouped(value: Int): String = grouped(value.toLong())

    /** 4.7, always with one decimal. */
    fun average(value: Double): String {
        val tenths = tenths(value)
        return "${tenths / 10}.${tenths % 10}"
    }

    /** 640 KB, 12.3 MB. Units of a thousand. */
    fun bytes(
        count: Long,
        language: String = Strings.language.value,
    ): String {
        val (size, en, ar) = byteUnits.firstOrNull { count >= it.first } ?: byteUnits.last()
        return decimal((count.toDouble() / size * 10).roundToLong()) + " " + if (language == "ar") ar else en
    }

    /** 0:07, 3:42, 1:02:09: the length of a song or a recording. */
    fun duration(length: Duration): String {
        val total = length.inWholeSeconds.coerceAtLeast(0)
        val minutes = total / 60 % 60
        val tail = (total % 60).toString().padStart(2, '0')
        return if (total >= 3600) "${total / 3600}:${minutes.toString().padStart(2, '0')}:$tail" else "$minutes:$tail"
    }

    /** Keeps "1–8" and "2 / 7" in this order inside Arabic text. */
    fun leftToRight(text: String): String = "\u2066$text\u2069"

    // Times

    /** 45s, 12m, 3h, 29d, 1mo..11mo, 1y+. Arabic: 45 ث, 12 د, 3 س, 6 ي, 2 ش, 1 سنة. A time ahead counts as now. */
    fun relative(
        time: Instant,
        now: Instant = Clock.System.now(),
        language: String = Strings.language.value,
        zone: String? = null,
    ): String {
        val seconds = (now - time).inWholeSeconds.coerceAtLeast(0)
        val (value, latin, arabic) =
            when {
                seconds < MINUTE -> Triple(seconds, "s", "ث")
                seconds < HOUR -> Triple(seconds / MINUTE, "m", "د")
                seconds < DAY -> Triple(seconds / HOUR, "h", "س")
                seconds < MONTH -> Triple(seconds / DAY, "d", "ي")
                else -> return longAgo(time, now, language, zone)
            }
        return if (language == "ar") "$value $arabic" else "$value$latin"
    }

    private fun longAgo(
        time: Instant,
        now: Instant,
        language: String,
        zone: String?,
    ): String {
        val start = CivilTime.of(time, zone)
        val end = CivilTime.of(now, zone)
        var months = (end.year - start.year) * 12 + (end.month - start.month)
        if (end.day < start.day) months -= 1
        months = months.coerceAtLeast(1)
        return if (months < 12) {
            if (language == "ar") "$months ش" else "${months}mo"
        } else {
            val years = months / 12
            if (language == "ar") "$years سنة" else "${years}y"
        }
    }

    /** How long [relative] keeps its words, or null when it shows months/years. */
    fun relativeChangesIn(
        time: Instant,
        now: Instant,
    ): Duration? {
        val age = now - time
        if (age < Duration.ZERO) return 1.seconds - age
        val seconds = age.inWholeSeconds
        val unit =
            when {
                seconds < MINUTE -> 1
                seconds < HOUR -> MINUTE
                seconds < DAY -> HOUR
                seconds < MONTH -> DAY
                else -> return null
            }
        return ((seconds / unit + 1) * unit).seconds - age
    }

    /** "3 hours ago", for TalkBack. */
    fun spoken(
        time: Instant,
        now: Instant = Clock.System.now(),
        language: String = Strings.language.value,
        zone: String? = null,
    ): String {
        val seconds = (now - time).inWholeSeconds.coerceAtLeast(0)
        val (unit, value) =
            when {
                seconds < MINUTE -> return Strings.text("ui.ago.now", language)
                seconds < HOUR -> "minutes" to seconds / MINUTE
                seconds < DAY -> "hours" to seconds / HOUR
                seconds < WEEK -> "days" to seconds / DAY
                else -> return date(time, language, zone)
            }
        return Strings.plural("ui.ago.$unit", value.toInt(), language)
    }

    /** Dec 24. */
    fun day(
        time: Instant,
        language: String = Strings.language.value,
        zone: String? = null,
    ): String {
        val at = CivilTime.of(time, zone)
        return if (language == "ar") "${at.day} ${arabicMonths[at.month - 1]}" else "${englishMonths[at.month - 1]} ${at.day}"
    }

    /** Thu, Dec 24. */
    fun weekday(
        time: Instant,
        language: String = Strings.language.value,
        zone: String? = null,
    ): String {
        val name = CivilTime.of(time, zone).weekday
        val day = day(time, language, zone)
        return if (language == "ar") "${arabicDays[name]}، $day" else "${englishDays[name]}, $day"
    }

    /** Dec 24, 2026. */
    fun date(
        time: Instant,
        language: String = Strings.language.value,
        zone: String? = null,
    ): String {
        val year = CivilTime.of(time, zone).year
        val day = day(time, language, zone)
        return if (language == "ar") "$day $year" else "$day, $year"
    }

    /** Dec 24 in this year, Dec 24, 2025 in any other. */
    fun shortDate(
        time: Instant,
        now: Instant = Clock.System.now(),
        language: String = Strings.language.value,
        zone: String? = null,
    ): String = if (CivilTime.of(time, zone).year == CivilTime.of(now, zone).year) day(time, language, zone) else date(time, language, zone)

    /** 9:08 PM, or 21:08 when the device shows 24 hours. */
    fun time(
        time: Instant,
        is24Hour: Boolean,
        language: String = Strings.language.value,
        zone: String? = null,
    ): String = CivilTime.of(time, zone).let { clock(it.hour * 60 + it.minute, is24Hour, language) }

    /** The same for a time of the day in minutes since midnight. */
    fun clock(
        minutes: Int,
        is24Hour: Boolean,
        language: String = Strings.language.value,
    ): String {
        val hour = minutes.mod(24 * 60) / 60
        val minute = minutes.mod(60).toString().padStart(2, '0')
        if (is24Hour) return "${hour.toString().padStart(2, '0')}:$minute"
        return "${(hour + 11) % 12 + 1}:$minute " + dayHalf(hour >= 12, language)
    }

    /** AM or PM. */
    fun dayHalf(
        isAfternoon: Boolean,
        language: String = Strings.language.value,
    ): String = if (language == "ar") {
        (if (isAfternoon) "م" else "ص")
    } else if (isAfternoon) {
        "PM"
    } else {
        "AM"
    }

    /** Dec 24, 2026 at 9:08 PM. */
    fun dateTime(
        time: Instant,
        is24Hour: Boolean,
        language: String = Strings.language.value,
        zone: String? = null,
    ): String = date(time, language, zone) + (if (language == "ar") " في " else " at ") + time(time, is24Hour, language, zone)

    /** Whether two moments fall on the same day, for the day marks of a conversation. */
    fun isSameDay(
        first: Instant,
        second: Instant,
        zone: String? = null,
    ): Boolean = dayNumber(first, zone) == dayNumber(second, zone)

    /** Midnights between a moment and now: 0 is today, 1 yesterday. Never below zero. */
    fun daysAgo(
        time: Instant,
        now: Instant = Clock.System.now(),
        zone: String? = null,
    ): Int = (dayNumber(now, zone) - dayNumber(time, zone)).coerceAtLeast(0).toInt()

    private fun dayNumber(
        time: Instant,
        zone: String?,
    ): Long = (time.epochSeconds + zoneOffsetSeconds(time.epochSeconds, zone)).floorDiv(DAY)

    /** Rounds half up like the web client, so that both print the same average. */
    internal fun tenths(value: Double): Long = floor(value.coerceAtLeast(0.0) * 10 + 0.5).toLong()

    private fun decimal(tenths: Long) = if (tenths % 10 == 0L) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"

    private const val MINUTE = 60L
    private const val HOUR = 3600L
    private const val DAY = 86_400L
    private const val WEEK = 604_800L
    private const val MONTH = 30L * DAY

    private val byteUnits = listOf(Triple(1_000_000L, "MB", "م.ب"), Triple(1000L, "KB", "ك.ب"), Triple(1L, "B", "بايت"))
    private val englishMonths = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    private val englishDays = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
    private val arabicMonths =
        listOf("يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر")
    private val arabicDays = listOf("الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت")
}
