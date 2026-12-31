package me.onvo.composeApp.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import me.onvo.design.controls.CountBadge
import me.onvo.design.controls.GlassTabBar
import me.onvo.design.controls.TabBarState
import me.onvo.design.controls.TabItem
import me.onvo.design.controls.pressScale
import me.onvo.design.glass.glass
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.navigation.AppTab
import me.onvo.navigation.Slot
import me.onvo.navigation.SlotContent

@Composable
private fun tabItems(status: ShellStatus): List<TabItem> = AppTab.entries.map { tab ->
    val title = tr(tab.title)
    when (tab) {
        AppTab.Home -> TabItem(title, OnvoIcon.Home)
        AppTab.Games -> TabItem(title, OnvoIcon.Games, badge = status.buildBadge)
        AppTab.Inbox -> TabItem(title, OnvoIcon.Mail, badge = status.counts.inboxBadge)
        AppTab.Link -> TabItem(title, OnvoIcon.Link)
        AppTab.You ->
            TabItem(
                title = title,
                icon = OnvoIcon.PersonCircle,
                badge = status.counts.notificationBadge,
                avatar =
                    status.me?.takeIf { !it.avatarUrl.isNullOrEmpty() }?.let { me ->
                        { Avatar(me.avatarUrl, me.name, size = AvatarSize) }
                    },
            )
    }
}

/** The floating bar of a phone with the capsule of the running game or song above it. */
@Composable
internal fun ShellTabBar(
    tab: AppTab,
    status: ShellStatus,
    isVisible: Boolean,
    state: TabBarState,
    onSelect: (AppTab) -> Unit,
    capsuleModifier: Modifier,
    modifier: Modifier = Modifier,
) {
    val reduceMotion = LocalReduceMotion.current
    AnimatedVisibility(
        visible = isVisible,
        modifier = modifier,
        enter = if (reduceMotion) fadeIn(OnvoMotion.fade()) else slideInVertically(OnvoMotion.layout()) { it } + fadeIn(OnvoMotion.fade()),
        exit =
            if (reduceMotion) {
                fadeOut(
                    OnvoMotion.fade(),
                )
            } else {
                slideOutVertically(OnvoMotion.layout()) { it } + fadeOut(OnvoMotion.fade())
            },
    ) {
        GlassTabBar(
            items = tabItems(status),
            selected = tab.ordinal,
            onSelect = { onSelect(AppTab.entries[it]) },
            state = state,
            accessory = status.capsule?.let { slot -> { Box(capsuleModifier) { SlotContent(slot) } } },
        )
    }
}

/** The tabs of a wide window: a column of glass at the start of the line. */
@Composable
internal fun ShellRail(
    tab: AppTab,
    status: ShellStatus,
    onSelect: (AppTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            // The shadow of the glass lies on the page.
            .zIndex(1f)
            .fillMaxHeight()
            .background(OnvoTheme.colors.canvas)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start))
            .width(BarSize.rail),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .padding(vertical = OnvoSpacing.sm)
                .glass(shape = RailShape)
                .verticalScroll(rememberScrollState())
                .selectableGroup()
                .padding(OnvoSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xs),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            tabItems(status).forEachIndexed { index, item ->
                RailTab(item, index == tab.ordinal) { onSelect(AppTab.entries[index]) }
            }
        }
    }
}

@Composable
private fun RailTab(
    item: TabItem,
    isOpen: Boolean,
    onClick: () -> Unit,
) {
    val colors = OnvoTheme.colors
    val interactions = remember { MutableInteractionSource() }
    val tint = if (isOpen) colors.accent else colors.text
    Column(
        Modifier
            .pressScale(interactions, 0.94f)
            .clip(RailTabShape)
            .background(if (isOpen) colors.text.copy(alpha = 0.10f) else colors.text.copy(alpha = 0f))
            .selectable(isOpen, interactions, indication = null, role = Role.Tab, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = item.title
                if (item.badge > 0) stateDescription = item.badge.toString()
            }.size(width = 68.dp, height = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(width = 46.dp, height = 30.dp), contentAlignment = Alignment.Center) {
            val avatar = item.avatar
            when {
                item.isAction ->
                    Box(Modifier.fillMaxSize().background(colors.action, OnvoShape.pill), Alignment.Center) {
                        Icon(item.icon, null, isSolid = isOpen, size = 21.dp, tint = colors.onAction)
                    }
                avatar != null -> avatar()
                else -> Icon(item.icon, null, isSolid = isOpen, size = 25.dp, tint = tint)
            }
            CountBadge(item.badge, Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-5).dp))
        }
        Text(item.title, style = OnvoTheme.type.caption, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Beside a rail the capsule of the running game floats at the bottom alone. */
@Composable
internal fun FloatingCapsule(
    status: ShellStatus,
    capsuleModifier: Modifier,
    modifier: Modifier = Modifier,
) {
    val slot = status.capsule
    // What it showed stays while it moves away.
    var last by remember { mutableStateOf<Slot?>(null) }
    if (slot != null) last = slot
    AnimatedVisibility(
        visible = slot != null,
        modifier = modifier,
        enter = slideInVertically(OnvoMotion.layout()) { it } + fadeIn(OnvoMotion.fade()),
        exit = slideOutVertically(OnvoMotion.layout()) { it } + fadeOut(OnvoMotion.fade()),
    ) {
        Box(
            Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .glass(isInteractive = true)
                .heightIn(min = BarSize.capsule),
        ) {
            last?.let { Box(capsuleModifier) { SlotContent(it) } }
        }
    }
}

private val AvatarSize = 27.dp

// The corners of a tab run along those of the rail around it.
private val RailShape = RoundedCornerShape(30.dp)
private val RailTabShape = RoundedCornerShape(30.dp - OnvoSpacing.xs)
