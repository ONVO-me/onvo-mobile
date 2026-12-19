package me.onvo.ui.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import me.onvo.domain.feature.notifications.NotificationDestination

class NotificationRoutesTest {
    @Test fun pushTapsAreAccountScopedAndSeparateDmsFromQuestions() {
        val fields = mapOf("type" to "reply", "post_id" to "51", "message_id" to "29", "recipient_id" to "1")
        assertEquals(PostDetails("29", "51"), pushRoute(fields, "1"))
        assertEquals(null, pushRoute(fields, "2"))
        val message = mapOf("type" to "message", "target_id" to "42", "actor_id" to "7")
        assertEquals(NotificationInboxMessage("42"), pushRoute(message, "1"))
        assertEquals(DirectThread("7"), pushRoute(message + ("kind" to "dm"), "1"))
        assertEquals(Profile(userId = "7"), pushRoute(message + ("type" to "follow"), "1"))
        assertEquals(null, pushRoute(mapOf("type" to "reply", "target_id" to "../bad"), "1"))
    }
    @Test fun opensExactReplyInsideItsCanonicalPost() {
        assertEquals(PostDetails("reply-9", "post-3"), NotificationDestination.Post("post-3", "reply-9").toRoute())
        assertEquals(PostDetails(null, "post-3"), NotificationDestination.Post("post-3").toRoute())
        assertEquals(PostDetails(null, "51"), pushRoute(mapOf("type" to "reply", "target_id" to "51"), "1"))
        assertEquals(PostDetails(null, "52"), pushRoute(mapOf("type" to "bookmark", "target_id" to "52"), "1"))
    }
    @Test fun profileUsesRealUsernameAndPrivateQuestionNeverOpensComposer() {
        assertEquals(Profile(username = "you"), NotificationDestination.Profile(username = "you").toRoute())
        assertEquals(NotificationInboxMessage("question-4"), NotificationDestination.Inbox("question-4").toRoute())
        assertEquals(NotificationStory("story-5"), NotificationDestination.Story("story-5").toRoute())
    }
}
