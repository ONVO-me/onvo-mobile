package me.onvo.composeApp.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.navigation.Slot
import me.onvo.navigation.SlotContent

/**
 * What the app has to say stands above the tabs, not over them, so it can not cover a title.
 * Without a notice the pages reach up to the edge of the screen.
 */
@Composable
internal fun NoticeColumn(
    isOnline: Boolean,
    modifier: Modifier = Modifier,
    pages: @Composable () -> Unit,
) {
    val statusBar = WindowInsets.statusBars
    var hasNotice by remember { mutableStateOf(false) }
    Layout(
        modifier = modifier.background(OnvoTheme.colors.canvas),
        content = {
            Column {
                OfflineNotice(!isOnline)
                SlotContent(Slot.AccountNotice)
                SlotContent(Slot.Outbox)
            }
            Box(if (hasNotice) Modifier.consumeWindowInsets(statusBar) else Modifier) { pages() }
        },
    ) { (notices, page), constraints ->
        val notice = notices.measure(constraints.copy(minHeight = 0))
        // Grows with the notice, so that the pages do not jump by the height of the status bar.
        val inset = minOf(statusBar.getTop(this), notice.height)
        val top = if (notice.height == 0) 0 else inset + notice.height
        if (hasNotice != notice.height > 0) hasNotice = notice.height > 0
        val content = page.measure(constraints.copy(minHeight = 0, maxHeight = constraints.maxHeight - top))
        layout(constraints.maxWidth, constraints.maxHeight) {
            notice.place(0, inset)
            content.place(0, top)
        }
    }
}

@Composable
private fun OfflineNotice(isVisible: Boolean) {
    AnimatedVisibility(
        visible = isVisible,
        enter = expandVertically(OnvoMotion.layout()) + fadeIn(OnvoMotion.fade()),
        exit = shrinkVertically(OnvoMotion.layout()) + fadeOut(OnvoMotion.fade()),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .semantics { liveRegion = LiveRegionMode.Polite }
                .padding(horizontal = OnvoSpacing.page, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(OnvoIcon.Offline, null, size = 16.dp, tint = OnvoTheme.colors.textSecondary)
            Text(tr("ui.offline.banner"), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
        }
    }
}
