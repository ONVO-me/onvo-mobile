package me.onvo.design.text

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.delay
import me.onvo.core.format.OnvoFormat
import me.onvo.core.format.RelativeTime
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoTheme

/**
 * How long ago something was: 45s, 12m, 3h, 6d, then the day. It counts on by itself while it is
 * on the screen. TalkBack reads "3 hours ago".
 */
@Composable
fun RelativeTimeText(
    time: Instant,
    modifier: Modifier = Modifier,
    style: TextStyle = OnvoTheme.type.meta,
    color: Color = OnvoTheme.colors.textSecondary,
    clock: Clock = Clock.System,
) {
    val language = LocalLanguage.current
    val now by rememberNow(time, clock)
    val spoken = remember(time, now, language) { OnvoFormat.spoken(time, now, language) }
    Text(
        OnvoFormat.relative(time, now, language),
        modifier.clearAndSetSemantics { contentDescription = spoken },
        style = style,
        color = color,
        maxLines = 1,
        softWrap = false,
    )
}

/** For a time as the server sends it. Draws nothing when it is missing. */
@Composable
fun RelativeTimeText(
    time: String?,
    modifier: Modifier = Modifier,
    style: TextStyle = OnvoTheme.type.meta,
    color: Color = OnvoTheme.colors.textSecondary,
    clock: Clock = Clock.System,
) {
    val instant = remember(time) { RelativeTime.parse(time) } ?: return
    RelativeTimeText(instant, modifier, style, color, clock)
}

/** The age as text that keeps itself up to date, for a line with other words in it. */
@Composable
fun relativeTime(
    time: Instant,
    clock: Clock = Clock.System,
): String {
    val now by rememberNow(time, clock)
    return OnvoFormat.relative(time, now, LocalLanguage.current)
}

/** Moves exactly when the age of [time] reads differently, and never for a time that shows its day. */
@Composable
private fun rememberNow(
    time: Instant,
    clock: Clock,
) = produceState(clock.now(), time, clock) {
    while (true) {
        val now = clock.now()
        value = now
        val change = OnvoFormat.relativeChangesIn(time, now) ?: break
        // A phone that slept does not count the time, so it is asked again soon after it wakes up.
        delay(change.coerceAtMost(1.minutes))
    }
}

/** 999, 1K, 1.2K, 2M. */
@Composable
@ReadOnlyComposable
fun formatCount(value: Long): String = OnvoFormat.compact(value)

@Composable
@ReadOnlyComposable
fun formatCount(value: Int): String = OnvoFormat.compact(value)

/** 9:08 PM or 21:08, as the phone is set. */
@Composable
fun formatTime(time: Instant): String = OnvoFormat.time(time, uses24HourClock(), LocalLanguage.current)

/** Dec 24, 2026 at 9:08 PM. */
@Composable
fun formatDateTime(time: Instant): String = OnvoFormat.dateTime(time, uses24HourClock(), LocalLanguage.current)

/** Dec 24, 2026. */
@Composable
@ReadOnlyComposable
fun formatDate(time: Instant): String = OnvoFormat.date(time, LocalLanguage.current)

/** Whether the phone shows 21:08 and not 9:08 PM. */
@Composable
expect fun uses24HourClock(): Boolean
