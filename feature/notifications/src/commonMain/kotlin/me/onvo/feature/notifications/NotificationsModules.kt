package me.onvo.feature.notifications

import com.russhwolf.settings.Settings
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import me.onvo.domain.games.GameAddress
import me.onvo.domain.notifications.SystemAlerts
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.play.PlayStage
import me.onvo.feature.notifications.list.Marker
import me.onvo.feature.notifications.list.NoticeSurroundings
import me.onvo.feature.notifications.list.NotificationsViewModel
import me.onvo.feature.notifications.list.PushPrompts
import me.onvo.feature.notifications.push.AlertAnswers
import me.onvo.feature.notifications.push.AlertCenter
import me.onvo.feature.notifications.push.AlertShade
import me.onvo.feature.notifications.push.AlertWriter
import me.onvo.feature.notifications.push.PushHolder
import me.onvo.feature.notifications.push.PushLookup
import me.onvo.feature.notifications.push.PushReceiver
import me.onvo.feature.notifications.push.PushRegistration
import me.onvo.feature.notifications.push.createAlertShade
import me.onvo.feature.notifications.push.isAppInFront
import me.onvo.feature.notifications.requests.FollowRequests
import me.onvo.feature.notifications.requests.FollowRequestsViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.core.scope.Scope
import org.koin.dsl.bind
import org.koin.dsl.module

/** The two screens. */
internal val notificationsModule =
    module {
        single { LateChanges(appScope()) }
        single { PushPrompts(permission = get(), hiddenUntil = StoredMarker("alerts.push.hiddenUntil")) }
        factory { NoticeSurroundings(get(), get(), get(), get(), get(), get()) }
        viewModel {
            NotificationsViewModel(
                notices = get(),
                around = get(),
                late = get(),
                prompts = get(),
                requestsOf = { scope -> followRequests(scope) },
            )
        }
        viewModel { FollowRequestsViewModel(session = get(), requestsOf = { scope -> followRequests(scope) }) }
    }

/** What the system shows of this app. It works without a screen, because a push can start the process. */
internal val alertsModule =
    module {
        single<AlertShade> { createAlertShade() }
        single {
            val play = get<PlayCenter>()
            AlertCenter(shade = get(), presence = get()) { !isAppInFront() || play.stage.value == PlayStage.FullScreen }
        } bind SystemAlerts::class
        single { PushLookup(chats = get(), questions = get(), people = get(), main = Dispatchers.Main.immediate) }
        single { AlertWriter(GameAddress.SITE) { Clock.System.now().toEpochMilliseconds() } }
        single { PushReceiver(session = get(), badges = get(), center = get(), lookup = get(), writer = get(), shade = get()) }
        single { AlertAnswers(session = get(), chats = get(), shade = get()) }
        single {
            PushRegistration(
                session = get(),
                tokens = get(),
                devices = get(),
                live = get(),
                chats = get(),
                center = get(),
                shade = get(),
                holder = StoredPushHolder(),
                scope = appScope(),
            )
        }
    }

/** The lists of the repositories live on the main thread. */
private fun appScope() = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

private fun Scope.followRequests(scope: CoroutineScope) =
    FollowRequests(follows = get(), live = get(), badges = get(), late = get(), scope = scope)

private class StoredMarker(
    private val name: String,
) : Marker {
    private val store by lazy { Settings() }

    override fun get(): Long = store.getLong(name, 0)

    override fun set(value: Long) = store.putLong(name, value)
}

private class StoredPushHolder : PushHolder {
    private val store by lazy { Settings() }

    override var account: String?
        get() = store.getStringOrNull(KEY)
        set(value) = if (value == null) store.remove(KEY) else store.putString(KEY, value)

    private companion object {
        const val KEY = "push.holder"
    }
}
