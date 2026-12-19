package me.onvo.ui.navigation

import me.onvo.domain.feature.notifications.NotificationDestination

internal fun NotificationDestination.toRoute(): OnvoRoute = when (this) {
    is NotificationDestination.Post -> PostDetails(postId = messageId, threadId = postId)
    is NotificationDestination.Profile -> Profile(username = username, userId = userId)
    is NotificationDestination.Story -> NotificationStory(storyId)
    is NotificationDestination.Inbox -> NotificationInboxMessage(messageId)
}

/** FCM supplies a flat string map. Never interpret arbitrary links or display names as routes. */
internal fun pushRoute(data: Map<String, String>, signedInUserId: String): OnvoRoute? {
    fun id(key: String) = data[key]?.toLongOrNull()?.takeIf { it > 0 }?.toString()
    if (data.containsKey("recipient_id") && id("recipient_id") != signedInUserId) return null
    val target = id("target_id")
    return when (data["type"]) {
        "reply", "like", "repost", "bookmark" -> (id("post_id") ?: target)?.let { PostDetails(id("message_id"), it) }
        "follow" -> id("actor_id")?.let { Profile(userId = it) }
        "story_like", "story_comment", "story_view" -> target?.let(::NotificationStory)
        "message" -> if (data["kind"] == "dm") {
            id("actor_id")?.let { DirectThread(it, data["actor_username"]?.takeIf(String::isNotBlank)) }
        } else target?.let(::NotificationInboxMessage)
        else -> null
    }
}
