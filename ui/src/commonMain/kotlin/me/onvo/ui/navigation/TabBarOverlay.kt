package me.onvo.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Platform overlay rendered above [io.github.nativra.ui.navigation.AdaptiveNavigationBar]:
 * - **iOS**: Nativra 1.0.0's `UIKitUITabBarItem` does not expose `UITabBarItem.badgeValue` and
 *   converts `UIKitImage.Bitmap` with template rendering instead of `AlwaysOriginal`. This overlay
 *   paints crisp iOS red badge pills on Inbox/Notifications and the full-color 28 pt circular avatar
 *   on Profile without consuming touch events (all taps pass straight to `UITabBar`).
 * - **Android / Desktop**: no-op because Material `NavigationBarItem` already renders `BadgedBox`
 *   and [ProfileTabAvatar] directly.
 */
@Composable
expect fun PlatformTabBarOverlay(
    inboxBadge: Int,
    notificationBadge: Int,
    avatarUrl: String?,
    profileSelected: Boolean,
    profileContentDescription: String?,
    modifier: Modifier = Modifier,
)
