package me.onvo.feature.chat.messages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import me.onvo.core.format.OnvoFormat
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.Spinner
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.chats.ChatLine

/** "Today", "Sun, Dec 20". */
@Composable
internal fun ChatLine.Heading.text(): String = when (this) {
    ChatLine.Heading.Today -> tr("inbox.chat.today")
    ChatLine.Heading.Yesterday -> tr("inbox.chat.yesterday")
    is ChatLine.Heading.Weekday -> OnvoFormat.weekday(at, LocalLanguage.current)
    is ChatLine.Heading.Date -> OnvoFormat.date(at, LocalLanguage.current)
}

@Composable
internal fun DayRow(
    heading: ChatLine.Heading,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxWidth().padding(top = OnvoSpacing.xl), contentAlignment = Alignment.Center) {
        Text(
            heading.text(),
            Modifier.semantics { heading() },
            style = OnvoTheme.type.caption.copy(fontWeight = FontWeight.SemiBold),
            color = OnvoTheme.colors.textTertiary,
        )
    }
}

/** Everything below this line is new since the last visit. */
@Composable
internal fun UnreadRow(modifier: Modifier = Modifier) {
    val color = OnvoTheme.colors.ring
    Row(
        modifier.fillMaxWidth().padding(top = OnvoSpacing.lg).semantics(mergeDescendants = true) { heading() },
        horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f).height(1.dp).background(color.copy(alpha = 0.5f)))
        Text(tr("chat.unread"), style = OnvoTheme.type.caption.copy(fontWeight = FontWeight.SemiBold), color = color)
        Box(Modifier.weight(1f).height(1.dp).background(color.copy(alpha = 0.5f)))
    }
}

@Composable
internal fun GapRow(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(vertical = OnvoSpacing.lg), contentAlignment = Alignment.Center) {
        Icon(OnvoIcon.More, null, size = 22.dp, tint = OnvoTheme.colors.textTertiary)
    }
}

/**
 * The upper end of what is loaded.
 *
 * @param step changes with every page, so that a short one asks for the next.
 */
@Composable
internal fun OlderRow(
    hasFailed: Boolean,
    step: Any?,
    onLoad: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxWidth().height(64.dp), contentAlignment = Alignment.Center) {
        if (hasFailed) {
            OnvoButton(tr("dm.retry"), onLoad, icon = OnvoIcon.Refresh, kind = ButtonKind.Secondary, size = ButtonSize.Small)
        } else {
            val load by rememberUpdatedState(onLoad)
            LaunchedEffect(step) {
                // The first layout can touch this row on its way to the newest message.
                delay(150)
                load()
            }
            val label = tr("dm.older")
            Spinner(Modifier.semantics { contentDescription = label }, color = OnvoTheme.colors.textTertiary)
        }
    }
}
