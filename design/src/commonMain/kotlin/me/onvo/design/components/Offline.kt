package me.onvo.design.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

/** Whether the phone has any network at all. The app shell sets it. It says nothing about ONVO's servers. */
val LocalIsOnline = compositionLocalOf { true }

/**
 * A thin note at the top of a page that is showing saved content. It appears and goes away with
 * the connection and takes no room while the phone is online. [text] is what the page is showing.
 */
@Composable
fun OfflineBanner(
    modifier: Modifier = Modifier,
    text: String = tr("ui.offline.banner"),
) {
    val motion = OnvoTheme.motion
    AnimatedVisibility(!LocalIsOnline.current, modifier, motion.unfold, motion.fold) { OfflineNote(text) }
}

/** The look of [OfflineBanner], without the condition. */
@Composable
fun OfflineNote(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = OnvoTheme.colors
    Row(
        modifier
            .padding(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.xs)
            .fillMaxWidth()
            .clip(OnvoShape.lg)
            .background(colors.fill)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        Arrangement.spacedBy(OnvoSpacing.sm, Alignment.CenterHorizontally),
        Alignment.CenterVertically,
    ) {
        Icon(OnvoIcon.Offline, null, size = 18.dp.besideText(), tint = colors.textSecondary)
        Text(text, Modifier.weight(1f, fill = false), style = OnvoTheme.type.meta, color = colors.textSecondary)
    }
}
