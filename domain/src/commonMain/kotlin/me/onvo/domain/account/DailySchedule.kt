package me.onvo.domain.account

/** A daily window. The server keeps the times in UTC. */
data class DailySchedule(
    val id: String,
    val kind: Kind,
    val start: ClockTime,
    val end: ClockTime,
) {
    enum class Kind(
        val wire: String,
    ) {
        /** No push messages. */
        Quiet("quiet_hours"),

        /** New questions go to the archive. */
        Archive("auto_archive"),
        ;

        companion object {
            fun of(wire: String?): Kind? = entries.firstOrNull { it.wire == wire }
        }
    }

    /** On the clock of this device. */
    fun local(offsetMinutes: Int): ClockHours = ClockHours(start.local(offsetMinutes), end.local(offsetMinutes))
}

/** Start and end on one clock. The window runs into the next day when the end is earlier. */
data class ClockHours(
    val start: ClockTime,
    val end: ClockTime,
) {
    val endsNextDay: Boolean get() = end < start

    enum class Problem { Same, Duplicate }

    /** The server takes both, so the app has to look. */
    fun problem(others: Collection<ClockHours>): Problem? = when {
        start == end -> Problem.Same
        this in others -> Problem.Duplicate
        else -> null
    }

    companion object {
        val Suggested = ClockHours(ClockTime.of(22 * 60), ClockTime.of(7 * 60))
    }
}

/** A time of day in whole minutes after midnight. */
data class ClockTime private constructor(
    val minutes: Int,
) : Comparable<ClockTime> {
    val hour: Int get() = minutes / 60
    val minute: Int get() = minutes % 60

    /** "HH:mm". */
    val wire: String get() = "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"

    /** [offsetMinutes] is how far the clock is east of UTC. India is 330. */
    fun local(offsetMinutes: Int): ClockTime = of(minutes + offsetMinutes)

    fun utc(offsetMinutes: Int): ClockTime = of(minutes - offsetMinutes)

    override fun compareTo(other: ClockTime): Int = minutes.compareTo(other.minutes)

    companion object {
        private const val DAY = 24 * 60

        fun of(minutes: Int): ClockTime = ClockTime(minutes.mod(DAY))

        /** "HH:mm", with or without seconds. */
        fun parse(wire: String?): ClockTime? {
            val parts = wire.orEmpty().split(':').map { it.toIntOrNull() ?: return null }
            if (parts.size < 2 || parts[0] !in 0..23 || parts[1] !in 0..59) return null
            return of(parts[0] * 60 + parts[1])
        }
    }
}
