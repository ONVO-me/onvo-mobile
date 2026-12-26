package me.onvo.feature.player.notices

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import kotlin.time.Clock
import kotlinx.coroutines.delay
import me.onvo.core.format.OnvoFormat
import me.onvo.design.text.tabular
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.player.ui.Countdown
import me.onvo.feature.player.ui.PlayerText

/** The clock of the player's screens, in UTC milliseconds. Pictures stop it. */
val LocalNow = staticCompositionLocalOf<() -> Long> { { Clock.System.now().toEpochMilliseconds() } }

/** Changes every second, on the second. */
@Composable
internal fun rememberNow(): Long {
    val clock = LocalNow.current
    var now by remember { mutableLongStateOf(clock()) }
    LaunchedEffect(clock) {
        while (true) {
            now = clock()
            delay(1000 - now.mod(1000L))
        }
    }
    return now
}

/**
 * `m:ss` until a moment. TalkBack hears it when it matters and not every second.
 *
 * @param limit the last seconds a release gives, however far away its time is.
 * @param format seconds alone, for the short countdowns that are part of a sentence.
 */
@Composable
internal fun CountdownText(
    deadline: Long,
    modifier: Modifier = Modifier,
    style: TextStyle = OnvoTheme.type.meta,
    color: Color = OnvoTheme.colors.accent,
    limit: Int = Int.MAX_VALUE,
    format: (Int) -> String = { OnvoFormat.leftToRight(Countdown.text(it)) },
) {
    val seconds = Countdown.seconds(deadline, rememberNow()).coerceAtMost(limit)
    // The last moment that was worth saying. A live region only speaks when its words change.
    val spoken = remember(deadline) { mutableLongStateOf(seconds.toLong()) }
    if (Countdown.isSpoken(seconds)) spoken.longValue = seconds.toLong()
    val words = PlayerText.timeLeft(spoken.longValue.toInt())
    Text(
        format(seconds),
        modifier.clearAndSetSemantics {
            contentDescription = words
            liveRegion = LiveRegionMode.Polite
        },
        color = color,
        style = style.tabular(),
    )
}

/** A sentence that ends in a running time. */
@Composable
internal fun CountedLine(
    text: String,
    deadline: Long,
    modifier: Modifier = Modifier,
    style: TextStyle = OnvoTheme.type.meta,
    color: Color = Color.Unspecified,
) = Row(modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
    Text(text, Modifier.weight(1f, fill = false), color = color, style = style)
    CountdownText(deadline, style = style)
}
