package me.onvo.data.games

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import me.onvo.core.result.AppResult
import me.onvo.domain.games.CommentDraft
import me.onvo.domain.games.CommentResult
import me.onvo.domain.games.GameDiscussion

@OptIn(ExperimentalCoroutinesApi::class)
class GameCommentsTest {
    private val route = "GET games/reef/comments"

    private fun comment(
        id: Int,
        more: String = "",
    ) = """{"id":$id,"body":"text $id","username":"user$id"${if (more.isEmpty()) "" else ",$more"}}"""

    private fun page(
        vararg rows: String,
        hasMore: Boolean = false,
        more: String = "",
    ) = data("""{"items":[${rows.joinToString(",")}],"has_more":$hasMore,"my_rating":4,"owner":false$more}""")

    private fun TestScope.wait(millis: Long) {
        advanceTimeBy(millis)
        runCurrent()
    }

    private fun GamesWorld.now(): GameDiscussion = comments.observe("reef").value

    private fun GamesWorld.ids() = now().comments.items.map { it.id.toInt() }

    @Test
    fun theFirstPageBringsTheOwnVote() = runTest {
        val world = GamesWorld(this)
        world.server.on(route) { page(comment(9), comment(8), hasMore = true) }
        world.comments.refresh("reef").ok()
        assertEquals(listOf(9, 8), world.ids())
        assertEquals(4, world.book.viewer("reef")?.rating)
        runCurrent()
        assertEquals(4, world.now().viewer?.rating)
        assertTrue(world.now().comments.isLoaded && world.now().comments.hasMore)
    }

    @Test
    fun pagesNeverRepeatAComment() = runTest {
        val world = GamesWorld(this)
        world.server.on(route) {
            if (it.query["offset"] ==
                "0"
            ) {
                page(comment(9), comment(8), hasMore = true)
            } else {
                page(comment(8), comment(7))
            }
        }
        world.comments.refresh("reef").ok()
        world.comments.loadMore("reef").ok()
        assertEquals(
            "2",
            world.server.calls
                .last()
                .query["offset"],
        )
        assertEquals(listOf(9, 8, 7), world.ids())
        // The end is reached.
        world.comments.loadMore("reef").ok()
        assertEquals(2, world.server.calls.size)
        // The next look starts at the top and keeps what is loaded below.
        world.server.on(route) { page(comment(10), comment(9), hasMore = true) }
        world.comments.refresh("reef").ok()
        assertEquals(listOf(10, 9, 8, 7), world.ids())
    }

    @Test
    fun aGapStartsTheListAgain() = runTest {
        val world = GamesWorld(this)
        world.server.on(route) { page(comment(3), comment(2)) }
        world.comments.refresh("reef").ok()
        world.server.on(route) { page(comment(30), comment(29), hasMore = true) }
        world.comments.refresh("reef").ok()
        assertEquals(listOf(30, 29), world.ids())
        assertTrue(world.now().comments.hasMore)
    }

    @Test
    fun aFailureKeepsWhatIsThere() = runTest {
        val world = GamesWorld(this)
        world.server.on(route) { page(comment(3)) }
        world.comments.refresh("reef").ok()
        world.server.on(route) { refusal(500, "internal_error") }
        assertIs<AppResult.Failure<*>>(world.comments.refresh("reef"))
        assertEquals(listOf(3), world.ids())
        assertTrue(world.now().comments.error != null)
    }

    @Test
    fun aSingleReplyBelowTheNewestCommentIsOpen() = runTest {
        val world = GamesWorld(this)
        world.server.on(route) {
            if (it.query["parent_id"] ==
                "9"
            ) {
                page(comment(10))
            } else {
                page(comment(9, "\"reply_count\":1"), comment(8, "\"reply_count\":4"))
            }
        }
        world.comments.refresh("reef").ok()
        assertEquals(setOf("9"), world.now().openThreads.toSet())
        assertEquals(
            "10",
            world
                .now()
                .thread("9")
                ?.items
                ?.single()
                ?.id,
        )
        world.comments.closeThread("reef", "9")
        world.comments.refresh("reef").ok()
        assertNull(world.now().thread("9"))
    }

    @Test
    fun aNewCommentStandsOnTopAndIsCounted() = runTest {
        val world = GamesWorld(this)
        world.show(game("reef", """"reply_count":1"""))
        world.server.on(route) { page(comment(8)) }
        world.server.on("POST games/reef/comments") { data("""{"id":15}""") }
        world.comments.refresh("reef").ok()
        world.comments.setDraft("reef", CommentDraft("  hello  "))
        val sent = assertIs<CommentResult.Sent>(world.comments.send("reef")).comment
        assertEquals(
            """{"body":"hello"}""",
            world.server.calls
                .last()
                .body
                .toString(),
        )
        assertEquals(listOf(15, 8), world.ids())
        assertTrue(sent.mine)
        assertEquals("Sam" to 4, sent.displayName to sent.stars)
        assertEquals(CommentDraft(), world.comments.draft("reef").value)
        assertEquals(2, world.games.peek("reef")?.replyCount)
        // A copy of the database that does not have it yet does not make it vanish.
        world.comments.refresh("reef").ok()
        assertEquals(listOf(15, 8), world.ids())
    }

    @Test
    fun aReplyOpensItsThread() = runTest {
        val world = GamesWorld(this)
        world.server.on(route) {
            if (it.query["parent_id"] ==
                "8"
            ) {
                page(comment(11), comment(12), comment(16))
            } else {
                page(comment(8, "\"reply_count\":2"))
            }
        }
        world.server.on("POST games/reef/comments") { data("""{"id":16}""") }
        world.comments.refresh("reef").ok()
        world.comments.setDraft(
            "reef",
            CommentDraft(
                "yes",
                parent =
                    world
                        .now()
                        .comments.items
                        .single(),
            ),
        )
        assertIs<CommentResult.Sent>(world.comments.send("reef"))
        assertEquals(
            """{"body":"yes","parent_id":8}""",
            world.server.calls
                .single { it.route.startsWith("POST") }
                .body
                .toString(),
        )
        assertEquals(
            listOf("11", "12", "16"),
            world
                .now()
                .thread("8")
                ?.items
                ?.map { it.id },
        )
        assertEquals(
            3,
            world
                .now()
                .comments.items
                .single()
                .replyCount,
        )
    }

    @Test
    fun anOwnReplyDoesNotHideTheOnesThatAreNotLoadedYet() = runTest {
        val world = GamesWorld(this)
        world.server.on(route) { call ->
            when {
                call.query["parent_id"] == null -> page(comment(8, "\"reply_count\":4"))
                call.query["offset"] == "0" -> page(comment(11), comment(12), hasMore = true)
                else -> page(comment(13), comment(14), comment(16))
            }
        }
        world.server.on("POST games/reef/comments") { data("""{"id":16}""") }
        world.comments.refresh("reef").ok()
        world.comments.setDraft(
            "reef",
            CommentDraft(
                "yes",
                parent =
                    world
                        .now()
                        .comments.items
                        .single(),
            ),
        )
        assertIs<CommentResult.Sent>(world.comments.send("reef"))
        world.comments.loadMoreReplies("reef", "8").ok()
        assertEquals(
            "2",
            world.server.calls
                .last()
                .query["offset"],
        )
        assertEquals(
            listOf("11", "12", "13", "14", "16"),
            world
                .now()
                .thread("8")
                ?.items
                ?.map { it.id },
        )
    }

    @Test
    fun aCommentWhoseAnswerGotLostIsNotPostedTwice() = runTest {
        val world = GamesWorld(this)
        val stored = mutableListOf<String>()
        world.server.on(route) {
            page(*stored.map { comment(it.toInt(), "\"mine\":true").replace("text $it", "hello") }.toTypedArray(), comment(8))
        }
        world.server.on("POST games/reef/comments") {
            stored += "15"
            throw LostAnswer()
        }
        world.comments.refresh("reef").ok()
        world.comments.setDraft("reef", CommentDraft("hello"))
        assertIs<CommentResult.Sent>(world.comments.send("reef"))
        assertEquals(listOf(15, 8), world.ids())
        assertEquals(1, world.server.count("POST games/reef/comments"))
    }

    @Test
    fun whileOfflineTheTextStaysAndTheNextTryLooksFirst() = runTest {
        val world = GamesWorld(this)
        world.server.on(route) { page(comment(8, "\"mine\":true").replace("text 8", "hello")) }
        world.comments.refresh("reef").ok()
        world.server.on(route) { throw LostAnswer() }
        world.server.on("POST games/reef/comments") { throw LostAnswer() }
        world.comments.setDraft("reef", CommentDraft("hello"))
        assertIs<CommentResult.Failed>(world.comments.send("reef"))
        assertEquals(CommentDraft("hello"), world.comments.draft("reef").value)
        // Nobody knows if it arrived, so nothing is sent before that is clear.
        assertIs<CommentResult.Failed>(world.comments.send("reef"))
        assertEquals(1, world.server.count("POST games/reef/comments"))
        // The old comment with the same words is not the new one.
        world.server.on(route) { page(comment(8, "\"mine\":true").replace("text 8", "hello")) }
        world.server.on("POST games/reef/comments") { data("""{"id":20}""") }
        assertIs<CommentResult.Sent>(world.comments.send("reef"))
        assertEquals(listOf(20, 8), world.ids())
    }

    @Test
    fun aReplyToADeletedCommentKeepsItsText() = runTest {
        val world = GamesWorld(this)
        world.server.on(route) { page(comment(8)) }
        world.comments.refresh("reef").ok()
        world.comments.setDraft(
            "reef",
            CommentDraft(
                "late",
                parent =
                    world
                        .now()
                        .comments.items
                        .single(),
            ),
        )
        assertEquals(CommentResult.ParentGone, world.comments.send("reef"))
        assertEquals(CommentDraft("late"), world.comments.draft("reef").value)
        assertTrue(world.ids().isEmpty())
    }

    @Test
    fun aLikeShowsAtOnceAndGoesBack() = runTest {
        val world = GamesWorld(this)
        world.server.on(route) { page(comment(8, "\"likes\":2")) }
        world.comments.refresh("reef").ok()
        val tap = launch { world.comments.setLiked("reef", "8", true) }
        runCurrent()
        assertEquals(
            true to 3,
            world
                .now()
                .comments.items
                .single()
                .let { it.liked to it.likes },
        )
        world.server.on("PUT games/reef/comments/8/like") { refusal(500, "internal_error") }
        tap.join()
        assertEquals(
            false to 2,
            world
                .now()
                .comments.items
                .single()
                .let { it.liked to it.likes },
        )
        world.server.on("PUT games/reef/comments/8/like") { data("""{"liked":true}""") }
        world.comments.setLiked("reef", "8", true).ok()
        // An answer from a copy that does not know the like yet.
        world.comments.refresh("reef").ok()
        assertEquals(
            3,
            world
                .now()
                .comments.items
                .single()
                .likes,
        )
    }

    @Test
    fun deletingTakesTheRepliesAlong() = runTest {
        val world = GamesWorld(this)
        world.show(game("reef", """"reply_count":5"""))
        world.server.on(route) {
            if (it.query["parent_id"] ==
                "9"
            ) {
                page(comment(10))
            } else {
                page(comment(9, "\"reply_count\":1"), comment(8))
            }
        }
        world.server.on("DELETE games/reef/comments/10") { data("""{"deleted":true}""") }
        world.comments.refresh("reef").ok()
        world.comments.delete("reef", "10").ok()
        assertEquals(
            0,
            world
                .now()
                .comments.items
                .first()
                .replyCount,
        )
        assertEquals(4, world.games.peek("reef")?.replyCount)
        // Already gone counts as deleted.
        world.comments.delete("reef", "9").ok()
        assertEquals(listOf(8), world.ids())
        world.comments.refresh("reef").ok()
        assertEquals(listOf(8), world.ids())
    }

    @Test
    fun aRefusedDeleteChangesNothing() = runTest {
        val world = GamesWorld(this)
        world.server.on(route) { page(comment(8)) }
        world.server.on("DELETE games/reef/comments/8") { refusal(403, "forbidden") }
        world.comments.refresh("reef").ok()
        assertIs<AppResult.Failure<*>>(world.comments.delete("reef", "8"))
        assertEquals(listOf(8), world.ids())
    }

    @Test
    fun aPrivateLinkHasNoComments() = runTest {
        val world = GamesWorld(this)
        world.comments.refresh("link_a9ad44987306d40e062e4bd4163c64a6f46fd28b").ok()
        assertTrue(world.server.calls.isEmpty())
    }

    @Test
    fun theNextPersonStartsWithNothing() = runTest {
        val world = GamesWorld(this)
        world.server.on(route) { page(comment(8)) }
        world.comments.refresh("reef").ok()
        world.comments.setDraft("reef", CommentDraft("half a"))
        world.all.clearSession()
        assertEquals(GameDiscussion("reef"), world.now())
        assertEquals(
            "",
            world.comments
                .draft("reef")
                .value.text,
        )
        wait(10)
    }
}
