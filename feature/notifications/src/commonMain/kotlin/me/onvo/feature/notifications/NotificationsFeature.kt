package me.onvo.feature.notifications

import androidx.navigation3.runtime.EntryProviderScope
import me.onvo.feature.notifications.list.NotificationsRoot
import me.onvo.feature.notifications.push.PushRegistration
import me.onvo.feature.notifications.requests.FollowRequestsRoot
import me.onvo.navigation.Feature
import me.onvo.navigation.Route
import org.koin.core.Koin

/** The list of notifications, requests to follow, and everything the system shows of this app. */
object NotificationsFeature : Feature {
    override val modules = listOf(notificationsModule, alertsModule)

    /**
     * Gives this device to its login and keeps the notification list of the system up to date.
     * For the start of the process, because a push can start it without a screen.
     */
    fun start(koin: Koin) = koin.get<PushRegistration>().start()

    override fun EntryProviderScope<Route>.screens() {
        entry<Route.Notifications> { NotificationsRoot() }
        entry<Route.FollowRequests> { FollowRequestsRoot() }
    }
}
