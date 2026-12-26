package me.onvo.feature.notifications.list

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import me.onvo.core.paging.PagedState
import me.onvo.domain.account.NotificationPreference
import me.onvo.domain.notifications.AppNotification
import me.onvo.domain.notifications.NotificationFilter
import me.onvo.domain.people.Author
import me.onvo.domain.people.FollowState
import me.onvo.feature.notifications.AlertMessage
import me.onvo.feature.notifications.requests.RequestsState

internal data class NotificationsState(
    val viewer: Viewer = Viewer.Unknown,
    val filter: NotificationFilter = NotificationFilter.All,
    /** The chips that were chosen. Their lists stay as they were left. */
    val pages: ImmutableMap<NotificationFilter, NoticePage> = persistentMapOf(NotificationFilter.All to NoticePage()),
    val requests: RequestsState = RequestsState(),
    val push: PushPrompt = PushPrompt.None,
    /** Something new arrived while the reader was further down. */
    val hasUpdates: Boolean = false,
    /** Somebody pulled the list. */
    val isRefreshing: Boolean = false,
    /** How the viewer stands to new followers, by account ID. Missing while it is not known. */
    val follows: ImmutableMap<String, FollowState> = persistentMapOf(),
    val switches: NoticeSwitches = NoticeSwitches(),
) {
    val page: NoticePage get() = pages[filter] ?: NoticePage()
    val hasUnread: Boolean get() = page.sections.any { section -> section.rows.any { it.state != AppNotification.State.Read } }
}

internal enum class Viewer { Unknown, Guest, Member }

internal data class NoticePage(
    val sections: ImmutableList<NoticeSection> = persistentListOf(),
    val list: PagedState<AppNotification> = PagedState(),
    /** Every loaded row is hidden, and more are on their way. */
    val looksFurther: Boolean = false,
)

/** Whether to ask for push notifications, in the place where their use is plain to see. */
internal enum class PushPrompt {
    None,

    /** The system would still ask. */
    Ask,

    /** Only its settings can help. */
    Settings,
}

/** The switches beside the list on a wide screen, and what they hide. */
internal data class NoticeSwitches(
    val off: Set<NotificationPreference> = emptySet(),
    /** Nothing can be changed on top of settings that are not known. */
    val isLoaded: Boolean = false,
) {
    fun isOn(key: NotificationPreference): Boolean = key !in off

    /** The server looks at a switch only when it writes a row, so older rows are hidden here. */
    fun shows(notice: AppNotification): Boolean = notice.kind.preference?.let(::isOn) ?: true

    companion object {
        val offered =
            listOf(
                NotificationPreference.Replies,
                NotificationPreference.Likes,
                NotificationPreference.Followers,
                NotificationPreference.GameComments,
                NotificationPreference.RoomReady,
            )
    }
}

internal sealed interface NotificationsIntent {
    /** The page is in front of the reader, or no longer. */
    data class Visible(
        val isVisible: Boolean,
    ) : NotificationsIntent

    data class Choose(
        val filter: NotificationFilter,
    ) : NotificationsIntent

    /** Whether the first row of the open list is on screen. */
    data class AtTop(
        val isAtTop: Boolean,
    ) : NotificationsIntent

    data object Refresh : NotificationsIntent

    data object ShowUpdates : NotificationsIntent

    data object Retry : NotificationsIntent

    data class Seen(
        val notice: AppNotification,
    ) : NotificationsIntent

    data object LoadMore : NotificationsIntent

    data class Open(
        val notice: AppNotification,
    ) : NotificationsIntent

    data class MarkRead(
        val notice: AppNotification,
    ) : NotificationsIntent

    data object MarkAllRead : NotificationsIntent

    data class Remove(
        val notice: AppNotification,
    ) : NotificationsIntent

    data class UndoRemove(
        val notice: AppNotification,
    ) : NotificationsIntent

    data class MuteSource(
        val notice: AppNotification,
    ) : NotificationsIntent

    data class Set(
        val key: NotificationPreference,
        val isOn: Boolean,
    ) : NotificationsIntent

    /** Turns a kind off from the menu of a row, and says so. */
    data class TurnOff(
        val key: NotificationPreference,
    ) : NotificationsIntent

    data class Approve(
        val person: Author,
    ) : NotificationsIntent

    data class Decline(
        val person: Author,
    ) : NotificationsIntent

    data class UndoDecline(
        val person: Author,
    ) : NotificationsIntent

    data object AllowPush : NotificationsIntent

    data object HidePush : NotificationsIntent
}

internal sealed interface NotificationsEffect {
    data class Go(
        val target: NoticeTarget,
    ) : NotificationsEffect

    data class Say(
        val message: AlertMessage,
    ) : NotificationsEffect
}
