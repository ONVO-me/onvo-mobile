package me.onvo.data.notifications

import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.collections.immutable.toImmutableList
import kotlinx.serialization.json.JsonNull
import me.onvo.data.api.JsonRow
import me.onvo.data.people.affiliation
import me.onvo.domain.games.PersonalLink
import me.onvo.domain.notifications.AppNotification
import me.onvo.domain.notifications.AppNotification.Destination
import me.onvo.domain.notifications.AppNotification.Kind
import me.onvo.domain.people.Author

/** Null for a row this build can not name, such as messages of the system whose subject is gone. */
fun JsonRow.notification(): AppNotification? {
    val payload = row("payload")
    val kind = kind(string("type"), payload?.string("kind")) ?: return null
    val actors = list("actors") { it.actor() }
    val actorId = id("actor_id")
    val target = id("target_id")
    val isGone = json["destination"] == JsonNull
    return AppNotification(
        id = id("id") ?: missing("id"),
        kind = kind,
        state = enum<AppNotification.State>("state") ?: AppNotification.State.Unread,
        actors = actors.toImmutableList(),
        actorCount = maxOf(1, int("actor_count") ?: 1),
        isGuest = actorId == null && actors.isEmpty() && kind in fromGuests,
        destination =
            if ("destination" in json) {
                row("destination")?.destination()
            } else {
                // Servers from before typed destinations named only the target.
                destination(kind, target, actorId ?: actors.firstOrNull()?.id)
            },
        targetId = target,
        preview = payload?.text("target_preview").takeUnless { isGone || kind in withoutText },
        targetMediaUrl = payload?.text("target_media_url").takeUnless { isGone },
        createdAt = date("updated_at") ?: date("created_at") ?: Instant.DISTANT_PAST,
    )
}

private val fromGuests = setOf(Kind.Question, Kind.Reply, Kind.Answer, Kind.StoryComment)

/** These have no text of their own. What the server adds there belongs to something else. */
private val withoutText = setOf(Kind.StoryLike, Kind.StoryView, Kind.Follow, Kind.PlusGift, Kind.GameResponse)

private fun kind(
    type: String?,
    detail: String?,
): Kind? = when (type) {
    "message", "question" -> Kind.Question

    "reply" -> if (detail == "answer") Kind.Answer else Kind.Reply

    "like" -> Kind.Like

    "follow" -> Kind.Follow

    "repost" -> Kind.Repost

    "story_like" -> Kind.StoryLike

    "story_view" -> Kind.StoryView

    "story_comment" -> Kind.StoryComment

    "plus_gift" -> Kind.PlusGift

    "system" ->
        when (detail) {
            "game_comment" -> Kind.GameComment
            "game_response" -> Kind.GameResponse
            "room_ready" -> Kind.RoomReady
            "crew_invite" -> Kind.CrewInvite
            "crew_joined" -> Kind.CrewJoined
            else -> null
        }

    else -> null
}

@OptIn(ExperimentalUuidApi::class)
private fun JsonRow.destination(): Destination? = when (string("type")) {
    "post" -> id("post_id")?.let { Destination.Post(it, id("message_id")) }
    "profile" -> text("username")?.let(Destination::Profile)
    "story" -> id("story_id")?.let(Destination::Story)
    "inbox" -> id("message_id")?.let(Destination::Question)
    "gift" -> {
        val order = text("order")?.let { Uuid.parseOrNull(it) }
        val months = int("months")
        if (order != null && months != null && months in 1..12) Destination.Gift(order.toString(), months) else null
    }
    "game" -> text("game")?.let { game -> id("comment_id")?.let { Destination.Game(game, it) } }
    "game_instance" ->
        text("game")?.let { game ->
            text("instance")?.takeIf(PersonalLink::isId)?.let { id ->
                Destination.Link(game, id, text("title").orEmpty())
            }
        }
    else -> null
}

private fun destination(
    kind: Kind,
    target: String?,
    actor: String?,
): Destination? = when (kind) {
    Kind.Question -> target?.let(Destination::Question)
    Kind.Reply, Kind.Answer, Kind.Like, Kind.Repost -> target?.let { Destination.Post(it) }
    Kind.Follow -> actor?.let(Destination::Profile)
    Kind.StoryLike, Kind.StoryView, Kind.StoryComment -> target?.let(Destination::Story)
    Kind.GameComment, Kind.GameResponse, Kind.RoomReady, Kind.PlusGift, Kind.CrewInvite, Kind.CrewJoined -> null
}

/** The only place where the API calls a display name `name`. */
private fun JsonRow.actor(): Author = Author(
    id = id("id") ?: missing("id"),
    username = string("username").orEmpty(),
    displayName = string("name"),
    avatarUrl = text("avatar_url"),
    avatarUrlLarge = text("avatar_url_large"),
    membershipBadge = text("membership_badge"),
    creatorBadge = text("creator_badge"),
    badges = texts("badges").toImmutableList(),
    isBusiness = text("account_type") == "business",
    affiliation = row("affiliation")?.let { try { it.affiliation() } catch (_: IllegalArgumentException) { null } },
)
