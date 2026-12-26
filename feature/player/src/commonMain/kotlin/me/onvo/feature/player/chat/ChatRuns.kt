package me.onvo.feature.player.chat

import kotlin.time.Instant
import me.onvo.core.format.OnvoFormat

/** How a message is drawn among its neighbours. */
data class ChatRow(
    val entry: ChatEntry,
    /** The first message of a run carries the name, the last one the time. */
    val startsRun: Boolean,
    val endsRun: Boolean,
    /** Set when the day changed since the message before. */
    val day: Day? = null,
) {
    val id: String get() = entry.id

    sealed interface Day {
        data object Today : Day

        data object Yesterday : Day

        data class Earlier(
            val time: Instant,
        ) : Day
    }
}

/**
 * Messages of one person that follow each other within five minutes on the same day form a run,
 * as everywhere in ONVO.
 */
object ChatRuns {
    private const val INTERVAL_MILLIS = 5 * 60 * 1000L

    /** @param zone the zone of the device when null. */
    fun rows(
        entries: List<ChatEntry>,
        nowMillis: Long,
        zone: String? = null,
    ): List<ChatRow> {
        val rows = mutableListOf<ChatRow>()
        for (entry in entries) {
            val previous = rows.lastOrNull()?.entry
            if (previous == null) {
                rows += ChatRow(entry, startsRun = true, endsRun = true)
                continue
            }
            val time = Instant.fromEpochMilliseconds(entry.sentAtMillis)
            val isSameDay = OnvoFormat.isSameDay(Instant.fromEpochMilliseconds(previous.sentAtMillis), time, zone)
            val continues =
                isSameDay &&
                    previous.message.from == entry.message.from &&
                    entry.sentAtMillis - previous.sentAtMillis in 0 until INTERVAL_MILLIS
            if (continues) rows[rows.lastIndex] = rows.last().copy(endsRun = false)
            val day = if (isSameDay) null else day(time, Instant.fromEpochMilliseconds(nowMillis), zone)
            rows += ChatRow(entry, startsRun = !continues, endsRun = true, day = day)
        }
        return rows
    }

    private fun day(
        time: Instant,
        now: Instant,
        zone: String?,
    ): ChatRow.Day = when (OnvoFormat.daysAgo(time, now, zone)) {
        0 -> ChatRow.Day.Today
        1 -> ChatRow.Day.Yesterday
        else -> ChatRow.Day.Earlier(time)
    }
}
