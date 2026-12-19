package me.onvo.ui.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class CompletedComposerBackStackTest {
    @Test
    fun sent_question_returns_timeline_without_reopening_the_recipient_or_composer() {
        val stack = TopLevelBackStack<OnvoRoute>(Timeline)
        stack.switchTopLevel(Inbox)
        stack.add(Profile(userId = "recipient"))
        stack.add(AskQuestion(recipientId = "recipient", recipientName = "Maya"))
        stack.returnToRoot(Timeline)
        assertSame(Timeline, stack.topLevelKey)
        assertEquals(1, stack.activeStackDepth)
        assertEquals(listOf<OnvoRoute>(Inbox, Timeline), stack.backStack.toList())
        stack.removeLast()
        assertEquals(listOf<OnvoRoute>(Inbox), stack.backStack.toList(), "Back must not return to a sent draft")
    }

    @Test
    fun publishing_from_timeline_removes_the_completed_composer_and_its_old_detail() {
        val stack = TopLevelBackStack<OnvoRoute>(Timeline)
        stack.add(Thread(postId = "thread", messageId = "source"))
        stack.add(QuotePost(postId = "source"))
        stack.returnToRoot(Timeline)
        assertEquals(listOf<OnvoRoute>(Timeline), stack.backStack.toList())
        assertSame(Timeline, stack.topLevelKey)
        assertEquals(1, stack.activeStackDepth)
        stack.removeLast()
        assertEquals(listOf<OnvoRoute>(Timeline), stack.backStack.toList(), "System back never empties NavDisplay")
    }

    @Test
    fun completing_from_another_tab_keeps_unrelated_history_without_restoring_composer() {
        val stack = TopLevelBackStack<OnvoRoute>(Timeline)
        stack.add(Thread(postId = "home-detail"))
        stack.switchTopLevel(Discover)
        val discoverProfile = Profile(userId = "another-user")
        stack.add(discoverProfile)
        stack.switchTopLevel(Inbox)
        stack.add(AnswerQuestion(messageId = "question"))
        stack.returnToRoot(Timeline)
        assertEquals(listOf<OnvoRoute>(Discover, discoverProfile, Inbox, Timeline), stack.backStack.toList())
        assertEquals(1, stack.activeStackDepth)
        assertFalse(stack.backStack.any { it is AnswerQuestion || it is Compose })
        stack.removeLast()
        assertSame(Inbox, stack.topLevelKey)
        assertEquals(1, stack.activeStackDepth)
        stack.removeLast()
        assertSame(Discover, stack.topLevelKey)
        assertEquals(discoverProfile, stack.backStack.last())
    }

    @Test
    fun completing_to_an_unvisited_timeline_seeds_one_root_and_is_idempotent() {
        val stack = TopLevelBackStack<OnvoRoute>(Inbox)
        stack.add(AnswerQuestion(messageId = "question"))
        stack.returnToRoot(Timeline)
        stack.returnToRoot(Timeline)
        assertEquals(listOf<OnvoRoute>(Inbox, Timeline), stack.backStack.toList())
        assertEquals(1, stack.backStack.count { it == Timeline })
        repeat(4) {
            stack.removeLast()
            assertTrue(stack.backStack.isNotEmpty())
        }
        assertEquals(listOf<OnvoRoute>(Inbox), stack.backStack.toList())
    }

    @Test
    fun own_comments_route_returns_to_its_opening_profile() {
        val stack = TopLevelBackStack<OnvoRoute>(Timeline)
        val self = Profile()
        stack.add(self)
        val privateList: OnvoRoute = MyComments
        stack.add(privateList)
        assertSame(MyComments, stack.backStack.last())
        stack.removeLast()
        assertEquals(self, stack.backStack.last())
        assertSame(MyComments, privateList)
    }
}
