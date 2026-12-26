package me.onvo.feature.stories.logic

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import me.onvo.core.format.OnvoFormat
import me.onvo.design.theme.LocalLanguage

/** How long a story still runs: "3h", "12m". The last minute counts as a whole one. */
@Composable
@ReadOnlyComposable
internal fun timeLeft(left: Duration): String {
    val now = Clock.System.now()
    return OnvoFormat.relative(now - left.coerceAtLeast(1.minutes), now, LocalLanguage.current)
}
