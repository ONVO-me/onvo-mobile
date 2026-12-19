package me.onvo.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.onvo.ui.theme.OnvoColor

/**
 * Non-interactive iOS overlay positioned over Nativra's 5-item `UITabBar` to render:
 * - Red numeric badges on Inbox (slot 2) and Notifications (slot 3)
 * - Full-color 28 pt circular avatar on Profile (slot 4)
 */
@Composable
actual fun PlatformTabBarOverlay(
    inboxBadge: Int,
    notificationBadge: Int,
    avatarUrl: String?,
    profileSelected: Boolean,
    profileContentDescription: String?,
    modifier: Modifier,
) {
    Row(
        modifier = modifier.fillMaxSize().navigationBarsPadding(),
        verticalAlignment = Alignment.Top,
    ) {
        // Slot 0: Timeline
        Box(modifier = Modifier.weight(1f))
        // Slot 1: Discover
        Box(modifier = Modifier.weight(1f))
        // Slot 2: Inbox badge
        Box(
            modifier = Modifier.weight(1f).padding(top = 2.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            if (inboxBadge > 0) {
                IosTabBadgePill(
                    count = inboxBadge,
                    modifier = Modifier.offset(x = 14.dp),
                )
            }
        }
        // Slot 3: Notifications badge
        Box(
            modifier = Modifier.weight(1f).padding(top = 2.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            if (notificationBadge > 0) {
                IosTabBadgePill(
                    count = notificationBadge,
                    modifier = Modifier.offset(x = 14.dp),
                )
            }
        }
        // Slot 4: Profile 28 pt circular avatar
        Box(
            modifier = Modifier.weight(1f).padding(top = 4.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            if (!avatarUrl.isNullOrBlank()) {
                ProfileTabAvatar(
                    avatarUrl = avatarUrl,
                    contentDescription = profileContentDescription,
                    selected = profileSelected,
                )
            }
        }
    }
}

@Composable
private fun IosTabBadgePill(
    count: Int,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .defaultMinSize(minWidth = 18.dp, minHeight = 18.dp)
                .clip(CircleShape)
                .background(OnvoColor.red)
                .padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = formatBadgeCount(count),
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}
