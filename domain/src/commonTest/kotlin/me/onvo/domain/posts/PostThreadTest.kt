package me.onvo.domain.posts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import me.onvo.domain.people.Author

class PostThreadTest {
    private val start = Instant.parse("2026-12-24T20:00:00Z")
    private val root = Post(id = "1", postId = "10", counts = Post.Counts(replies = 2))

    private fun reply(
        id: Int,
        parent: Int = 1,
        body: String = "Reply $id",
        at: Int = id,
    ) = Post(id = "$id", postId = "10", parentId = "$parent", isComment = true, body = body, createdAt = start + at.seconds)

    private fun thread(vararg replies: Post) = checkNotNull(PostThread.of(listOf(root) + replies))

    private fun pending(
        id: String,
        parent: Int,
    ) = PendingReply(id, "10", "$parent", "On its way", Author("7", "me"), start)

    private fun ReplyTree.lines() = rows.map { "${it.id}/${it.depth}" }

    @Test
    fun aPageWithoutThePostMeansThatItIsGone() {
        assertNull(PostThread.of(listOf(reply(2))))
    }

    @Test
    fun laterPagesAddOnlyWhatIsNew() {
        val edited = reply(3, body = "Edited here")
        val all =
            thread(
                reply(2),
                edited,
            ).merge(listOf(reply(3), reply(5), reply(4), reply(4), root, Post(id = "9", postId = "11", isComment = true)))
        assertEquals(listOf("2", "3", "4", "5"), all.replies.map { it.id })
        assertEquals("Edited here", all.replies[1].body)
    }

    @Test
    fun aNewFirstPageTakesDeletedRepliesAwayAndKeepsLaterPages() {
        val shown = thread(reply(2), reply(3), reply(4), reply(8), reply(9))
        val fresh = thread(reply(2), reply(4))
        assertEquals(listOf("2", "4", "8", "9"), shown.refreshed(fresh, isWhole = false).replies.map { it.id })
        assertEquals(listOf("2", "4"), shown.refreshed(fresh, isWhole = true).replies.map { it.id })
    }

    @Test
    fun followsNewsFromOtherScreens() {
        val shown = thread(reply(2), reply(3, parent = 2).copy(counts = Post.Counts(replies = 0)))
        val more = checkNotNull(shown.after(PostChange.Arrived(reply(4, parent = 3))))
        assertEquals(
            1,
            more.replies
                .first { it.id == "3" }
                .counts.replies,
        )
        assertEquals(more, more.after(PostChange.Arrived(reply(4, parent = 3))))
        val less = checkNotNull(more.after(PostChange.RemovedReply("4", "10")))
        assertEquals(
            0,
            less.replies
                .first { it.id == "3" }
                .counts.replies,
        )
        assertEquals(
            1,
            less
                .after(PostChange.Replied("10", -1))
                ?.post
                ?.counts
                ?.replies,
        )
        assertNull(less.after(PostChange.Removed("10")))
    }

    @Test
    fun standsInReadingOrder() {
        val tree =
            ReplyTree.of(
                thread(reply(2), reply(3), reply(4, parent = 2), reply(5, parent = 4), reply(6, parent = 5), reply(7, parent = 2)),
            )
        assertEquals(listOf("2/0", "4/1", "5/2", "6/2", "7/1", "3/0"), tree.lines())
        assertEquals(0, tree.hidden)
    }

    @Test
    fun repliesWithoutAParentAreNotLost() {
        // 5 answers something deleted, 6 and 7 answer each other.
        val tree = ReplyTree.of(thread(reply(5, parent = 99), reply(6, parent = 7), reply(7, parent = 6)))
        assertEquals(listOf("5/0", "6/0", "7/1"), tree.lines())
    }

    @Test
    fun hidesOldBranchesButNeverWhatIsWantedOrOnItsWay() {
        val all = thread(reply(2), reply(3), reply(4, parent = 3), reply(5), reply(6))
        val tree = ReplyTree.of(all, listOf(pending("a", 5), pending("b", 1)), limit = 1, wanted = setOf("4"))
        assertEquals(listOf("2/0", "3/0", "4/1", "5/0", "a/1", "b/0"), tree.lines())
        assertEquals(1, tree.hidden)
    }

    @Test
    fun aVeryDeepConversationDoesNotExhaustTheStack() {
        val chain = (2..5_000).map { reply(it, parent = it - 1) }
        assertEquals(4_999, ReplyTree.of(thread(*chain.toTypedArray())).rows.size)
    }
}
