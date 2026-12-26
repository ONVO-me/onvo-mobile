package me.onvo.feature.notifications.push

import me.onvo.core.text.Strings
import me.onvo.domain.chats.ChatID
import me.onvo.domain.games.GameAddress

/** Everything about one alert that does not depend on the system that shows it. */
internal data class AlertPlan(
    /** A newer alert with the same tag takes the place of the older one. */
    val tag: String,
    val channel: AlertChannel,
    val section: AlertSection,
    val title: String,
    val text: String,
    /** The `data` of the push. A tap opens what it is about. */
    val payload: Map<String, String> = emptyMap(),
    val face: AlertFace? = null,
    val talk: Talk? = null,
    /** The address behind the button that joins a room. */
    val joinUrl: String? = null,
)

/** The picture beside an alert. Without an address it shows the first letter of [name]. */
internal data class AlertFace(
    val url: String?,
    val name: String,
)

/** A message of a chat, which the system shows as a conversation with a field for the answer. */
internal data class Talk(
    val chat: ChatID,
    /** Null in a direct chat. */
    val groupName: String?,
    val messageId: String?,
    val personId: String?,
    val person: AlertFace,
    /** Milliseconds since 1970. */
    val time: Long,
    val unread: Int = 0,
)

internal object AlertTags {
    const val CHAT = "chat:"
    const val QUESTION = "question:"

    fun of(chat: ChatID): String = CHAT + (if (chat.isGroup) "group:" else "direct:") + chat.value

    fun question(id: String?): String = QUESTION + (id ?: "new")

    fun chat(tag: String): ChatID? = when {
        tag.startsWith(CHAT + "group:") -> ChatID.Group(tag.removePrefix(CHAT + "group:"))
        tag.startsWith(CHAT + "direct:") -> ChatID.Direct(tag.removePrefix(CHAT + "direct:"))
        else -> null
    }

    /** Everything the list of notifications inside the app shows as well. */
    fun isActivity(tag: String): Boolean = !tag.startsWith(CHAT) && !tag.startsWith(QUESTION)
}

/** What was found out about a push after it arrived. Every part can be missing on a bad network. */
internal data class PushDetails(
    val name: String? = null,
    val avatarUrl: String? = null,
    val groupName: String? = null,
    val text: String? = null,
    /** A game room that the message invites to. */
    val joinUrl: String? = null,
    val time: Long? = null,
    val unread: Int = 0,
)

/** Puts the words of an alert together, in the language of the app. */
internal class AlertWriter(
    private val site: String,
    private val now: () -> Long,
) {
    fun write(
        push: PushMessage,
        data: Map<String, String>,
        details: PushDetails = PushDetails(),
    ): AlertPlan {
        val payload = data - PushMessage.TITLE - PushMessage.BODY
        val name = details.name ?: push.actor?.name ?: push.actor?.username
        val shown = name ?: Strings.text("alerts.who.someone")
        val face = AlertFace(details.avatarUrl, shown)

        fun activity(
            tag: String,
            channel: AlertChannel,
            words: String,
        ) = AlertPlan(tag, channel, AlertSection.Activity, shown, details.text ?: Strings.text(words), payload, face)

        return when (val subject = push.subject) {
            is PushSubject.Chat -> chat(subject, push, details, face, payload)

            is PushSubject.Question ->
                AlertPlan(
                    tag = AlertTags.question(subject.id),
                    channel = AlertChannel.Questions,
                    section = AlertSection.Messages,
                    title = if (name == null) Strings.text("push.question.new") else "$name ${Strings.text("notif.question")}",
                    text = details.text ?: Strings.text("push.question.hidden"),
                    payload = payload,
                    face = face.takeIf { name != null },
                )

            is PushSubject.Post -> {
                val tag = "post:${subject.postId}:${subject.event.name.lowercase()}"
                when (subject.event) {
                    PostEvent.Reply -> activity(tag, AlertChannel.Replies, "notif.reply")
                    PostEvent.Like -> activity(tag, AlertChannel.Likes, "notif.like")
                    PostEvent.Repost -> activity(tag, AlertChannel.Likes, "notif.repost")
                }
            }

            PushSubject.Follow -> activity("follow:${push.actor?.id.orEmpty()}", AlertChannel.People, "notif.follow")

            is PushSubject.Story ->
                activity("story:${subject.storyId}:${subject.event.name.lowercase()}", AlertChannel.Stories, storyWords(subject.event))

            is PushSubject.RoomOpen ->
                AlertPlan(
                    tag = "room:${subject.roomId}",
                    channel = AlertChannel.Rooms,
                    section = AlertSection.Activity,
                    title = subject.game ?: Strings.text("push.room.title"),
                    text = Strings.text("push.room.open"),
                    payload = payload,
                    face = face.takeIf { name != null },
                    joinUrl = roomUrl(subject.gameId, subject.roomId),
                )

            is PushSubject.GameReply ->
                activity("game:${subject.gameId}:reply", AlertChannel.Replies, "alerts.text.gameComment")

            PushSubject.Other ->
                AlertPlan(
                    tag = "other:${payload["type"].orEmpty()}:${payload["kind"].orEmpty()}:${payload["target_id"].orEmpty()}",
                    channel = AlertChannel.Other,
                    section = AlertSection.Activity,
                    title = push.title.ifEmpty { Strings.text("push.private") },
                    text = push.body,
                    payload = payload,
                )
        }
    }

    private fun chat(
        subject: PushSubject.Chat,
        push: PushMessage,
        details: PushDetails,
        face: AlertFace,
        payload: Map<String, String>,
    ): AlertPlan {
        val group = if (subject.chat.isGroup) details.groupName ?: subject.groupName ?: Strings.text("inbox.filter.groups") else null
        return AlertPlan(
            tag = AlertTags.of(subject.chat),
            channel = AlertChannel.Messages,
            section = AlertSection.Messages,
            title = group ?: face.name,
            text = details.text ?: Strings.text("push.chat.new"),
            payload = payload,
            face = face,
            talk =
                Talk(
                    chat = subject.chat,
                    groupName = group,
                    messageId = subject.messageId,
                    personId = push.actor?.id,
                    person = face,
                    time = details.time ?: now(),
                    unread = details.unread,
                ),
            joinUrl = details.joinUrl,
        )
    }

    private fun storyWords(event: StoryEvent) = when (event) {
        StoryEvent.Like -> "notif.story_like"
        StoryEvent.View -> "notif.story_view"
        StoryEvent.Comment -> "notif.story_comment"
    }

    fun roomUrl(
        game: String,
        room: String,
    ) = GameAddress.Room(game, room).url(site)
}
