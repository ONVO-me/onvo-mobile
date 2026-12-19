package me.onvo.domain.thread

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Instant
import me.onvo.domain.feature.feed.Post
import me.onvo.domain.feature.feed.PostContent
import me.onvo.domain.feature.feed.PostEngagement
import me.onvo.domain.feature.feed.PostThread
import me.onvo.domain.feature.feed.ViewerActions

/**
 * Ports the Thread / ThreadAdapter fixtures from iOS
 * `apps/ios/Tests/ThreadNavigationTests.swift` (root detection, legacy
 * heuristic, card deduplication, bookmark stableId, insertReply counts,
 * named/guest/embedded questions, orphan promotion, cycle termination,
 * and the 2000-deep chain).
 */
class ThreadAdapterTest {
    private fun node(
        id: String,
        postId: String? = "9",
        parentId: String? = null,
        isRoot: Boolean? = null,
        isAnonymous: Boolean = false,
        embeddedQuestion: String? = null,
        embeddedQuestionId: String? = null,
    ): ThreadNode<String> =
        ThreadNode(
            id = id,
            postId = postId,
            parentId = parentId,
            isRoot = isRoot,
            isAnonymous = isAnonymous,
            embeddedQuestion = embeddedQuestion,
            embeddedQuestionId = embeddedQuestionId,
            value = id,
        )

    private fun post(
        id: String,
        threadId: String? = "9",
        replyToId: String? = null,
        isRoot: Boolean = false,
        isAnonymous: Boolean = false,
        question: Post? = null,
        replyCount: Int = 0,
    ): Post =
        Post(
            id = id,
            authorId = if (isAnonymous) "" else "user-$id",
            authorUsername = if (isAnonymous) "anon" else "u$id",
            authorFullname = null,
            authorAvatarUrl = null,
            authorIsVerified = false,
            createdAt = Instant.fromEpochSeconds(1_700_000_000L),
            content = PostContent.Text("body-$id"),
            replyToId = replyToId,
            originalPostId = null,
            engagement = PostEngagement(
                likeCount = 0,
                replyCount = replyCount,
                repostCount = 0,
                bookmarkCount = 0,
                viewCount = 0,
            ),
            viewerActions = ViewerActions(
                liked = false,
                bookmarked = false,
                reposted = false,
                muted = false,
            ),
            threadId = threadId,
            isAnonymous = isAnonymous,
            isRoot = isRoot,
            question = question,
        )

    @Test
    fun root_detection_deduplicates_replies_and_rejects_comment_only_lists() {
        val root = node(id = "20", isRoot = true)
        val first = node(id = "21", isRoot = false, parentId = "20")
        val owner = node(id = "22", isRoot = false, parentId = "21")

        val plain = ThreadAdapter.assemble(listOf(first, owner, root, first))
        assertNotNull(plain)
        assertNull(plain.question)
        assertEquals("20", plain.answer)
        assertEquals(listOf("21", "22"), plain.orderedReplies.map { it.item })
        assertEquals(listOf(0, 1), plain.orderedReplies.map { it.depth })

        // Comment-only list with explicit isRoot == false must fail assembly.
        assertNull(ThreadAdapter.assemble(listOf(first, owner)))
    }

    @Test
    fun cards_deduplicates_per_post_and_non_root_bookmarks_have_unique_stable_ids() {
        val root = node(id = "20", isRoot = true)
        val first = node(id = "21", isRoot = false, parentId = "20")
        val owner = node(id = "22", isRoot = false, parentId = "21")

        val cards = ThreadAdapter.cards(listOf(first, root, owner, root))
        assertEquals(1, cards.size)
        assertEquals("20", cards[0].answer)
        assertEquals("9", cards[0].stableId)

        // Bookmarked comments from the same post get distinct stableIds ("message-<id>").
        val saved = listOf(first, owner).map { ThreadAdapter.singleCard(it) }
        assertEquals(setOf("message-21", "message-22"), saved.map { it.stableId }.toSet())
    }

    @Test
    fun embedded_named_and_guest_questions_are_extracted_and_excluded_from_replies() {
        val mediaAnswer =
            node(
                id = "20",
                isRoot = true,
                embeddedQuestion = "ask.jpg",
                embeddedQuestionId = "19",
            )
        assertEquals("ask.jpg", ThreadAdapter.singleCard(mediaAnswer).question)

        val first = node(id = "21", isRoot = false, parentId = "20")
        val named = node(id = "19", isRoot = false, isAnonymous = false)
        val guest = node(id = "19", isRoot = false, isAnonymous = true)
        val answer = node(id = "20", isRoot = true, parentId = "19")

        for (question in listOf(named, guest)) {
            val qa = ThreadAdapter.assemble(listOf(first, question, answer))
            assertNotNull(qa)
            assertEquals("19", qa.question)
            assertEquals("20", qa.answer)
            assertEquals(listOf("21"), qa.replies)
        }
    }

    @Test
    fun legacy_responses_without_is_root_use_heuristic() {
        // Original standalone post with a child reply (isRoot omitted on all rows).
        val legacy = node(id = "20", isRoot = null)
        val child = node(id = "21", isRoot = null, parentId = "20")
        val assembled = ThreadAdapter.assemble(listOf(legacy, child))
        assertNotNull(assembled)
        assertEquals("20", assembled.answer)

        // Anonymous ask + published answer.
        val ask = node(id = "19", isRoot = null, isAnonymous = true)
        val published = node(id = "20", isRoot = null, parentId = "19", isAnonymous = false)
        val reply = node(id = "21", isRoot = null, parentId = "20", isAnonymous = false)
        val qa = ThreadAdapter.assemble(listOf(reply, ask, published))
        assertNotNull(qa)
        assertEquals("20", qa.answer)
        assertEquals("19", qa.question)
        assertEquals(listOf("21"), qa.replies)

        // knownAnswerId takes priority in legacy responses.
        val known = ThreadAdapter.assemble(listOf(legacy, child), knownAnswerId = "21")
        assertNotNull(known)
        assertEquals("21", known.answer)
    }

    @Test
    fun orphan_promotion_and_cycles_terminate_without_duplicates() {
        val root = node(id = "20", isRoot = true)
        val orphan = node(id = "30", isRoot = false, parentId = "123")
        val a = node(id = "31", isRoot = false, parentId = "32")
        val b = node(id = "32", isRoot = false, parentId = "31")

        val malformed = ThreadAdapter.assemble(listOf(root, orphan, a, b, a))
        assertNotNull(malformed)
        assertEquals(listOf("30", "31", "32"), malformed.orderedReplies.map { it.item })
        assertEquals(listOf(0, 0, 1), malformed.orderedReplies.map { it.depth })

        // Self-cycle terminates safely as well.
        val selfLoop = node(id = "40", isRoot = false, parentId = "40")
        val selfAssembled = ThreadAdapter.assemble(listOf(root, selfLoop))
        assertNotNull(selfAssembled)
        assertEquals(listOf("40"), selfAssembled.orderedReplies.map { it.item })
        assertEquals(listOf(0), selfAssembled.orderedReplies.map { it.depth })
    }

    @Test
    fun deep_2000_reply_chain_is_iterative_and_capped_at_depth_2() {
        val root = node(id = "20", isRoot = true)
        val chain =
            (21..2020).map { i ->
                node(id = i.toString(), isRoot = false, parentId = (i - 1).toString())
            }
        val ordered = ThreadAdapter.orderReplies(rootId = root.id, replies = chain)
        assertEquals(2000, ordered.size)
        assertEquals(0, ordered[0].depth)
        assertEquals(1, ordered[1].depth)
        assertEquals(2, ordered[2].depth)
        assertEquals(2, ordered.last().depth)
        assertEquals("2020", ordered.last().item)
    }

    @Test
    fun post_helpers_assemble_thread_and_insert_reply_increments_direct_parent_only() {
        val rootPost = post(id = "20", isRoot = true)
        val firstReply = post(id = "21", isRoot = false, replyToId = "20")
        val ownerReply = post(id = "22", isRoot = false, replyToId = "21")

        val thread = ThreadAdapter.threadFromPosts(listOf(ownerReply, firstReply, rootPost))
        assertNotNull(thread)
        assertEquals("20", thread.root.id)
        assertEquals(listOf("21", "22"), thread.replies.map { it.id })
        assertEquals(listOf(0, 1), ThreadAdapter.orderedReplies(thread).map { it.depth })

        // insertReply matches iOS Thread.insertReply behavior & duplicate guard.
        var loading = PostThread(root = rootPost)
        loading = ThreadAdapter.insertReply(loading, firstReply)
        loading = ThreadAdapter.insertReply(loading, ownerReply)
        loading = ThreadAdapter.insertReply(loading, ownerReply) // duplicate ignored

        assertEquals(1, loading.root.engagement.replyCount)
        assertEquals(1, loading.replies[0].engagement.replyCount)
        assertEquals(2, loading.replies.size)

        // Mismatched threadId is ignored.
        val otherThreadReply = post(id = "99", threadId = "999", replyToId = "20")
        assertEquals(2, ThreadAdapter.insertReply(loading, otherThreadReply).replies.size)
    }
}
