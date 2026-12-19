package me.onvo.ui.navigation

import me.onvo.domain.feature.notifications.NotificationDestination

internal fun NotificationDestination.toRoute(): OnvoRoute =
    when (this) {
        is NotificationDestination.Post -> Thread(postId = postId, messageId = messageId)
        is NotificationDestination.Profile -> Profile(userId = userId, username = username)
        is NotificationDestination.Story -> StoryDeepLink(storyId = storyId)
        is NotificationDestination.Inbox -> Question(messageId = messageId)
    }
