package me.onvo.ui.navigation

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nativra.ui.ExperimentalNativraUiApi
import io.github.nativra.ui.navigation.AdaptiveNavigationBar
import io.github.nativra.ui.navigation.UIKitTabBarConfiguration
import io.github.nativra.ui.navigation.UIKitUITabBarItem
import io.github.nativra.ui.uikit.UIKitImage
import me.onvo.ui.common.tr
import me.onvo.ui.image.OnvoAsyncImage
import me.onvo.ui.theme.OnvoColor
import me.onvo.ui.theme.OnvoFont

/**
 * The 5 canonical iOS signed-in tabs (`apps/ios/Sources/Features/Shell/AppShell.swift`):
 * Timeline · Discover · Inbox · Notifications · Profile.
 */
enum class OnvoTab(
    val route: OnvoRoute,
) {
    Timeline(me.onvo.ui.navigation.Timeline),
    Discover(me.onvo.ui.navigation.Discover),
    Inbox(me.onvo.ui.navigation.Inbox),
    Notifications(me.onvo.ui.navigation.Notifications),
    Profile(ProfileTab),
}

/**
 * Native 5-tab bar backed by Nativra [AdaptiveNavigationBar]:
 * - **iOS**: real UIKit `UITabBar` (Liquid Glass automatically on iOS 26+) + [PlatformTabBarOverlay]
 *   for Inbox/Notifications badge pills and the full-color 28 pt circular Profile avatar.
 * - **Android / Desktop**: Material 3 `NavigationBar` with `BadgedBox` badges and 28 dp circular
 *   Profile avatar.
 */
@OptIn(ExperimentalNativraUiApi::class)
@Composable
fun OnvoBottomTabBar(
    activeTab: OnvoTab,
    inboxBadge: Int,
    notificationBadge: Int,
    avatarUrl: String?,
    onSelectTab: (OnvoTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val timelineLabel = tr("shell.nav.timeline")
    val discoverLabel = tr("shell.nav.discover")
    val inboxLabel = tr("shell.nav.inbox")
    val notificationsLabel = tr("shell.nav.notifications")
    val profileLabel = tr("shell.nav.profile")
    val hasAvatar = !avatarUrl.isNullOrBlank()

    val iosItems =
        listOf(
            UIKitUITabBarItem(
                title = timelineLabel,
                image = UIKitImage.SystemName("house"),
                selectedImage = UIKitImage.SystemName("house.fill"),
            ),
            UIKitUITabBarItem(
                title = discoverLabel,
                image = UIKitImage.SystemName("safari"),
                selectedImage = UIKitImage.SystemName("safari.fill"),
            ),
            UIKitUITabBarItem(
                title = inboxLabel,
                image = UIKitImage.SystemName("tray"),
                selectedImage = UIKitImage.SystemName("tray.fill"),
            ),
            UIKitUITabBarItem(
                title = notificationsLabel,
                image = UIKitImage.SystemName("bell"),
                selectedImage = UIKitImage.SystemName("bell.fill"),
            ),
            UIKitUITabBarItem(
                title = profileLabel,
                image = if (hasAvatar) null else UIKitImage.SystemName("person.crop.circle"),
                selectedImage = if (hasAvatar) null else UIKitImage.SystemName("person.crop.circle.fill"),
            ),
        )

    Box(modifier = modifier.fillMaxWidth()) {
        AdaptiveNavigationBar(
            containerColor = OnvoColor.systemBackground,
            contentColor = OnvoColor.label,
            iosItems = iosItems,
            iosSelectedIndex = OnvoTab.entries.indexOf(activeTab),
            iosOnItemSelected = { index ->
                OnvoTab.entries.getOrNull(index)?.let(onSelectTab)
            },
            iosConfiguration =
                UIKitTabBarConfiguration(
                    selectedItemColor = OnvoColor.label,
                    isTranslucent = true,
                ),
        ) {
            OnvoTab.entries.forEach { tab ->
                val selected = tab == activeTab
                val label =
                    when (tab) {
                        OnvoTab.Timeline -> timelineLabel
                        OnvoTab.Discover -> discoverLabel
                        OnvoTab.Inbox -> inboxLabel
                        OnvoTab.Notifications -> notificationsLabel
                        OnvoTab.Profile -> profileLabel
                    }
                val badgeCount =
                    when (tab) {
                        OnvoTab.Inbox -> inboxBadge
                        OnvoTab.Notifications -> notificationBadge
                        else -> 0
                    }

                NavigationBarItem(
                    selected = selected,
                    onClick = { onSelectTab(tab) },
                    colors =
                        NavigationBarItemDefaults.colors(
                            selectedIconColor = OnvoColor.label,
                            selectedTextColor = OnvoColor.label,
                            unselectedIconColor = OnvoColor.secondaryLabel,
                            unselectedTextColor = OnvoColor.secondaryLabel,
                            indicatorColor = Color.Transparent,
                        ),
                    label = {
                        Text(
                            text = label,
                            style = OnvoFont.caption2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    icon = {
                        val iconContent: @Composable () -> Unit = {
                            if (tab == OnvoTab.Profile && hasAvatar) {
                                ProfileTabAvatar(
                                    avatarUrl = avatarUrl,
                                    contentDescription = label,
                                    selected = selected,
                                )
                            } else {
                                val vector =
                                    when (tab) {
                                        OnvoTab.Timeline ->
                                            if (selected) Icons.Rounded.Home else Icons.Outlined.Home
                                        OnvoTab.Discover ->
                                            if (selected) Icons.Rounded.Explore else Icons.Outlined.Explore
                                        OnvoTab.Inbox ->
                                            if (selected) Icons.Rounded.Inbox else Icons.Outlined.Inbox
                                        OnvoTab.Notifications ->
                                            if (selected) Icons.Rounded.Notifications else Icons.Outlined.Notifications
                                        OnvoTab.Profile ->
                                            if (selected) Icons.Rounded.AccountCircle else Icons.Outlined.AccountCircle
                                    }
                                Icon(
                                    imageVector = vector,
                                    contentDescription = label,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }

                        if (badgeCount > 0) {
                            BadgedBox(
                                badge = {
                                    Badge(
                                        containerColor = OnvoColor.red,
                                        contentColor = Color.White,
                                    ) {
                                        Text(formatBadgeCount(badgeCount))
                                    }
                                },
                            ) {
                                iconContent()
                            }
                        } else {
                            iconContent()
                        }
                    },
                )
            }
        }

        PlatformTabBarOverlay(
            inboxBadge = inboxBadge,
            notificationBadge = notificationBadge,
            avatarUrl = avatarUrl,
            profileSelected = activeTab == OnvoTab.Profile,
            profileContentDescription = profileLabel,
            modifier = Modifier.matchParentSize(),
        )
    }
}

@Composable
internal fun ProfileTabAvatar(
    avatarUrl: String?,
    contentDescription: String?,
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    val ringModifier =
        if (selected) {
            Modifier.border(width = 1.5.dp, color = OnvoColor.label, shape = CircleShape)
        } else {
            Modifier
        }
    OnvoAsyncImage(
        url = avatarUrl,
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        modifier =
            modifier
                .size(28.dp)
                .clip(CircleShape)
                .then(ringModifier),
    )
}

internal fun formatBadgeCount(count: Int): String = if (count > 99) "99+" else count.toString()
