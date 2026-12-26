package me.onvo.data.notifications

import kotlin.time.Instant
import kotlinx.collections.immutable.toImmutableList
import kotlinx.serialization.json.JsonNull
import me.onvo.data.api.JsonRow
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
private val withoutText = setOf(Kind.StoryLike, Kind.StoryView, Kind.Follow)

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

    "system" ->
        when (detail) {
            "game_comment" -> Kind.GameComment
            "room_ready" -> Kind.RoomReady
            else -> null
        }

    else -> null
}

private fun JsonRow.destination(): Destination? = when (string("type")) {
    "post" -> id("post_id")?.let { Destination.Post(it, id("message_id")) }
    "profile" -> text("username")?.let(Destination::Profile)
    "story" -> id("story_id")?.let(Destination::Story)
    "inbox" -> id("message_id")?.let(Destination::Question)
    "game" -> text("game")?.let { game -> id("comment_id")?.let { Destination.Game(game, it) } }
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
    Kind.GameComment, Kind.RoomReady -> null
}

/** The only place where the API calls a display name `name`. */
private fun JsonRow.actor(): Author = Author(
    id = id("id") ?: missing("id"),
    username = string("username").orEmpty(),
    displayName = string("name"),
    avatarUrl = text("avatar_url"),
    avatarUrlLarge = text("avatar_url_large"),
)
