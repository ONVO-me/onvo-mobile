package me.onvo.core.format

import kotlin.time.Clock
import kotlin.time.Instant
import me.onvo.core.text.Strings

/** Times as the server sends them: ISO 8601 text. */
object RelativeTime {
    /** Null for an empty or broken value. */
    fun parse(text: String?): Instant? = if (text.isNullOrBlank()) null else Instant.parseOrNull(text.trim())

    /** The full time of an opened post: "3:42 PM · Jun 18, 2026". */
    fun full(
        time: Instant,
        is24Hour: Boolean,
        language: String = Strings.language.value,
        zone: String? = null,
    ): String = OnvoFormat.time(time, is24Hour, language, zone) + " · " + OnvoFormat.date(time, language, zone)

    /** The age of a server time, or an empty text when there is none. */
    fun short(
        text: String?,
        now: Instant = Clock.System.now(),
        language: String = Strings.language.value,
    ): String = parse(text)?.let { OnvoFormat.relative(it, now, language) }.orEmpty()
}
