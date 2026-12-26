package me.onvo.feature.notifications.list

import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import me.onvo.core.format.OnvoFormat
import me.onvo.design.icons.OnvoIcon
import me.onvo.domain.account.NotificationPreference
import me.onvo.domain.notifications.AppNotification
import me.onvo.domain.notifications.AppNotification.Kind
import me.onvo.domain.notifications.NotificationFilter
import me.onvo.navigation.AppLink
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet

/** The switch that ends this kind. Reposts have none. */
internal val Kind.preference: NotificationPreference?
    get() =
        when (this) {
            Kind.Question -> NotificationPreference.Messages
            Kind.Reply, Kind.Answer -> NotificationPreference.Replies
            Kind.Like -> NotificationPreference.Likes
            Kind.Follow -> NotificationPreference.Followers
            Kind.Repost -> null
            Kind.StoryLike -> NotificationPreference.StoryLikes
            Kind.StoryView -> NotificationPreference.StoryViews
            Kind.StoryComment -> NotificationPreference.StoryComments
            Kind.GameComment -> NotificationPreference.GameComments
            Kind.RoomReady -> NotificationPreference.RoomReady
        }

/** The words after the names. */
internal val Kind.words: String
    get() =
        when (this) {
            Kind.Question -> "notif.question"
            Kind.Reply -> "notif.reply"
            Kind.Answer -> "alerts.text.answer"
            Kind.Like -> "notif.like"
            Kind.Follow -> "notif.follow"
            Kind.Repost -> "notif.repost"
            Kind.StoryLike -> "notif.story_like"
            Kind.StoryView -> "notif.story_view"
            Kind.StoryComment -> "notif.story_comment"
            Kind.GameComment -> "alerts.text.gameComment"
            Kind.RoomReady -> "alerts.text.roomReady"
        }

internal val Kind.icon: OnvoIcon
    get() =
        when (this) {
            Kind.Question -> OnvoIcon.Help
            Kind.Reply, Kind.Answer -> OnvoIcon.Reply
            Kind.Like, Kind.StoryLike -> OnvoIcon.Heart
            Kind.Follow -> OnvoIcon.PersonPlus
            Kind.Repost -> OnvoIcon.Repost
            Kind.StoryView -> OnvoIcon.Eye
            Kind.StoryComment -> OnvoIcon.Comment
            Kind.GameComment -> OnvoIcon.Games
            Kind.RoomReady -> OnvoIcon.People
        }

internal val NotificationFilter.titleKey: String
    get() = if (this == NotificationFilter.Games) "alerts.filter.games" else "notif.filter.${name.lowercase()}"

/** Where a tap leads: a page, or the story viewer. */
internal sealed interface NoticeTarget {
    data class Page(
        val route: Route,
    ) : NoticeTarget

    data class Viewer(
        val sheet: Sheet,
    ) : NoticeTarget
}

/** [me] is the own username. Null when the content is gone. */
internal fun AppNotification.target(me: String?): NoticeTarget? = when (val place = destination) {
    null -> null
    is AppNotification.Destination.Post -> NoticeTarget.Page(Route.Thread(place.id, place.message))
    is AppNotification.Destination.Question -> NoticeTarget.Page(Route.Question(place.id))
    is AppNotification.Destination.Game -> NoticeTarget.Page(Route.GameReplies(place.id, place.comment))
    is AppNotification.Destination.Story -> NoticeTarget.Viewer(Sheet.Story(place.id, owner = me, panel = kind.panel))
    // Several new followers are in the own list, one is a profile.
    is AppNotification.Destination.Profile ->
        NoticeTarget.Page(if (onlyPerson == null && me != null) Route.Followers(me) else Route.Profile(place.username))
}

private val Kind.panel: AppLink.StoryPanel?
    get() =
        when (this) {
            Kind.StoryComment -> AppLink.StoryPanel.Comments
            Kind.StoryLike -> AppLink.StoryPanel.Likes
            Kind.StoryView -> AppLink.StoryPanel.Viewers
            else -> null
        }

internal enum class NoticeAge(
    val titleKey: String,
) {
    Today("alerts.today"),
    Yesterday("alerts.yesterday"),
    Week("alerts.week"),
    Earlier("alerts.earlier"),
    ;

    companion object {
        /** A clock that is behind the server's makes a new row look like tomorrow. That is today too. */
        fun of(
            time: Instant,
            now: Instant,
            zone: String?,
        ): NoticeAge = when (OnvoFormat.daysAgo(time, now, zone)) {
            0 -> Today
            1 -> Yesterday
            in 2..6 -> Week
            else -> Earlier
        }
    }
}

internal data class NoticeSection(
    val age: NoticeAge,
    val rows: ImmutableList<AppNotification>,
) {
    companion object {
        /** The rows come sorted by the time that decides this. */
        fun of(
            rows: List<AppNotification>,
            now: Instant,
            zone: String? = null,
        ): ImmutableList<NoticeSection> = rows
            .groupBy { NoticeAge.of(it.createdAt, now, zone) }
            .toList()
            .sortedBy { it.first }
            .map { (age, rows) -> NoticeSection(age, rows.toImmutableList()) }
            .toImmutableList()
    }
}
