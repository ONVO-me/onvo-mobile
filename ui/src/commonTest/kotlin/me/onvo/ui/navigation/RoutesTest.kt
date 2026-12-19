package me.onvo.ui.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RoutesTest {
    @Test
    fun followers_route_constructs_and_pushes_then_pops_correctly() {
        val r = Followers(userId = "42")
        assertEquals("42", r.userId)
        assertEquals(false, r.showFollowing, "default showFollowing is false (Followers list)")

        val stack = TopLevelBackStack<OnvoRoute>(Timeline)
        stack.add(Profile(userId = "42"))
        stack.add(r)
        assertTrue(stack.backStack.last() is Followers, "Followers pushes onto the active tab stack")
        assertEquals(r, stack.backStack.last())

        stack.removeLast()
        assertTrue(stack.backStack.last() is Profile, "popping Followers returns to the Profile stack")
    }

    @Test
    fun following_variant_carries_show_following_true() {
        val r = Followers(userId = "7", showFollowing = true)
        assertTrue(r.showFollowing, "Following tab opens with showFollowing = true")
        assertEquals("7", r.userId)
    }

    @Test
    fun all_parameterized_routes_initialize_without_classloading_errors() {
        val routes: List<OnvoRoute> =
            listOf(
                Thread(postId = "1", messageId = "2"),
                Profile(username = "maya"),
                Category(slug = "movies"),
                Question(messageId = "9"),
                DirectThread(userId = "3", username = "noah"),
                Followers(userId = "1"),
                Followers(userId = "1", showFollowing = true),
                StoryViewer(authorId = "1"),
                StoryDeepLink(storyId = "5"),
                AnswerQuestion(messageId = "7"),
                QuotePost(postId = "8"),
                AskQuestion(recipientId = "2", recipientName = "Maya"),
                Browser(url = "https://onvo.me"),
                Report(targetId = "1"),
            )
        assertEquals(14, routes.size)
    }
}
