package me.onvo.navigation

/** A tapped push notification. The server's `data` arrives as flat strings. */
data class PushTarget(
    /** The account it was sent to. A push for another account of this device is not opened. */
    val recipient: String?,
    /** Where it leads. The list of notifications when nothing else fits. */
    val link: AppLink,
    /** The message of a chat the push is about. The chat opens there and not at its end. */
    val place: Place? = null,
) {
    sealed interface Place {
        val message: String

        /** [person] is the account ID of the other person. */
        data class Direct(
            val person: String,
            override val message: String,
        ) : Place

        data class Group(
            val group: String,
            override val message: String,
        ) : Place
    }

    companion object {
        fun of(payload: Map<String, String?>): PushTarget = PushReader(payload).target()
    }
}

private class PushReader(
    private val payload: Map<String, String?>,
) {
    /** Every value ends up in a request. One that can not be what its name says counts as missing. */
    private fun value(key: String): String? = payload[key]?.takeIf { value ->
        when (key) {
            "type", "kind", "recipient_id" -> value.isNotEmpty()
            "actor_username" -> USERNAME.matches(value)
            "game" -> GAME.matches(value)
            "room_id" -> ROOM.matches(value)
            "instance" -> INSTANCE.matches(value)
            else -> NUMBER.matches(value)
        }
    }

    private val type = value("type").orEmpty()
    private val kind = value("kind")
    private val target = value("target_id")

    fun target() = PushTarget(
        recipient = value("recipient_id"),
        link = link() ?: AppLink.Notifications,
        place = if (type == "message") place() else null,
    )

    private fun place(): PushTarget.Place? {
        val message = target ?: return null
        return when (kind) {
            "dm" -> value("actor_id")?.let { PushTarget.Place.Direct(it, message) }
            // Without a group of its own the target is the group, and there is no message to go to.
            "group" -> value("group_id")?.let { PushTarget.Place.Group(it, message) }
            else -> null
        }
    }

    private fun link(): AppLink? {
        val actor = value("actor_username") ?: value("actor_id")
        return when (type) {
            "reply", "like", "repost", "bookmark" -> (value("post_id") ?: target)?.let { AppLink.Thread(it, value("message_id")) }
            "follow" -> actor?.let { AppLink.Profile(it) }
            "story_like" -> story(AppLink.StoryPanel.Likes)
            "story_view" -> story(AppLink.StoryPanel.Viewers)
            "story_comment" -> story(AppLink.StoryPanel.Comments)
            "message" ->
                when (kind) {
                    "dm" -> actor?.let(AppLink::Direct)
                    "group" -> (value("group_id") ?: target)?.let(AppLink::Group)
                    else -> target?.let(AppLink::Question)
                } ?: AppLink.Inbox
            "system" -> system()
            else -> null
        }
    }

    private fun story(panel: AppLink.StoryPanel): AppLink? = target?.let { AppLink.Story(it, panel = panel) }

    private fun system(): AppLink? {
        val game = value("game")
        return when (kind) {
            "game_comment" -> game?.let { AppLink.GameReplies(it, value("comment_id")) }
            "game_response" -> value("instance")?.let { id -> game?.let { AppLink.PersonalLink(it, id) } }
            "game" -> game?.let(AppLink::Game)
            "crew_invite", "crew_joined" -> (value("actor_username") ?: value("actor_id"))?.let { AppLink.Profile(it) }
            "room_ready" -> {
                val room = value("room_id")
                if (game != null && room != null) {
                    AppLink.Room(game, room)
                } else {
                    value("post_id")?.let { AppLink.Thread(it, value("message_id")) } ?: value("story_id")?.let { AppLink.Story(it) }
                }
            }
            else -> null
        }
    }

    private companion object {
        val NUMBER = Regex("[1-9][0-9]{0,18}")
        val USERNAME = Regex("[A-Za-z0-9_.-]{1,60}")
        val GAME = Regex("[a-z0-9][a-z0-9_-]{0,62}")
        val ROOM = Regex("[0-9a-f]{20}")
        val INSTANCE = Regex("[0-9a-f]{32}")
    }
}
