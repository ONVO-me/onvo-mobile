package me.onvo.domain.feature.notifications

import kotlin.time.Instant

data class NotificationActor(
    val id: String,
    val name: String,
    val username: String,
    val avatarUrl: String?,
)

data class AppNotification(
    val id: String,
    val createdAt: Instant,
    val isRead: Boolean,
    val kind: NotificationKind,
    val actorUserId: String?,
    val actorUsername: String?,
    val actorAvatarUrl: String?,
    val postId: String?,
    val storyId: String?,
    val conversationId: String?,
    val title: String,
    val body: String,
    val actorName: String? = null,
    val actorCount: Int = 1,
    val updatedAt: Instant = createdAt,
    /** Null means unavailable. Never infer a route from a display name or an ambiguous target id. */
    val destination: NotificationDestination? = null,
    val actors: List<NotificationActor> = emptyList(),
    val isGuest: Boolean = false,
    val targetMediaUrl: String? = null,
)

sealed interface NotificationDestination {
    data class Post(val postId: String, val messageId: String? = null) : NotificationDestination
    data class Profile(val username: String? = null, val userId: String? = null) : NotificationDestination
    data class Story(val storyId: String) : NotificationDestination
    data class Inbox(val messageId: String) : NotificationDestination
}

enum class NotificationKind {
    NewFollower,
    PostLike,
    PostReply,
    Repost,
    Bookmark,
    StoryLike,
    StoryView,
    StoryReply,
    MessageReceived,
    MentionInPost,
    MentionInStory,
    Recommendation,
    System,
}
