package me.onvo.core.format

import kotlin.time.Instant

/** A moment on the clock and the calendar of a time zone. Months and days of the month start at 1, Sunday is 0. */
internal class CivilTime(
    val year: Int,
    val month: Int,
    val day: Int,
    val weekday: Int,
    val hour: Int,
    val minute: Int,
) {
    companion object {
        fun of(
            instant: Instant,
            zone: String?,
        ): CivilTime {
            val seconds = instant.epochSeconds
            val local = seconds + zoneOffsetSeconds(seconds, zone)
            val days = local.floorDiv(SECONDS_OF_DAY)
            val time = local.mod(SECONDS_OF_DAY).toInt()
            // The proleptic Gregorian calendar, counted in eras of 400 years that start in March.
            val shifted = days + 719_468
            val era = shifted.floorDiv(146_097L)
            val dayOfEra = shifted.mod(146_097L)
            val yearOfEra = (dayOfEra - dayOfEra / 1460 + dayOfEra / 36_524 - dayOfEra / 146_096) / 365
            val dayOfYear = dayOfEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
            val march = (5 * dayOfYear + 2) / 153
            val month = (if (march < 10) march + 3 else march - 9).toInt()
            return CivilTime(
                year = (yearOfEra + era * 400).toInt() + if (month <= 2) 1 else 0,
                month = month,
                day = (dayOfYear - (153 * march + 2) / 5 + 1).toInt(),
                weekday = (days + 4).mod(7L).toInt(),
                hour = time / 3600,
                minute = time / 60 % 60,
            )
        }

        private const val SECONDS_OF_DAY = 86_400L
    }
}
