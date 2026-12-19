package me.onvo.ui.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import me.onvo.domain.feature.notifications.NotificationDestination

class NotificationRoutesTest {
    @Test
    fun opens_exact_reply_inside_its_canonical_thread() {
        assertEquals(
            Thread(postId = "post-3", messageId = "reply-9"),
            NotificationDestination.Post("post-3", "reply-9").toRoute(),
        )
        assertEquals(
            Thread(postId = "post-3", messageId = null),
            NotificationDestination.Post("post-3").toRoute(),
        )
    }

    @Test
    fun maps_profile_story_and_inbox_destinations_to_canonical_routes() {
        assertEquals(Profile(username = "you"), NotificationDestination.Profile(username = "you").toRoute())
        assertEquals(Question(messageId = "question-4"), NotificationDestination.Inbox("question-4").toRoute())
        assertEquals(StoryDeepLink(storyId = "story-5"), NotificationDestination.Story("story-5").toRoute())
    }
}
