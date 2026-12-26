package me.onvo.shared.posts.card

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.delay
import me.onvo.core.format.OnvoFormat
import me.onvo.design.text.tabular
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoTheme

/** How long ago something was posted. It moves on while it is on screen. */
@Composable
fun PostTime(
    time: Instant,
    modifier: Modifier = Modifier,
    color: Color = OnvoTheme.colors.textSecondary,
) {
    if (time == Instant.DISTANT_PAST) return
    val language = LocalLanguage.current
    var now by remember(time) { mutableStateOf(Clock.System.now()) }
    LaunchedEffect(time) {
        while (true) {
            // A number that changes every second would only be restless.
            delay((OnvoFormat.relativeChangesIn(time, now) ?: break).coerceAtLeast(15.seconds))
            now = Clock.System.now()
        }
    }
    val spoken = OnvoFormat.spoken(time, now, language)
    Text(
        text = OnvoFormat.relative(time, now, language),
        modifier = modifier.semantics { contentDescription = spoken },
        style = OnvoTheme.type.meta.tabular(),
        color = color,
        maxLines = 1,
        softWrap = false,
    )
}
