package me.onvo.feature.notifications.push

import me.onvo.domain.chats.ChatID

/**
 * A push as the server sends it: `data` is a flat map of strings, and [PushMessage.title] an
 * English sentence that is only shown when nothing better is known.
 *
 * Every ID is checked. A value that can not be one counts as missing, because it ends up in links
 * and requests.
 */
internal data class PushMessage(
    val subject: PushSubject,
    /** The account it was sent to. One device can have had several. */
    val recipient: String? = null,
    val actor: PushActor? = null,
    val title: String = "",
    val body: String = "",
) {
    companion object {
        /** Keys under which the messaging service hands over the words of the push. */
        const val TITLE = "onvo.title"
        const val BODY = "onvo.body"

        fun of(data: Map<String, String>): PushMessage = PushReader(data).message()
    }
}

/** Who did it. [name] comes out of the title and can be missing. */
internal data class PushActor(
    val id: String?,
    val username: String? = null,
    val name: String? = null,
)

internal sealed interface PushSubject {
    /** [messageId] is missing on a push of an older server. */
    data class Chat(
        val chat: ChatID,
        val messageId: String?,
        val groupName: String? = null,
    ) : PushSubject

    data class Question(
        val id: String?,
    ) : PushSubject

    data class Post(
        val event: PostEvent,
        val postId: String,
        val messageId: String?,
    ) : PushSubject

    data object Follow : PushSubject

    data class Story(
        val event: StoryEvent,
        val storyId: String,
    ) : PushSubject

    /** A room that somebody asked to be told about has opened. */
    data class RoomOpen(
        val gameId: String,
        val roomId: String,
        val game: String?,
    ) : PushSubject

    data class GameReply(
        val gameId: String,
        val commentId: String?,
    ) : PushSubject

    /** A kind this build does not know. The words of the server have to do. */
    data object Other : PushSubject
}

internal enum class PostEvent { Reply, Like, Repost }

internal enum class StoryEvent { Like, View, Comment }

private class PushReader(
    private val data: Map<String, String>,
) {
    private val type = data["type"].orEmpty()
    private val kind = data["kind"].orEmpty()
    private val title = text(PushMessage.TITLE).orEmpty()
    private val target = number("target_id")

    fun message() = PushMessage(
        subject = subject() ?: PushSubject.Other,
        recipient = data["recipient_id"]?.takeIf(String::isNotEmpty),
        actor = actor(),
        title = title,
        body = text(PushMessage.BODY).orEmpty(),
    )

    private fun actor(): PushActor? {
        val id = number("actor_id")
        val username = data["actor_username"]?.takeIf(USERNAME::matches)
        val name = SENTENCES[type]?.let { title.removeSuffixOrNull(" $it") }?.takeIf(String::isNotBlank)
        return if (id == null && username == null) null else PushActor(id, username, name)
    }

    private fun subject(): PushSubject? = when (type) {
        "message" -> message(target)
        "reply" -> post(PostEvent.Reply)
        "like" -> post(PostEvent.Like)
        "repost" -> post(PostEvent.Repost)
        "follow" -> PushSubject.Follow
        "story_like" -> target?.let { PushSubject.Story(StoryEvent.Like, it) }
        "story_view" -> target?.let { PushSubject.Story(StoryEvent.View, it) }
        "story_comment" -> target?.let { PushSubject.Story(StoryEvent.Comment, it) }
        "system" -> system()
        else -> null
    }

    private fun message(target: String?): PushSubject? = when (kind) {
        "dm" -> number("actor_id")?.let { PushSubject.Chat(ChatID.Direct(it), target) }
        "group" -> {
            val group = number("group_id")
            val name = text(PushMessage.BODY)
            // Without a group of its own the target is the group, and no message is known.
            if (group != null) {
                PushSubject.Chat(ChatID.Group(group), target, name)
            } else {
                target?.let { PushSubject.Chat(ChatID.Group(it), null, name) }
            }
        }
        else -> PushSubject.Question(target)
    }

    private fun post(event: PostEvent): PushSubject? =
        (number("post_id") ?: target)?.let { PushSubject.Post(event, it, number("message_id")) }

    private fun system(): PushSubject? {
        val game = data["game"]?.takeIf(GAME::matches) ?: return null
        return when (kind) {
            "room_ready" ->
                data["room_id"]?.takeIf(ROOM::matches)?.let {
                    PushSubject.RoomOpen(game, it, title.removeSuffixOrNull(ROOM_SENTENCE)?.takeIf(String::isNotBlank))
                }
            "game_comment" -> PushSubject.GameReply(game, number("comment_id"))
            else -> null
        }
    }

    private fun number(key: String): String? = data[key]?.takeIf(NUMBER::matches)

    private fun text(key: String): String? = data[key]?.trim()?.takeIf(String::isNotEmpty)

    private fun String.removeSuffixOrNull(suffix: String): String? = if (endsWith(suffix)) dropLast(suffix.length) else null

    private companion object {
        val NUMBER = Regex("[1-9][0-9]{0,18}")
        val USERNAME = Regex("[A-Za-z0-9_.-]{1,60}")
        val GAME = Regex("[a-z0-9][a-z0-9_-]{0,62}")
        val ROOM = Regex("[0-9a-f]{20}")

        /** The server puts these after the name of the person. */
        val SENTENCES =
            mapOf(
                "message" to "new message",
                "reply" to "you got a reply",
                "like" to "new like",
                "follow" to "new follower",
                "repost" to "someone shared your post",
                "story_like" to "new story like",
                "story_view" to "new story view",
                "story_comment" to "new comment on your story",
            )
        const val ROOM_SENTENCE = ": the room is open"
    }
}
