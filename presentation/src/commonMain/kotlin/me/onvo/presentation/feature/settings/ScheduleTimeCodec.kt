package me.onvo.presentation.feature.settings

import kotlin.math.abs
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * Wall-clock time of day in 24-hour components (`0..23`, `0..59`).
 */
data class LocalWallTime(
    val hour: Int,
    val minute: Int,
) {
    init {
        require(hour in 0..23) { "hour must be in 0..23, was $hour" }
        require(minute in 0..59) { "minute must be in 0..59, was $minute" }
    }

    val totalMinutes: Int get() = hour * 60 + minute

    fun formatted(): String = ScheduleTimeCodec.formatHhMm(hour, minute)
}

/**
 * Converts daily schedule wall-clock times (`quiet_hours` / `auto_archive`) between the user's
 * local time zone and UTC `HH:mm`.
 *
 * Fixes iOS bug #14: `ScheduleView` hardcoded UTC (`TimeZone(secondsFromGMT: 0)`), forcing users
 * to mentally convert local hours to UTC. The backend (`schedules.service.ts`) stores and checks
 * `starts_at` / `ends_at` against UTC `HH:MM:SS`, so the client converts local → UTC on save and
 * UTC → local on display.
 */
object ScheduleTimeCodec {
    private const val MINUTES_PER_DAY = 24 * 60

    val DefaultStart = LocalWallTime(hour = 22, minute = 0)
    val DefaultEnd = LocalWallTime(hour = 7, minute = 0)

    /**
     * Computes the signed UTC offset in minutes for [zone] at [now] (e.g. `+180` for UTC+03:00,
     * `-300` for UTC-05:00, `+330` for UTC+05:30).
     */
    @OptIn(ExperimentalTime::class)
    fun offsetMinutesAt(
        zone: TimeZone = TimeZone.currentSystemDefault(),
        now: Instant = Clock.System.now(),
    ): Int {
        val utc = now.toLocalDateTime(TimeZone.UTC)
        val local = now.toLocalDateTime(zone)
        val dayDelta = local.date.toEpochDays() - utc.date.toEpochDays()
        return (dayDelta * MINUTES_PER_DAY + (local.hour - utc.hour) * 60L + (local.minute - utc.minute)).toInt()
    }

    /** Converts a user-chosen local wall time into the UTC `"HH:mm"` string the API expects. */
    fun localToUtc(
        local: LocalWallTime,
        offsetMinutes: Int,
    ): String {
        val utcTotal = wrapMinutes(local.totalMinutes - offsetMinutes)
        return formatHhMm(utcTotal / 60, utcTotal % 60)
    }

    /** Parses a server UTC `"HH:mm"` (or `"HH:mm:ss"`) string and shifts it into local wall time. */
    fun utcToLocal(
        utcTime: String,
        offsetMinutes: Int,
    ): LocalWallTime? {
        val parsed = parseHhMm(utcTime) ?: return null
        val localTotal = wrapMinutes(parsed.totalMinutes + offsetMinutes)
        return LocalWallTime(hour = localTotal / 60, minute = localTotal % 60)
    }

    /** Parses `"HH:mm"` or `"HH:mm:ss"` into a [LocalWallTime], returning `null` if malformed. */
    fun parseHhMm(raw: String): LocalWallTime? {
        val trimmed = raw.trim()
        val parts = trimmed.split(":")
        if (parts.size < 2) return null
        val hour = parts[0].toIntOrNull() ?: return null
        val minute = parts[1].toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        return LocalWallTime(hour = hour, minute = minute)
    }

    fun formatHhMm(
        hour: Int,
        minute: Int,
    ): String = "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"

    /** Human-readable offset label for the local time zone hint (e.g. `"UTC+03:00"`, `"UTC-05:00"`, `"UTC"`). */
    fun formatUtcOffset(offsetMinutes: Int): String {
        if (offsetMinutes == 0) return "UTC"
        val sign = if (offsetMinutes > 0) "+" else "-"
        val absMinutes = abs(offsetMinutes)
        val hours = (absMinutes / 60).toString().padStart(2, '0')
        val mins = (absMinutes % 60).toString().padStart(2, '0')
        return "UTC$sign$hours:$mins"
    }

    /**
     * Checks whether adding [start]–[end] (in local time) is valid: start != end, and no existing
     * UTC window already has the same `(startUtc, endUtc)` pair.
     */
    fun canAddWindow(
        start: LocalWallTime,
        end: LocalWallTime,
        existingUtcPairs: List<Pair<String, String>>,
        offsetMinutes: Int,
    ): Boolean {
        if (start == end) return false
        val startUtc = localToUtc(start, offsetMinutes)
        val endUtc = localToUtc(end, offsetMinutes)
        return existingUtcPairs.none { (s, e) -> s.take(5) == startUtc && e.take(5) == endUtc }
    }

    private fun wrapMinutes(minutes: Int): Int {
        val mod = minutes % MINUTES_PER_DAY
        return if (mod < 0) mod + MINUTES_PER_DAY else mod
    }
}
