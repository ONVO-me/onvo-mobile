package me.onvo.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
actual fun PlatformTabBarOverlay(
    inboxBadge: Int,
    notificationBadge: Int,
    avatarUrl: String?,
    profileSelected: Boolean,
    profileContentDescription: String?,
    modifier: Modifier,
) {
    // Material NavigationBarItem renders BadgedBox and ProfileTabAvatar directly on Android.
}
