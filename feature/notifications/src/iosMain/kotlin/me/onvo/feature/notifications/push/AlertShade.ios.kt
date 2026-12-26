package me.onvo.feature.notifications.push

import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationState
import platform.UserNotifications.UNUserNotificationCenter

internal actual fun createAlertShade(): AlertShade =
    object : AlertShade {
        override fun prepare() = Unit

        override suspend fun show(plan: AlertPlan) = Unit

        override fun answered(
            tag: String,
            text: String?,
            isSent: Boolean,
        ) = Unit

        override fun shown(): Map<String, String?> = emptyMap()

        override fun cancel(tags: Collection<String>) {
            if (tags.isNotEmpty()) {
                UNUserNotificationCenter.currentNotificationCenter().removeDeliveredNotificationsWithIdentifiers(tags.toList())
            }
        }

        override fun clear() {
            UNUserNotificationCenter.currentNotificationCenter().removeAllDeliveredNotifications()
        }
    }

internal actual fun isAppInFront(): Boolean =
    UIApplication.sharedApplication.applicationState == UIApplicationState.UIApplicationStateActive
