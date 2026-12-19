package me.onvo.presentation.feature.stories

import kotlin.test.Test
import kotlin.test.assertEquals
import me.onvo.domain.repository.StoryComment
import me.onvo.domain.repository.StoryPerson

class StoryCommentsTreeTest {
    @Test
    fun flattensNestedCommentsAndPlacesPendingUnderParent() {
        val reply = StoryComment(
            id = "c2",
            author = null,
            body = "anon reply",
            likes = 1,
            liked = false,
            replies = emptyList(),
        )
        val root = StoryComment(
            id = "c1",
            author = StoryPerson("u1", "alice", "Alice", null),
            body = "hello",
            likes = 2,
            liked = true,
            replies = listOf(reply),
        )
        val pendingReply = PendingStoryComment(id = "p1", body = "sending reply", parentId = "c1", isAnonymous = true)
        val pendingTop = PendingStoryComment(id = "p2", body = "top level", parentId = null, isAnonymous = false)

        val items = flattenStoryComments(listOf(root), listOf(pendingReply, pendingTop))

        assertEquals(listOf("c-c1", "c-c2", "p-p1", "p-p2"), items.map { it.key })
        assertEquals(listOf(0, 1, 1, 0), items.map { it.depth })
    }

    @Test
    fun clampsVisualDepthToThree() {
        val d4 = StoryComment("4", null, "d4", 0, false, emptyList())
        val d3 = StoryComment("3", null, "d3", 0, false, listOf(d4))
        val d2 = StoryComment("2", null, "d2", 0, false, listOf(d3))
        val d1 = StoryComment("1", null, "d1", 0, false, listOf(d2))
        val d0 = StoryComment("0", null, "d0", 0, false, listOf(d1))

        val items = flattenStoryComments(listOf(d0), emptyList())

        assertEquals(listOf(0, 1, 2, 3, 4), items.map { it.depth })
        assertEquals(listOf(0, 1, 2, 3, 3), items.map { it.visualDepth })
        assertEquals(5, countStoryComments(listOf(d0)))
    }
}
